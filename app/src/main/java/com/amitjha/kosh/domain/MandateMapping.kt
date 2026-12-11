package com.amitjha.kosh.domain

import com.amitjha.kosh.data.MandateEntity
import com.amitjha.kosh.model.Bank
import com.amitjha.kosh.model.MandateFrequency
import com.amitjha.kosh.model.MandateMedium
import com.amitjha.kosh.model.MandateStatus
import com.amitjha.kosh.sms.MandateEventKind
import com.amitjha.kosh.sms.ParsedMandate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Pure matching and merging rules for [MandateEntity] and [ParsedMandate].
 * Prevents duplicate mandate entries and updates details deterministically as new SMS arrive.
 */
object MandateMapping {

    private const val MAX_SEEN_FINGERPRINTS = 30

    fun findMatch(existing: List<MandateEntity>, parsed: ParsedMandate): MandateEntity? {
        val mId = parsed.mandateId?.trim()?.takeIf { it.isNotEmpty() }
        if (mId != null) {
            existing.firstOrNull {
                it.mandateId != null &&
                    it.mandateId.equals(mId, ignoreCase = true) &&
                    banksCompatible(it.bank, parsed.bank)
            }?.let { return it }
        }

        val upi = parsed.upiId?.trim()?.takeIf { it.isNotEmpty() }
        if (upi != null) {
            existing.firstOrNull {
                it.upiId != null &&
                    it.upiId.equals(upi, ignoreCase = true) &&
                    banksCompatible(it.bank, parsed.bank) &&
                    digitsCompatible(it.accountLast4, parsed.accountLast4) &&
                    mediaCompatible(it.medium, parsed.medium)
            }?.let { return it }
        }

        val key = merchantKey(parsed.merchant)
        if (key != null) {
            existing.firstOrNull {
                it.merchantKey == key &&
                    banksCompatible(it.bank, parsed.bank) &&
                    digitsCompatible(it.accountLast4, parsed.accountLast4) &&
                    mediaCompatible(it.medium, parsed.medium)
            }?.let { return it }
        }

        return null
    }

    /**
     * Merges [parsed] into [existing] (or builds a new entity when [existing] is null).
     * Returns null when this exact SMS fingerprint was already applied to [existing].
     */
    fun apply(
        existing: MandateEntity?,
        parsed: ParsedMandate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): MandateEntity? {
        if (existing != null) {
            val seen = existing.seenFingerprints.split('|').filter { it.isNotEmpty() }
            if (parsed.eventFingerprint in seen) return null

            val newerOrEqual = parsed.eventTimestampMillis >= existing.statusUpdatedAt
            val nextFingerprints = (seen + parsed.eventFingerprint).takeLast(MAX_SEEN_FINGERPRINTS).joinToString("|")

            val nextBank = if (existing.bank == Bank.OTHER.name && parsed.bank != Bank.OTHER) parsed.bank.name else existing.bank
            val nextDigits = pickDigits(existing.accountLast4, parsed.accountLast4)
            val nextMedium = if (existing.medium == MandateMedium.UNKNOWN.name) parsed.medium.name else existing.medium
            val nextMerchant = pickMerchant(existing.merchant, parsed.merchant)
            val nextMerchantKey = merchantKey(nextMerchant) ?: existing.merchantKey
            val nextUpiId = existing.upiId ?: parsed.upiId
            val nextMandateId = existing.mandateId ?: parsed.mandateId

            val nextStatus = if (newerOrEqual) parsed.status else MandateStatus.fromName(existing.status)
            val nextStatusAt = if (newerOrEqual) parsed.eventTimestampMillis else existing.statusUpdatedAt

            val (nextAmount, nextIsMax) = mergeAmount(existing, parsed, newerOrEqual)
            val nextRegDate = existing.registrationDateMillis ?: parsed.registrationDateMillis
            val nextFreq = if (
                existing.frequency == MandateFrequency.UNKNOWN.name ||
                (newerOrEqual && parsed.frequency != MandateFrequency.UNKNOWN)
            ) {
                parsed.frequency.name
            } else {
                existing.frequency
            }

            val nextDueDay = mergeNextPaymentDate(existing, parsed, nextStatus, newerOrEqual, zone)

            return existing.copy(
                merchant = nextMerchant,
                merchantKey = nextMerchantKey,
                medium = nextMedium,
                bank = nextBank,
                accountLast4 = nextDigits,
                upiId = nextUpiId,
                mandateId = nextMandateId,
                amount = nextAmount,
                isMaxLimit = nextIsMax,
                registrationDateMillis = nextRegDate,
                frequency = nextFreq,
                nextPaymentDateEpochDay = nextDueDay,
                status = nextStatus.name,
                statusUpdatedAt = nextStatusAt,
                lastSmsAt = maxOf(existing.lastSmsAt, parsed.eventTimestampMillis),
                seenFingerprints = nextFingerprints,
            )
        }

        val mName = parsed.merchant?.takeIf { it.isNotBlank() }
        val clearNext = parsed.status == MandateStatus.CANCELLED || parsed.status == MandateStatus.EXPIRED
        return MandateEntity(
            merchant = mName,
            merchantKey = merchantKey(mName),
            medium = parsed.medium.name,
            bank = parsed.bank.name,
            accountLast4 = parsed.accountLast4,
            upiId = parsed.upiId,
            mandateId = parsed.mandateId,
            amount = parsed.amount,
            isMaxLimit = parsed.isMaxLimit,
            registrationDateMillis = parsed.registrationDateMillis,
            frequency = parsed.frequency.name,
            nextPaymentDateEpochDay = if (clearNext) null else parsed.nextPaymentDateEpochDay,
            status = parsed.status.name,
            statusUpdatedAt = parsed.eventTimestampMillis,
            lastSmsAt = parsed.eventTimestampMillis,
            seenFingerprints = parsed.eventFingerprint,
        )
    }

    fun merchantKey(merchant: String?): String? =
        merchant?.trim()?.takeIf { it.isNotEmpty() }?.let { SmsMapping.merchantKey(it) }?.takeIf { it.isNotEmpty() }

    private fun banksCompatible(existingBank: String, parsedBank: Bank): Boolean =
        existingBank == parsedBank.name || existingBank == Bank.OTHER.name || parsedBank == Bank.OTHER

    private fun digitsCompatible(a: String?, b: String?): Boolean =
        a == null || b == null || SmsMapping.sameDigits(a, b)

    private fun mediaCompatible(existingMedium: String, parsedMedium: MandateMedium): Boolean =
        existingMedium == parsedMedium.name || existingMedium == MandateMedium.UNKNOWN.name || parsedMedium == MandateMedium.UNKNOWN

    private fun pickDigits(existing: String?, incoming: String?): String? = when {
        existing == null -> incoming
        incoming == null -> existing
        SmsMapping.sameDigits(existing, incoming) && incoming.length > existing.length -> incoming
        else -> existing
    }

    private fun pickMerchant(existing: String?, incoming: String?): String? = when {
        existing.isNullOrBlank() -> incoming?.takeIf { it.isNotBlank() }
        incoming.isNullOrBlank() -> existing
        existing.startsWith("UPI ", ignoreCase = true) && !incoming.startsWith("UPI ", ignoreCase = true) -> incoming
        else -> existing
    }

    private fun mergeAmount(existing: MandateEntity, parsed: ParsedMandate, newerOrEqual: Boolean): Pair<Long?, Boolean> {
        val inc = parsed.amount ?: return existing.amount to existing.isMaxLimit
        if (existing.amount == null) return inc to parsed.isMaxLimit
        if (!newerOrEqual) return existing.amount to existing.isMaxLimit
        return when (parsed.kind) {
            MandateEventKind.REGISTRATION, MandateEventKind.MODIFIED, MandateEventKind.UPCOMING ->
                inc to (parsed.isMaxLimit || (existing.isMaxLimit && inc == existing.amount))
            MandateEventKind.EXECUTED ->
                if (existing.isMaxLimit) existing.amount to true else inc to false
            else -> existing.amount to existing.isMaxLimit
        }
    }

    private fun mergeNextPaymentDate(
        existing: MandateEntity,
        parsed: ParsedMandate,
        finalStatus: MandateStatus,
        newerOrEqual: Boolean,
        zone: ZoneId,
    ): Long? {
        if (finalStatus == MandateStatus.CANCELLED || finalStatus == MandateStatus.EXPIRED) return null
        if (parsed.nextPaymentDateEpochDay != null && newerOrEqual) return parsed.nextPaymentDateEpochDay
        if (parsed.kind == MandateEventKind.EXECUTED && existing.nextPaymentDateEpochDay != null) {
            val execDate: LocalDate = Instant.ofEpochMilli(parsed.eventTimestampMillis).atZone(zone).toLocalDate()
            if (!execDate.isBefore(LocalDate.ofEpochDay(existing.nextPaymentDateEpochDay))) {
                return null
            }
        }
        return existing.nextPaymentDateEpochDay
    }
}
