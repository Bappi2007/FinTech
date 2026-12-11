package com.amitjha.kosh.sms

import com.amitjha.kosh.model.Bank
import com.amitjha.kosh.model.MandateFrequency
import com.amitjha.kosh.model.MandateMedium
import com.amitjha.kosh.model.MandateStatus
import com.amitjha.kosh.model.Money
import com.amitjha.kosh.model.Paise
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/** What a mandate/AutoPay SMS is reporting. */
enum class MandateEventKind {
    REGISTRATION,
    UPCOMING,
    PAUSED,
    RESUMED,
    CANCELLED,
    EXPIRED,
    MODIFIED,
    EXECUTED,
}

/**
 * Mandate and AutoPay details extracted from an SMS message, kept separate from [SmsParser]
 * so mandate registration and pre-debit notifications never create transactions or expenses.
 */
data class ParsedMandate(
    val kind: MandateEventKind,
    val merchant: String?,
    val medium: MandateMedium,
    val bank: Bank,
    val accountLast4: String?,
    val upiId: String?,
    val mandateId: String?,
    val amount: Paise?,
    val isMaxLimit: Boolean,
    val registrationDateMillis: Long?,
    val frequency: MandateFrequency,
    val nextPaymentDateEpochDay: Long?,
    val status: MandateStatus,
    val eventTimestampMillis: Long,
    val eventFingerprint: String,
)

/**
 * Dedicated parser for UPI AutoPay, card AutoPay, e-mandate, NACH and standing-instruction SMS.
 * Returns null for anything that is not a mandate/AutoPay message (including OTPs and promos).
 */
object MandateParser {

    private val spaces = Regex("\\s+")

    /** Keywords indicating an AutoPay / mandate message. */
    private val mandateKeyword = Regex(
        "(?i)\\b(?:auto[- ]?pay|e-?mandate|upi[- ]?mandate|mandate|standing\\s+instr(?:uction)?s?|\\bumrn\\b|" +
            "e-?nach|\\bnach\\b|pre-?debit)\\b|\\bsi\\s+(?:executed|registered|set\\s*up|created|cancelled|paused)\\b",
    )

    /** Reject OTPs, failed setup attempts, promotional offers, and unapproved collect/mandate requests. */
    private val otp = Regex(
        "(?i)\\botp\\b.{0,25}(?:is|:)\\s*\\d{4,8}|\\b\\d{4,8}\\b.{0,25}\\botp\\b|one[- ]time password|verification code",
    )
    private val promo = Regex(
        "(?i)pre-?approved|apply now|\\boffers?\\b|instant loan|personal loan|avail now|exclusive|congratulations|\\bwin\\b|lucky|voucher",
    )
    private val failed = Regex(
        "(?i)\\b(?:failed|declined|unsuccessful|rejected|could not be (?:processed|completed|created|registered|set ?up))\\b",
    )
    private val pendingRequestOnly = Regex(
        "(?i)\\bmandate\\s+request\\b|\\brequested\\s+(?:an?\\s+)?(?:auto[- ]?pay|mandate)\\b",
    )

    /** Boilerplate tails ("To pause, visit...", "If not you, SMS BLOCK...") must not alter status or merchant. */
    private val boilerplateTail = Regex(
        "(?i)(?:\\.|!|\\s)\\s*(?:to\\s+(?:pause|cancel|revoke|modify|stop|manage|opt\\s*out|dispute)|" +
            "if\\s+not\\s+(?:you|done|authorized)|call\\s+\\d|visit\\s+(?:your|our)|please\\s+keep\\s+sufficient|" +
            "ensure\\s+sufficient|sms\\s+block)\\b.*$",
    )
    private val registeredContact = Regex("(?i)registered\\s+(?:mobile|email|e-mail|number|no\\b|phone|device)")
    private val futureClause = Regex("(?i)(?:will|to|shall)\\s+be\\s+(?:auto[- ]?)?(?:debited|executed|deducted|charged|presented)")

    // Lifecycle matchers (checked on cleaned text with boilerplate tails removed)
    private val cancelledWords = Regex(
        "(?i)\\b(?:revoked|cancelled|canceled|deactivated|deleted|terminated|stopped|closed|unsubscribed)\\b",
    )
    private val expiredWords = Regex("(?i)\\b(?:expired|has expired|validity\\s+(?:ended|expired))\\b")
    private val pausedWords = Regex("(?i)\\b(?:paused|suspended|on\\s+hold)\\b")
    private val resumedWords = Regex("(?i)\\b(?:resumed|re-?activated|unpaused)\\b")
    private val modifiedWords = Regex("(?i)\\b(?:modified|amended|updated)\\b")
    private val upcomingWords = Regex(
        "(?i)pre-?debit|(?:will|shall)\\s+be\\s+(?:auto[- ]?)?(?:debited|executed|deducted|charged|presented)|" +
            "is\\s+scheduled|scheduled\\s+(?:for|on)|due\\s+(?:for|on)\\s+(?:debit|execution)|upcoming\\s+(?:debit|payment|auto[- ]?pay)",
    )
    private val setupWords = Regex(
        "(?i)\\b(?:set\\s*up|setup|created|registered|registration|activated|approved|authori[sz]ed|enabled|initiated|is\\s+active)\\b",
    )
    private val actualDebitWords = Regex("(?i)\\b(?:debited|deducted|charged)\\b")
    private val executedWords = Regex(
        "(?i)\\b(?:debited|deducted|charged|executed|processed)\\b",
    )

    // Field extractors
    private val vpaRe = Regex("(?i)\\b([a-z0-9._\\-]+@[a-z0-9]{2,})(?!\\.[a-z]{2,})\\b")
    private val explicitMandateIdRe = Regex(
        "(?i)\\b(?:mandate\\s*(?:id|no\\.?|number|ref(?:erence)?(?:\\s*no\\.?)?)|umrn|si\\s*(?:ref|id)|auto[- ]?pay\\s*(?:id|ref))\\s*[:#.\\-]?\\s*([A-Za-z0-9]{5,32})\\b",
    )
    private val genericRefRe = Regex(
        "(?i)\\bref(?:erence)?(?:\\s*no\\.?)?\\s*[:#.\\-]?\\s*([A-Za-z0-9]*[0-9][A-Za-z0-9]{5,30})\\b",
    )
    private val maxLimitAmountRe = Regex(
        "(?i)\\b(?:max(?:imum)?\\s*(?:amount|limit|amt)|up\\s*to|upto|limit)\\s*(?:of|is|:|-)?\\s*$CUR\\s*$NUM",
    )
    private val isMaxLimitRe = Regex("(?i)\\b(?:max(?:imum)?\\s*(?:amount|limit|amt)|up\\s*to|upto|cap)\\b")

    private val upiHint = Regex("(?i)\\bupi\\b|\\bvpa\\b|@[a-z0-9]{2,}|gpay|phonepe|paytm")
    private val cardHint = Regex("(?i)\\b(?:credit|debit)?\\s*card\\b")

    private val nextDatePrefixRe = Regex(
        "(?i)(?:next\\s*(?:debit|payment|execution|due|charge)?\\s*(?:date|on)?|scheduled\\s*(?:for|on)|" +
            "will\\s+be\\s+(?:auto[- ]?)?(?:debited|executed|deducted|charged|presented)\\s*(?:on|for)?|" +
            "due\\s*(?:on|date)|starting\\s*(?:from|on)|start\\s*date|w\\.?e\\.?f\\.?)\\s*[:\\-]?\\s*$",
    )

    // Merchant extraction patterns tuned for AutoPay/mandate SMS
    private val merchantPatterns = listOf(
        // "to VPA spotify@hdfcbank"
        Regex("(?i)\\bto\\s+vpa\\s+(\\S+?)(?:\\s*\\(|\\.|\\s|$)"),
        // "towards e-mandate of ZERODHA BROKING LTD", "towards Spotify", "towards NETFLIX mandate"
        Regex("(?i)\\btowards\\s+(?:e-?mandate\\s+of\\s+)?(.+?)(?=\\s+(?:on|has|will|is|via|from|for|upi|mandate|auto[- ]?pay|ref|umrn)\\b|\\.|,|;|$)"),
        // "in favour of ICICI PRUDENTIAL MF"
        Regex("(?i)\\bin\\s+favou?r\\s+of\\s+(.+?)(?=\\s+(?:on|has|will|is|via|from|for|upi|mandate|auto[- ]?pay|ref|umrn)\\b|\\.|,|;|$)"),
        // "for NETFLIX on Kotak Bank", "for Netflix UPI AutoPay", "for JioHotstar from A/c"
        Regex("(?i)\\bfor\\s+(?!rs\\b|inr\\b|₹|debit\\b|auto[- ]?debit|upi\\b|e-?mandate|mandate\\b|the\\b|your\\b|a\\b|\\d{1,2}[-/])(.+?)(?=\\s+(?:on\\s+(?:your|a/?c|acct|account|card|\\d|[a-z]+\\s+bank)|from\\s+(?:your|a/?c|acct|account)|via\\b|has\\b|will\\b|is\\b|with\\b|max\\b|ref\\b|upi\\s+ref|umrn\\b)|\\.|,|;|\\(|$)"),
        // "executed for JioHotstar"
        Regex("(?i)\\bexecuted\\s+(?:successfully\\s+)?for\\s+(.+?)(?=\\s+(?:from|on|via|ref|upi)\\b|\\.|,|$)"),
        // "; NETFLIX credited"
        Regex("(?i);\\s*(.+?)\\s+credited\\b"),
        // "at AMAZON"
        Regex("(?i)\\bat\\s+(.+?)(?=\\s+(?:on\\s+\\d|from\\s|via\\s|ref\\s)|\\.|,|$)"),
    )
    private val trailingMandateNoise = Regex(
        "(?i)(?:\\s+(?:upi\\s+auto[- ]?pay|auto[- ]?pay|upi\\s+mandate|e-?mandate|mandate|standing\\s+instruction|via\\s+upi|auto[- ]?debit))+$",
    )
    private val notAMerchant = Regex(
        "(?i)^(?:a/?c|acct|account|card|bank|your|you|ur|self|customer|mobile|number|block|sms|debit|credit|" +
            "payment|transaction|txn|amount|limit|rs|inr|mandate|autopay|auto[- ]?pay|standing|instruction|towards|" +
            "for|the|and|of|on|in|from|to|\\s)+$",
    )

    private val maskedAccountEvidence = Regex(
        "(?i)\\bx{1,}\\s?\\d{3,4}\\b|\\*{2,}\\d{3,4}\\b|ending\\s*(?:with\\s*)?\\d{4}|\\b(?:mandate\\s*id|umrn)\\b",
    )

    /** Quick pre-filter used by [SmsReceiver] alongside [isFinancialMessage]. */
    fun isMandateCandidate(sender: String, body: String): Boolean {
        val text = body.replace(spaces, " ").trim()
        if (!mandateKeyword.containsMatchIn(text)) return false
        if (otp.containsMatchIn(text)) return false
        return isLikelyFinancialSender(sender) || maskedAccountEvidence.containsMatchIn(text)
    }

    fun parse(msg: SmsMessage): ParsedMandate? {
        val body = msg.body.replace(spaces, " ").trim()
        if (body.isEmpty() || !mandateKeyword.containsMatchIn(body)) return null
        if (otp.containsMatchIn(body) || promo.containsMatchIn(body) || failed.containsMatchIn(body)) return null

        val bank = BankDetector.detect(msg.sender, body)
            ?: if (msg.sender == FamilyForward.SENDER || maskedAccountEvidence.containsMatchIn(body)) Bank.OTHER else return null

        val cleanedForStatus = body
            .replace(boilerplateTail, "")
            .replace(registeredContact, " ")
        val withoutFuture = cleanedForStatus.replace(futureClause, " ")

        val kind = classify(cleanedForStatus, withoutFuture) ?: return null

        val medium = detectMedium(cleanedForStatus)
        val accountLast4 = Extract.last4(body)
        val upiId = vpaRe.find(body)?.groupValues?.get(1)?.lowercase()
        val mandateId = extractMandateId(body, kind)
        val amount = maxLimitAmountRe.find(body)?.let { Money.parse(it.groupValues[1]) } ?: Extract.amount(body)
        val isMaxLimit = isMaxLimitRe.containsMatchIn(body)
        val frequency = detectFrequency(body)
        val merchant = extractMandateMerchant(bank, body, upiId)

        val allDates = Dates.findAll(body)
        val eventTime = if (kind == MandateEventKind.REGISTRATION || kind == MandateEventKind.EXECUTED) {
            Dates.transactionTime(allDates.firstOrNull(), msg.timestampMillis)
        } else {
            msg.timestampMillis
        }
        val registrationDateMillis = if (kind == MandateEventKind.REGISTRATION) eventTime else null
        val nextPaymentDateEpochDay = extractNextPaymentEpochDay(body, allDates, kind, msg.timestampMillis)

        val status = when (kind) {
            MandateEventKind.REGISTRATION, MandateEventKind.UPCOMING,
            MandateEventKind.RESUMED, MandateEventKind.MODIFIED, MandateEventKind.EXECUTED,
            -> MandateStatus.ACTIVE
            MandateEventKind.PAUSED -> MandateStatus.PAUSED
            MandateEventKind.CANCELLED -> MandateStatus.CANCELLED
            MandateEventKind.EXPIRED -> MandateStatus.EXPIRED
        }

        val fingerprint = fingerprint(bank, kind, mandateId, accountLast4, merchant, amount, msg)

        return ParsedMandate(
            kind = kind,
            merchant = merchant,
            medium = medium,
            bank = bank,
            accountLast4 = accountLast4,
            upiId = upiId,
            mandateId = mandateId,
            amount = amount,
            isMaxLimit = isMaxLimit,
            registrationDateMillis = registrationDateMillis,
            frequency = frequency,
            nextPaymentDateEpochDay = nextPaymentDateEpochDay,
            status = status,
            eventTimestampMillis = eventTime,
            eventFingerprint = fingerprint,
        )
    }

    private fun classify(cleaned: String, withoutFuture: String): MandateEventKind? {
        val hasSetup = setupWords.containsMatchIn(cleaned)
        val hasActualDebit = actualDebitWords.containsMatchIn(withoutFuture)
        val hasExecutedNow = executedWords.containsMatchIn(withoutFuture)
        val hasUpcoming = upcomingWords.containsMatchIn(cleaned)

        // Setup messages often say "will be debited monthly" or "registration request processed successfully":
        // treat as REGISTRATION when setup wording is present and no immediate debit occurred.
        return when {
            cancelledWords.containsMatchIn(withoutFuture) -> MandateEventKind.CANCELLED
            expiredWords.containsMatchIn(withoutFuture) -> MandateEventKind.EXPIRED
            pausedWords.containsMatchIn(withoutFuture) -> MandateEventKind.PAUSED
            resumedWords.containsMatchIn(withoutFuture) -> MandateEventKind.RESUMED
            hasSetup && !hasActualDebit -> MandateEventKind.REGISTRATION
            modifiedWords.containsMatchIn(withoutFuture) -> MandateEventKind.MODIFIED
            hasUpcoming && !hasExecutedNow -> MandateEventKind.UPCOMING
            hasExecutedNow -> MandateEventKind.EXECUTED
            pendingRequestOnly.containsMatchIn(cleaned) -> null
            else -> null
        }
    }

    private fun detectMedium(text: String): MandateMedium {
        val hasUpi = upiHint.containsMatchIn(text)
        val hasCard = cardHint.containsMatchIn(text)
        return when {
            hasCard && !hasUpi -> MandateMedium.CARD
            hasUpi -> MandateMedium.UPI
            hasCard -> MandateMedium.CARD
            else -> MandateMedium.UNKNOWN
        }
    }

    private fun extractMandateId(body: String, kind: MandateEventKind): String? {
        explicitMandateIdRe.find(body)?.let { return it.groupValues[1] }
        if (kind != MandateEventKind.EXECUTED) {
            genericRefRe.find(body)?.let { return it.groupValues[1] }
        }
        return null
    }

    private fun detectFrequency(body: String): MandateFrequency {
        val lower = body.lowercase()
        return when {
            Regex("\\bhalf[- ]?yearly\\b|\\bsemi[- ]?annual(?:ly)?\\b|every\\s+6\\s+months").containsMatchIn(lower) ->
                MandateFrequency.HALF_YEARLY
            Regex("\\bbi-?weekly\\b|\\bfortnightly\\b|every\\s+2\\s+weeks").containsMatchIn(lower) ->
                MandateFrequency.BIWEEKLY
            Regex("\\bdaily\\b|every\\s+day|per\\s+day").containsMatchIn(lower) ->
                MandateFrequency.DAILY
            Regex("\\bweekly\\b|every\\s+week|per\\s+week").containsMatchIn(lower) ->
                MandateFrequency.WEEKLY
            Regex("\\bmonthly\\b|every\\s+month|per\\s+month").containsMatchIn(lower) ->
                MandateFrequency.MONTHLY
            Regex("\\bquarterly\\b|every\\s+quarter|every\\s+3\\s+months").containsMatchIn(lower) ->
                MandateFrequency.QUARTERLY
            Regex("\\byearly\\b|\\bannual(?:ly)?\\b|every\\s+year|per\\s+year").containsMatchIn(lower) ->
                MandateFrequency.YEARLY
            Regex("as\\s+presented|as\\s+and\\s+when\\s+presented|on\\s+presentation").containsMatchIn(lower) ->
                MandateFrequency.AS_PRESENTED
            Regex("\\bone[- ]?time\\b").containsMatchIn(lower) ->
                MandateFrequency.ONE_TIME
            else -> MandateFrequency.UNKNOWN
        }
    }

    private fun extractMandateMerchant(bank: Bank, body: String, upiId: String?): String? {
        val trimmedBody = body.replace(boilerplateTail, "")
        for (re in merchantPatterns) {
            val match = re.find(trimmedBody)?.groupValues?.get(1)?.trim() ?: continue
            val cleaned = match.replace(trailingMandateNoise, "").trim()
            if (cleaned.length < 2 || cleaned.length > 60) continue
            if (!cleaned.contains('@') && notAMerchant.matches(cleaned)) continue
            if (cleaned.all { it.isDigit() || it == ' ' }) continue
            val norm = MerchantNormalizer.normalize(cleaned)
            if (norm.isNotBlank() && !notAMerchant.matches(norm)) return norm
        }
        extractMerchant(bank, trimmedBody)?.let { candidate ->
            val cleaned = candidate.replace(trailingMandateNoise, "").trim()
            if (cleaned.isNotBlank() && !notAMerchant.matches(cleaned)) return cleaned
        }
        if (upiId != null) {
            val norm = MerchantNormalizer.normalize(upiId)
            if (norm.isNotBlank()) return norm
        }
        return null
    }

    private fun extractNextPaymentEpochDay(
        body: String,
        dates: List<Dates.Found>,
        kind: MandateEventKind,
        smsMillis: Long,
    ): Long? {
        if (kind == MandateEventKind.CANCELLED || kind == MandateEventKind.EXPIRED || kind == MandateEventKind.EXECUTED) {
            return null
        }
        if (dates.isEmpty()) return null
        val smsDate = LocalDateTime.ofInstant(Instant.ofEpochMilli(smsMillis), IST).toLocalDate()
        // Prefer a date explicitly introduced by "next debit on / will be debited on / scheduled for"
        for (d in dates) {
            val before = body.substring(maxOf(0, d.start - 56), d.start)
            if (nextDatePrefixRe.containsMatchIn(before)) {
                return d.date.toEpochDay()
            }
        }
        if (kind == MandateEventKind.UPCOMING) {
            // In a pre-debit alert, the debit date is on or after the SMS date.
            return (dates.firstOrNull { !it.date.isBefore(smsDate) } ?: dates.first()).date.toEpochDay()
        }
        // On registration/modified SMS without a "next debit" prefix, a future date (after SMS date) is the first/next scheduled debit.
        return dates.firstOrNull { it.date.isAfter(smsDate) }?.date?.toEpochDay()
    }

    private fun fingerprint(
        bank: Bank,
        kind: MandateEventKind,
        mandateId: String?,
        last4: String?,
        merchant: String?,
        amount: Paise?,
        msg: SmsMessage,
    ): String {
        val minute = msg.timestampMillis / 60_000
        val normBody = msg.body.lowercase().replace(spaces, " ").trim()
        val key = "M|${bank.name}|${kind.name}|${mandateId.orEmpty()}|${last4.orEmpty()}|" +
            "${merchant.orEmpty()}|${amount ?: -1L}|$minute|${normBody.hashCode()}"
        return MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    }
}
