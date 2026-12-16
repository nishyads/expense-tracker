package com.kharcha.app.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SmsParserTest {

    private fun p(sender: String, body: String) = SmsParser.parse(sender, body)

    @Test fun iciciCardSpend() {
        val r = p("VM-ICICIT", "INR 850.00 spent using ICICI Bank Card XX1234 on 15-Dec-26 on SWIGGY. Avl Limit: INR 1,23,456.00. If not you, call 1800 2662/SMS BLOCK 1234 to 9215676766.")!!
        assertEquals(SmsKind.DEBIT, r.kind)
        assertEquals(AccountType.CARD, r.accountType)
        assertEquals("1234", r.last4)
        assertEquals(85000L, r.amountPaise)
        assertEquals("SWIGGY", r.merchant?.uppercase())
        assertEquals(12345600L, r.availableLimitPaise)
    }

    @Test fun iciciCardUpi() {
        val r = p("AD-ICICIT-S", "ICICI Bank Credit Card XX1234 debited for INR 250.00 on 15-Dec-26 for UPI-434512345678-Zomato Ltd. To dispute call 18001080 or SMS BLOCK 1234 to 9215676766")!!
        assertEquals(SmsKind.DEBIT, r.kind)
        assertEquals(AccountType.CARD, r.accountType)
        assertEquals(25000L, r.amountPaise)
        assertEquals("Zomato Ltd", r.merchant)
    }

    @Test fun iciciCardPayment() {
        val r = p("JD-ICICIT", "Payment of INR 25,000.00 has been received on your ICICI Bank Credit Card Account 4xxx1234 on 18-Dec-26. Thank you.")!!
        assertEquals(SmsKind.CARD_PAYMENT, r.kind)
        assertEquals("1234", r.last4)
        assertEquals(2500000L, r.amountPaise)
    }

    @Test fun iciciRefund() {
        val r = p("VM-ICICIT", "Dear Customer, a refund of INR 499.00 from AMAZON has been credited to your ICICI Bank Credit Card XX1234 on 12-Dec-26.")!!
        assertEquals(SmsKind.REFUND, r.kind)
        assertEquals(49900L, r.amountPaise)
        assertEquals(AccountType.CARD, r.accountType)
    }

    @Test fun iciciStatement() {
        val r = p("VM-ICICIT", "ICICI Bank Credit Card XX1234 Statement is sent to ni****@gmail.com. Total of Rs 12,345.67 or minimum of Rs 620.00 is due by 20-DEC-26.")!!
        assertEquals(SmsKind.STATEMENT, r.kind)
        assertEquals(1234567L, r.amountPaise)
        assertEquals(62000L, r.minDuePaise)
        assertEquals(LocalDate.of(2026, 12, 20), r.dueDate)
    }

    @Test fun sbiUpiDebit() {
        val r = p("VM-SBIUPI", "Dear UPI user A/C X4321 debited by 250.0 on date 15Dec26 trf to SWIGGY Refno 434512345678. If not u? call 1800111109. -SBI")!!
        assertEquals(SmsKind.DEBIT, r.kind)
        assertEquals(AccountType.BANK, r.accountType)
        assertEquals("4321", r.last4)
        assertEquals(25000L, r.amountPaise)
        assertEquals("SWIGGY", r.merchant?.uppercase())
    }

    @Test fun sbiUpiCredit() {
        val r = p("BZ-SBIUPI", "Dear SBI UPI User, ur A/cX4321 credited by Rs500 on 14Dec26 by (Ref no 434512345678)")!!
        assertEquals(SmsKind.CREDIT, r.kind)
        assertEquals("4321", r.last4)
        assertEquals(50000L, r.amountPaise)
    }

    @Test fun sbiTransferCreditWithBalance() {
        val r = p("AD-SBIINB", "Your A/C XXXXX4321 Credited INR 10,000.00 on 01/12/26 -Deposit by transfer from MR RAJESH YADAV. Avl Bal INR 25,432.10-SBI")!!
        assertEquals(SmsKind.CREDIT, r.kind)
        assertEquals(1000000L, r.amountPaise)
        assertEquals(2543210L, r.balancePaise)
        assertEquals("Rajesh Yadav", r.merchant)
    }

    @Test fun sbiAtm() {
        val r = p("VK-ATMSBI", "Dear Customer, Your A/C XXXXX4321 has a debit by ATM of Rs 2,000.00 on 10Dec26. Avl Bal Rs 23,000.00. Not you? Call 1800111109")!!
        assertEquals(SmsKind.DEBIT, r.kind)
        assertEquals(200000L, r.amountPaise)
        assertEquals(2300000L, r.balancePaise)
        assertEquals("ATM withdrawal", r.merchant)
    }

    @Test fun kotakUpiSent() {
        val r = p("JD-KOTAKB", "Sent Rs.250.00 from Kotak Bank AC X5678 to swiggy.stores@icici on 15-12-26.UPI Ref 434512345678. Not you, https://kotak.com/KBANKT/Fraud")!!
        assertEquals(SmsKind.DEBIT, r.kind)
        assertEquals("5678", r.last4)
        assertEquals(25000L, r.amountPaise)
        assertEquals("swiggy.stores@icici", r.vpa)
        assertEquals("Swiggy Stores", r.merchant)
    }

    @Test fun kotakUpiReceived() {
        val r = p("AX-KOTAKB", "Received Rs.500.00 in your Kotak Bank AC X5678 from rahul.k@okaxis on 14-12-26.UPI Ref:434512345678.")!!
        assertEquals(SmsKind.CREDIT, r.kind)
        assertEquals(50000L, r.amountPaise)
        assertEquals("rahul.k@okaxis", r.vpa)
        assertEquals("Rahul K", r.merchant)
    }

    @Test fun kotakCreditWithBalance() {
        val r = p("VM-KOTAKB", "Rs.1000.00 is credited to your Kotak Bank a/c XX5678 on 14-Dec-26 by NEFT. Avl bal Rs.5,200.00")!!
        assertEquals(SmsKind.CREDIT, r.kind)
        assertEquals(100000L, r.amountPaise)
        assertEquals(520000L, r.balancePaise)
    }

    @Test fun cardBillFromBank() {
        val r = p("VM-SBIUPI", "Dear UPI user A/C X4321 debited by 12000.0 on date 18Dec26 trf to ICICI Credit Card Refno 434512345678. -SBI")!!
        assertEquals(SmsKind.DEBIT, r.kind)
        assertTrue(r.towardsCard)
    }

    @Test fun ignoresOtpAndPromos() {
        assertNull(p("VM-ICICIT", "123456 is the OTP for txn of INR 850.00 at SWIGGY on ICICI Bank Card XX1234. Do not share."))
        assertNull(p("VM-KOTAKB", "You are eligible for a pre-approved loan of Rs 5,00,000. Apply now!"))
        assertNull(p("VM-SBIUPI", "Rahul has requested money of Rs 200 from you on UPI."))
        assertNull(p("VM-ICICIT", "Txn of INR 500.00 on ICICI Bank Card XX1234 declined due to insufficient limit."))
    }

    @Test fun ignoresUntrustedSender() {
        assertNull(p("VM-SWIGGY", "Rs 250 spent on your order. Enjoy!"))
        assertNull(p("+919876543210", "Sent Rs.500 to you"))
    }

    @Test fun creditFromSomeoneElsesAccountPicksYours() {
        val a = p("VM-SBIINB", "Rs 2,000.00 credited to your A/c XX4321 on 14-12-26 from A/c XX9988 of RAHUL SHARMA. Avl Bal Rs 29,982.10 -SBI")!!
        assertEquals(SmsKind.CREDIT, a.kind)
        assertEquals("4321", a.last4)
        val b = p("VM-SBIINB", "A/c XX9988 has transferred Rs 1,500.00 to your A/c XX4321 on 14-12-26 via IMPS. -SBI")!!
        assertEquals("4321", b.last4)
        assertEquals(SmsKind.CREDIT, b.kind)
        val c = p("VM-KOTAKB", "IMPS of Rs 3,000.00 from A/c XX7777 credited to Kotak Bank A/c XX5678 on 14-Dec-26")!!
        assertEquals("5678", c.last4)
        assertEquals(listOf("5678", "7777"), c.last4Candidates)
    }

    @Test fun debitToSomeoneElsesAccountPicksYours() {
        val r = p("VM-SBIINB", "Your A/c XX4321 debited by Rs 10,000.00 on 14-12-26 and credited to A/c XX5678 (IMPS Ref 4345). -SBI")!!
        assertEquals(SmsKind.DEBIT, r.kind)
        assertEquals("4321", r.last4)
        assertEquals(listOf("4321", "5678"), r.last4Candidates)
    }

    @Test fun namesReadNicely() {
        assertEquals("Raju Tea Stall", SmsParser.titleCase("RAJU TEA STALL"))
        assertEquals("Amazon Pay India", SmsParser.titleCase("AMAZON PAY INDIA"))
        assertEquals("IRCTC Ticket", SmsParser.titleCase("IRCTC TICKET"))
    }

    @Test fun indianAmountFormat() {
        assertEquals(12345678L, SmsParser.toPaise("1,23,456.78"))
        assertEquals(25000L, SmsParser.toPaise("250"))
        assertNotNull(SmsParser.toPaise("250.5"))
    }
}
