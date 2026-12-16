package com.kharcha.app.domain

import com.kharcha.app.data.AccountEntity
import com.kharcha.app.data.AccountTypes
import com.kharcha.app.data.EmiEntity
import com.kharcha.app.data.Kinds
import com.kharcha.app.data.Ledger
import com.kharcha.app.data.PersonEntity
import com.kharcha.app.data.SettlementEntity
import com.kharcha.app.data.Snapshot
import com.kharcha.app.data.TxnEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LedgerTest {
    private fun at(d: LocalDate) = d.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val card = AccountEntity(id = 1, bank = "ICICI", type = AccountTypes.CARD, last4 = "1234", name = "ICICI Card", statementDay = 3, dueDay = 20)
    private val sbi = AccountEntity(id = 2, bank = "SBI", type = AccountTypes.BANK, last4 = "4321", name = "SBI")
    private val bro = PersonEntity(id = 7, name = "Brother")
    private val today = LocalDate.of(2026, 12, 16)

    private fun spend(id: Long, amt: Long, d: LocalDate, person: Long? = null, acc: Long = 1, kind: String = Kinds.SPEND, excluded: Boolean = false) =
        TxnEntity(id = id, accountId = acc, amountPaise = amt, kind = kind, merchant = "M$id", category = "Food", personId = person, time = at(d), excluded = excluded)

    @Test fun cardCycleSplitsMineAndOthers() {
        val txns = listOf(
            spend(1, 100_00, LocalDate.of(2026, 12, 5)),
            spend(2, 50_00, LocalDate.of(2026, 12, 10), person = 7),
            spend(3, 999_00, LocalDate.of(2026, 12, 3)),            // previous cycle
            spend(4, 20_00, LocalDate.of(2026, 12, 12), kind = Kinds.REFUND),
            spend(5, 500_00, LocalDate.of(2026, 12, 14), kind = Kinds.CARD_PAYMENT),
            spend(6, 70_00, LocalDate.of(2026, 12, 15), excluded = true),
        )
        val emis = listOf(EmiEntity(id = 1, personId = 7, accountId = 1, label = "Phone", monthlyPaise = 2000_00, months = 6, firstMonth = "2026-11"))
        val s = Snapshot(listOf(card, sbi), txns, listOf(bro), emis, emptyList())
        val c = Ledger.cardCycle(s, card, today)
        assertEquals(LocalDate.of(2026, 12, 4), c.cycle.start)
        assertEquals(80_00L, c.minePaise)                // 100 - 20 refund
        assertEquals(50_00L, c.othersPaise)
        assertEquals(2000_00L, c.emiOthersPaise)         // Jan 2027 statement, EMI active
        assertEquals(2130_00L, c.totalPaise)
        val bill = c.lastBill!!
        // Previous cycle (4 Nov – 3 Dec): spend 999 + EMI 2000 billed on Dec statement.
        assertEquals(2999_00L, bill.amountPaise)
        assertEquals(LocalDate.of(2026, 12, 20), bill.dueDate)
        assertEquals(500_00L, bill.paidPaise)
        assertTrue(!bill.isPaid)
    }

    @Test fun statementWinsOverWorkedOut() {
        val withStatement = card.copy(statementPaise = 3000_00, minDuePaise = 150_00, dueDate = LocalDate.of(2026, 12, 21).toEpochDay(), statementAt = at(LocalDate.of(2026, 12, 3)))
        val s = Snapshot(listOf(withStatement), listOf(spend(9, 3000_00, LocalDate.of(2026, 12, 18), kind = Kinds.CARD_PAYMENT)), emptyList(), emptyList(), emptyList())
        val bill = Ledger.lastBill(s, withStatement, LocalDate.of(2026, 12, 19))!!
        assertTrue(bill.fromStatement)
        assertEquals(LocalDate.of(2026, 12, 21), bill.dueDate)
        assertTrue(bill.isPaid)
    }

    @Test fun owedAddsEmisAndSubtractsPayments() {
        val txns = listOf(
            spend(1, 300_00, LocalDate.of(2026, 11, 5), person = 7),
            spend(2, 100_00, LocalDate.of(2026, 12, 1), person = 7, acc = 2, kind = Kinds.INCOME), // he paid back by UPI
        )
        val emis = listOf(EmiEntity(id = 1, personId = 7, accountId = 1, label = "Phone", monthlyPaise = 2000_00, months = 6, firstMonth = "2026-11"))
        val pays = listOf(SettlementEntity(id = 1, personId = 7, amountPaise = 1000_00, time = at(today)))
        val s = Snapshot(listOf(card, sbi), txns, listOf(bro), emis, pays)
        val b = Ledger.balances(s, today).single()
        assertEquals(300_00L + 2 * 2000_00L, b.chargedPaise)   // Nov + Dec instalments
        assertEquals(1100_00L, b.paidBackPaise)
        assertEquals(3200_00L, b.owedPaise)
        assertEquals(1, b.activeEmis)
    }

    @Test fun bankFlowIgnoresCardPaymentTransfers() {
        val txns = listOf(
            spend(1, 5000_00, LocalDate.of(2026, 12, 1), acc = 2, kind = Kinds.INCOME),
            spend(2, 200_00, LocalDate.of(2026, 12, 2), acc = 2),
            spend(3, 3000_00, LocalDate.of(2026, 12, 18), acc = 2, kind = Kinds.TRANSFER),
        )
        val s = Snapshot(listOf(card, sbi), txns, emptyList(), emptyList(), emptyList())
        val f = Ledger.bankFlow(s, java.time.YearMonth.of(2026, 12))
        assertEquals(5000_00L, f.inPaise)
        assertEquals(200_00L, f.outPaise)
    }

    @Test fun balanceMovesWithCardBillAndTransfers() {
        val t0 = at(LocalDate.of(2026, 12, 10))
        val acc = sbi.copy(balancePaise = 50_000_00, balanceAt = t0)
        val txns = listOf(
            spend(1, 48_000_00, LocalDate.of(2026, 12, 12), acc = 2, kind = Kinds.TRANSFER),        // card bill: not spending, but moves money
            spend(2, 500_00, LocalDate.of(2026, 12, 13), acc = 2, kind = Kinds.SPEND, excluded = true), // not tracked, still moved
            spend(3, 1_000_00, LocalDate.of(2026, 12, 14), acc = 2, kind = Kinds.SELF_IN),
            spend(4, 9_999_00, LocalDate.of(2026, 12, 9), acc = 2, kind = Kinds.SPEND),            // before the anchor: already in it
        )
        val s = Snapshot(listOf(card, acc), txns, emptyList(), emptyList(), emptyList())
        val b = Ledger.bankBalance(s, acc)!!
        assertEquals(2_500_00L, b.paise)
        assertTrue(b.workedOut)
        // Balance on the 1st, worked backwards from the anchor: 50,000 + 9,999 spent on the 9th.
        val first = at(LocalDate.of(2026, 12, 1))
        assertEquals(59_999_00L, Ledger.bankBalanceAt(s, acc, first))
        // Start fresh: earlier transactions drop out of every list.
        val fresh = acc.copy(trackFrom = at(LocalDate.of(2026, 12, 13)))
        val s2 = Snapshot(listOf(card, fresh), txns, emptyList(), emptyList(), emptyList())
        assertEquals(listOf(3L), s2.visible.map { it.id })
    }

    @Test fun availableLimitKeepsUp() {
        val t0 = at(LocalDate.of(2026, 12, 10))
        val c = card.copy(limitPaise = 1_23_456_00, limitAt = t0, creditLimitPaise = 2_00_000_00)
        val txns = listOf(
            spend(1, 1_000_00, LocalDate.of(2026, 12, 12)),
            spend(2, 5_000_00, LocalDate.of(2026, 12, 13), kind = Kinds.CARD_PAYMENT),
            spend(3, 499_00, LocalDate.of(2026, 12, 9)),                       // already in the bank's figure
        )
        val l = Ledger.cardLimit(Snapshot(listOf(c), txns, emptyList(), emptyList(), emptyList()), c)!!
        assertEquals(1_27_456_00L, l.availablePaise)
        assertEquals(72_544_00L, l.usedPaise)
    }
}
