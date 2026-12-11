package com.amitjha.kosh.domain

import com.amitjha.kosh.data.MandateEntity
import com.amitjha.kosh.model.Bank
import com.amitjha.kosh.model.MandateFrequency
import com.amitjha.kosh.model.MandateMedium
import com.amitjha.kosh.model.MandateStatus
import com.amitjha.kosh.sms.MandateParser
import com.amitjha.kosh.sms.SmsMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private val IST = ZoneId.of("Asia/Kolkata")
private fun at(y: Int, m: Int, d: Int, h: Int = 10) =
    LocalDateTime.of(y, m, d, h, 0).atZone(IST).toInstant().toEpochMilli()

class MandateMappingTest {

    @Test
    fun registrationUpcomingExecutionAndCancellationUpdateSingleMandateWithoutDuplicates() {
        val reg = MandateParser.parse(
            SmsMessage(
                "AD-HDFCBK",
                "Your AutoPay is set up successfully for Netflix (Mandate ID: HDFC998877). Max amount Rs.649.00 will be debited monthly from A/c XX1234",
                at(2026, 10, 1),
            ),
        )!!
        val first = MandateMapping.apply(null, reg, IST)!!
        assertEquals(MandateStatus.ACTIVE.name, first.status)
        assertEquals(649_00L, first.amount)
        assertEquals("HDFC998877", first.mandateId)
        assertEquals(MandateFrequency.MONTHLY.name, first.frequency)
        assertNotNull(first.registrationDateMillis)

        // Duplicate scan of same SMS is ignored.
        assertNull(MandateMapping.apply(first, reg, IST))

        // Pre-debit notice adds next payment date without creating a duplicate.
        val upcoming = MandateParser.parse(
            SmsMessage(
                "AD-HDFCBK",
                "Pre-debit notification: Rs.649.00 will be auto-debited from A/c XX1234 on 13-10-26 for NETFLIX UPI AutoPay.",
                at(2026, 10, 11),
            ),
        )!!
        val match1 = MandateMapping.findMatch(listOf(first), upcoming)
        assertNotNull(match1)
        val afterUpcoming = MandateMapping.apply(match1, upcoming, IST)!!
        assertEquals(LocalDate.of(2026, 10, 13).toEpochDay(), afterUpcoming.nextPaymentDateEpochDay)
        assertEquals("HDFC998877", afterUpcoming.mandateId)

        // Execution enriches UPI ID and clears past scheduled date.
        val exec = MandateParser.parse(
            SmsMessage(
                "AD-HDFCBK",
                "UPI AutoPay: Rs.649.00 debited from A/c **1234 on 13-10-26 to VPA netflix@hdfcbank. Mandate executed successfully. UPI Ref No 628512345678 -HDFC Bank",
                at(2026, 10, 13, 12),
            ),
        )!!
        val match2 = MandateMapping.findMatch(listOf(afterUpcoming), exec)
        assertNotNull(match2)
        val afterExec = MandateMapping.apply(match2, exec, IST)!!
        assertEquals("netflix@hdfcbank", afterExec.upiId)
        assertNull(afterExec.nextPaymentDateEpochDay)

        // Cancellation updates status and preserves registration date.
        val cancel = MandateParser.parse(
            SmsMessage(
                "AD-HDFCBK",
                "Your UPI AutoPay mandate of Rs 649.00 for Netflix on A/c XX1234 has been revoked successfully.",
                at(2026, 10, 20),
            ),
        )!!
        val afterCancel = MandateMapping.apply(MandateMapping.findMatch(listOf(afterExec), cancel), cancel, IST)!!
        assertEquals(MandateStatus.CANCELLED.name, afterCancel.status)
        assertEquals(first.registrationDateMillis, afterCancel.registrationDateMillis)

        // An older registration SMS arriving late does not revert CANCELLED back to ACTIVE.
        val stale = MandateParser.parse(
            SmsMessage(
                "AD-HDFCBK",
                "Your UPI AutoPay mandate of Rs 649.00 for Netflix on A/c XX1234 has been approved.",
                at(2026, 9, 25),
            ),
        )!!
        val afterStale = MandateMapping.apply(afterCancel, stale, IST)!!
        assertEquals(MandateStatus.CANCELLED.name, afterStale.status)
    }

    @Test
    fun sameMerchantOnDifferentAccountsStaysSeparate() {
        val hdfc = MandateEntity(
            id = 1,
            merchant = "Netflix",
            merchantKey = "netflix",
            medium = MandateMedium.UPI.name,
            bank = Bank.HDFC.name,
            accountLast4 = "1234",
            status = MandateStatus.ACTIVE.name,
        )
        val iciciNetflix = MandateParser.parse(
            SmsMessage(
                "VM-ICICIB",
                "You have set up an AutoPay of Rs.649.00 for NETFLIX on your ICICI Bank account XX5678 via UPI. Frequency: Monthly.",
                at(2026, 10, 2),
            ),
        )!!
        assertNull(MandateMapping.findMatch(listOf(hdfc), iciciNetflix))
    }
}
