package com.amitjha.kosh.sms

import com.amitjha.kosh.model.Bank
import com.amitjha.kosh.model.MandateFrequency
import com.amitjha.kosh.model.MandateMedium
import com.amitjha.kosh.model.MandateStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

private val OCT_10_MORNING: Long = LocalDateTime.of(2026, 10, 10, 10, 15).atZone(ZONE).toInstant().toEpochMilli()

class MandateParserTest {

    private fun parse(sender: String, body: String, time: Long = OCT_10_MORNING): ParsedMandate =
        MandateParser.parse(sms(sender, body, time)) ?: error("expected mandate for: $body")

    @Test
    fun parsesUpiAutoPayRegistrationMessages() {
        val kotak = parse(
            "AD-KOTAKB",
            "UPI Mandate for Rs.649.00 is set up successfully for NETFLIX on Kotak Bank AC X1234. Ref 512345678900.",
        )
        assertEquals(MandateEventKind.REGISTRATION, kotak.kind)
        assertEquals("Netflix", kotak.merchant)
        assertEquals(MandateMedium.UPI, kotak.medium)
        assertEquals(Bank.KOTAK, kotak.bank)
        assertEquals("1234", kotak.accountLast4)
        assertEquals("512345678900", kotak.mandateId)
        assertEquals(rupees(649), kotak.amount)
        assertEquals(MandateStatus.ACTIVE, kotak.status)
        assertNotNull(kotak.registrationDateMillis)

        val icici = parse(
            "VM-ICICIB",
            "You have set up an AutoPay of Rs.649.00 for NETFLIX on your ICICI Bank account XX123 via UPI. Frequency: Monthly.",
        )
        assertEquals("Netflix", icici.merchant)
        assertEquals(MandateMedium.UPI, icici.medium)
        assertEquals(Bank.ICICI, icici.bank)
        assertEquals("123", icici.accountLast4)
        assertEquals(MandateFrequency.MONTHLY, icici.frequency)
        assertEquals(MandateStatus.ACTIVE, icici.status)

        val hdfcMax = parse(
            "AD-HDFCBK",
            "Your AutoPay is set up successfully for Netflix. Max amount Rs.649.00 will be debited monthly from A/c XX1234",
        )
        assertEquals("Netflix", hdfcMax.merchant)
        assertEquals(rupees(649), hdfcMax.amount)
        assertTrue(hdfcMax.isMaxLimit)
        assertEquals(MandateFrequency.MONTHLY, hdfcMax.frequency)
        assertEquals(MandateStatus.ACTIVE, hdfcMax.status)
    }

    @Test
    fun parsesEMandateAndNachWithMandateIdAndUmrn() {
        val hdfc = parse(
            "AD-HDFCBK",
            "E-mandate registration successful. Mandate ID HDFC7021234567 for Rs 15,000.00 towards BAJAJ FINANCE LTD " +
                "has been registered on A/c XX1234.",
        )
        assertEquals("Bajaj Finance", hdfc.merchant)
        assertEquals("HDFC7021234567", hdfc.mandateId)
        assertEquals(rupees(15_000), hdfc.amount)
        assertEquals(MandateMedium.UNKNOWN, hdfc.medium)
        assertEquals(MandateStatus.ACTIVE, hdfc.status)

        val nach = parse(
            "AD-HDFCBK",
            "Dear Customer, your NACH mandate (UMRN HDFC0000000012345678) for Rs.5,000.00 in favour of ICICI PRUDENTIAL MF " +
                "has been successfully registered.",
        )
        assertEquals("HDFC0000000012345678", nach.mandateId)
        assertEquals(rupees(5_000), nach.amount)
        assertEquals(MandateStatus.ACTIVE, nach.status)

        val yesReq = parse(
            "AD-YESBNK",
            "Your e-mandate registration request for debit of Rs 10,000.00 from A/c XX1234 has been processed successfully.",
        )
        assertEquals(MandateEventKind.REGISTRATION, yesReq.kind)
        assertEquals(MandateStatus.ACTIVE, yesReq.status)
    }

    @Test
    fun parsesCardMandateAndUpcomingPreDebitWithBoilerplate() {
        val card = parse(
            "AD-HDFCBK",
            "AutoPay on your HDFC Bank Credit Card ending 5678 for Netflix (Max limit Rs.1,000.00, Monthly) is active. Next debit on 05-11-26.",
        )
        assertEquals(MandateMedium.CARD, card.medium)
        assertEquals(Bank.HDFC, card.bank)
        assertEquals("5678", card.accountLast4)
        assertEquals("Netflix", card.merchant)
        assertEquals(rupees(1_000), card.amount)
        assertTrue(card.isMaxLimit)
        assertEquals(MandateFrequency.MONTHLY, card.frequency)
        assertEquals(epochDay(2026, 11, 5), card.nextPaymentDateEpochDay)
        assertEquals(MandateStatus.ACTIVE, card.status)

        val preDebit = parse(
            "AD-YESBNK",
            "Your UPI AutoPay of Rs 649.00 for NETFLIX will be executed on 13-10-26 from A/c XX1234. To pause, visit your UPI app.",
        )
        assertEquals(MandateEventKind.UPCOMING, preDebit.kind)
        assertEquals(MandateStatus.ACTIVE, preDebit.status)
        assertEquals("Netflix", preDebit.merchant)
        assertEquals(epochDay(2026, 10, 13), preDebit.nextPaymentDateEpochDay)
        assertNull(preDebit.registrationDateMillis)
    }

    @Test
    fun parsesPausedCancelledExpiredAndExecutedWithUpiId() {
        val paused = parse(
            "AD-AXISBK",
            "Your UPI AutoPay mandate (Mandate ID: AXIS12345678) for Spotify has been paused.",
        )
        assertEquals(MandateStatus.PAUSED, paused.status)
        assertEquals("AXIS12345678", paused.mandateId)
        assertEquals("Spotify", paused.merchant)

        val revoked = parse(
            "AD-HDFCBK",
            "Your UPI AutoPay mandate of Rs 649.00 for Netflix on A/c XX1234 has been revoked successfully.",
        )
        assertEquals(MandateStatus.CANCELLED, revoked.status)
        assertNull(revoked.nextPaymentDateEpochDay)

        val expired = parse(
            "AD-HDFCBK",
            "Your UPI AutoPay mandate for Spotify has expired.",
        )
        assertEquals(MandateStatus.EXPIRED, expired.status)

        val exec = parse(
            "AD-HDFCBK",
            "UPI AutoPay: Rs.199.00 debited from A/c **1234 on 12-10-26 to VPA spotify@hdfcbank. Mandate executed successfully. " +
                "UPI Ref No 628512345678 -HDFC Bank",
        )
        assertEquals(MandateEventKind.EXECUTED, exec.kind)
        assertEquals("spotify@hdfcbank", exec.upiId)
        assertEquals("Spotify", exec.merchant)
        assertNull(exec.mandateId)
        assertFalse(exec.isMaxLimit)
    }

    @Test
    fun ignoresNonMandateOtpPromosFailuresAndKeepsSmsParserSeparate() {
        assertNull(MandateParser.parse(sms("AD-HDFCBK", "OTP is 123456 to approve UPI Mandate of Rs.649.00 for Netflix.")))
        assertNull(MandateParser.parse(sms("AD-HDFCBK", "UPI AutoPay of Rs 649.00 for NETFLIX failed due to insufficient balance in A/c XX1234.")))
        assertNull(MandateParser.parse(sms("VM-PNBSMS", "Rs.250.00 debited from A/c XX1234 on 12-10-26 to VPA swiggy@icici (UPI Ref No 628512345678). -PNB")))

        // Registration & upcoming notices still never create expenses in SmsParser.
        val regSms = sms("AD-HDFCBK", "Your AutoPay is set up successfully for Netflix. Max amount Rs.649.00 will be debited monthly from A/c XX1234")
        val upcomingSms = sms("AD-SBIINB", "Pre-debit notification: Rs.649.00 will be auto-debited from A/c XX1234 on 13-10-26 for NETFLIX UPI AutoPay.")
        assertTrue(SmsParser.parse(regSms) is SmsParseResult.Ignored)
        assertTrue(SmsParser.parse(upcomingSms) is SmsParseResult.Ignored)
        assertNotNull(MandateParser.parse(regSms))
        assertNotNull(MandateParser.parse(upcomingSms))
    }
}
