package com.amitjha.kosh.repo

import com.amitjha.kosh.data.KoshDatabase
import com.amitjha.kosh.data.MandateEntity
import com.amitjha.kosh.domain.MandateMapping
import com.amitjha.kosh.model.Bank
import com.amitjha.kosh.model.MandateFrequency
import com.amitjha.kosh.model.MandateMedium
import com.amitjha.kosh.model.MandateStatus
import com.amitjha.kosh.sms.MandateParser
import com.amitjha.kosh.sms.ParsedMandate
import com.amitjha.kosh.sms.SmsMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class MandateItem(val entity: MandateEntity) {
    val id: Long get() = entity.id
    val bank: Bank get() = Bank.fromName(entity.bank)
    val medium: MandateMedium get() = MandateMedium.fromName(entity.medium)
    val frequency: MandateFrequency get() = MandateFrequency.fromName(entity.frequency)
    val status: MandateStatus get() = MandateStatus.fromName(entity.status)
    val merchantDisplay: String get() = entity.merchant?.takeIf { it.isNotBlank() } ?: "Unknown"
    val maskedAccountDisplay: String get() = entity.accountLast4?.takeIf { it.isNotBlank() }?.let { "••$it" } ?: "Unknown"
}

class MandateRepository(private val db: KoshDatabase) {

    fun observeAll(): Flow<List<MandateItem>> =
        db.mandates().observeAll().map { list -> list.map(::MandateItem) }

    suspend fun count(): Int = db.mandates().count()

    /**
     * Parses and merges mandate SMS messages chronologically into the `mandates` table.
     * Caller should invoke inside a database transaction when batching.
     */
    suspend fun ingestMessages(messages: List<SmsMessage>): Int {
        if (messages.isEmpty()) return 0
        val parsed = messages
            .sortedBy { it.timestampMillis }
            .mapNotNull { msg -> runCatching { MandateParser.parse(msg) }.getOrNull() }
        return ingestParsed(parsed)
    }

    suspend fun ingestParsed(parsed: List<ParsedMandate>): Int {
        if (parsed.isEmpty()) return 0
        val dao = db.mandates()
        val current = dao.all().toMutableList()
        var changed = 0
        for (item in parsed.sortedBy { it.eventTimestampMillis }) {
            val match = MandateMapping.findMatch(current, item)
            val merged = MandateMapping.apply(match, item) ?: continue
            if (match == null) {
                val id = dao.insert(merged)
                current += merged.copy(id = id)
            } else {
                dao.update(merged)
                val idx = current.indexOfFirst { it.id == match.id }
                if (idx >= 0) current[idx] = merged
            }
            changed++
        }
        return changed
    }
}
