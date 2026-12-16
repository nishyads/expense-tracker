package com.kharcha.app.data

import com.kharcha.app.domain.BillingCycle
import com.kharcha.app.domain.EmiPlan
import com.kharcha.app.domain.RecurringDetector
import com.kharcha.app.domain.RecurringPayment
import com.kharcha.app.domain.Spend
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

fun EmiEntity.plan(): EmiPlan? = runCatching { EmiPlan(monthlyPaise, months, YearMonth.parse(firstMonth)) }.getOrNull()

/** Everything in the app at one moment, with the sums the screens need. */
data class Snapshot(
    val accounts: List<AccountEntity>,
    val txns: List<TxnEntity>,
    val people: List<PersonEntity>,
    val emis: List<EmiEntity>,
    val settlements: List<SettlementEntity>,
    /** Card-only mode: bank accounts are treated as hidden everywhere. */
    val cardOnly: Boolean = false,
) {
    private val visibleIds = accounts.filter { !it.hidden }.map { it.id }.toSet()

    private val trackFrom = accounts.associate { it.id to it.trackFrom }

    /** False for transactions before an account's "start fresh" date. */
    fun inTrackedPeriod(t: TxnEntity) = t.time >= (trackFrom[t.accountId] ?: 0L)

    /** Tracked transactions in visible accounts (or manual ones with no account), newest first. */
    val visible: List<TxnEntity> = txns.filter {
        !it.excluded && (it.accountId == null || it.accountId in visibleIds) && inTrackedPeriod(it)
    }

    /** Transactions marked "don't track" (deleted ones excluded). */
    val notTracked: List<TxnEntity> = txns.filter { it.excluded && it.accountId != -1L }

    val cards get() = accounts.filter { it.isCard && !it.hidden }
    val banks get() = accounts.filter { !it.isCard && !it.hidden }
    val review get() = visible.filter { it.needsReview && !it.excluded }
    fun personName(id: Long?) = if (id == null) "Me" else people.firstOrNull { it.id == id }?.name ?: "Someone"
    fun account(id: Long?) = accounts.firstOrNull { it.id == id }
}

/** One card's current bill cycle, split by whose spending it is. */
data class CardCycle(
    val card: AccountEntity,
    val cycle: BillingCycle,
    val minePaise: Long,
    val othersPaise: Long,
    val emiMinePaise: Long,
    val emiOthersPaise: Long,
    val byPerson: List<Pair<Long, Long>>,
    val txns: List<TxnEntity>,
    val lastBill: LastBill?,
) {
    val totalPaise get() = minePaise + othersPaise + emiMinePaise + emiOthersPaise
    val myTotalPaise get() = minePaise + emiMinePaise
    val othersTotalPaise get() = othersPaise + emiOthersPaise
}

/** The bill already generated and whether it has been paid. */
data class LastBill(
    val amountPaise: Long,
    val minDuePaise: Long?,
    val dueDate: LocalDate,
    val paidPaise: Long,
    val fromStatement: Boolean,
) {
    val isPaid get() = paidPaise >= amountPaise - 100 // within a rupee
    val leftPaise get() = (amountPaise - paidPaise).coerceAtLeast(0)
}

data class PersonBalance(
    val person: PersonEntity,
    /** Spends and EMI instalments put on your accounts for them. */
    val chargedPaise: Long,
    /** What they've paid back (tagged money in + recorded payments). */
    val paidBackPaise: Long,
    val activeEmis: Int,
) {
    val owedPaise get() = chargedPaise - paidBackPaise
}

data class BankBalance(val paise: Long, val asOf: Long, val workedOut: Boolean)

data class CardLimit(val availablePaise: Long, val limitPaise: Long?, val asOf: Long) {
    val usedPaise get() = limitPaise?.let { (it - availablePaise).coerceAtLeast(0) }
    val usedFraction get() = limitPaise?.takeIf { it > 0 }?.let { (usedPaise!!.toFloat() / it).coerceIn(0f, 1f) }
}

object Ledger {

    /**
     * Available limit right now: the last figure the bank sent, minus card spends since then,
     * plus payments and refunds since then.
     */
    fun cardLimit(s: Snapshot, card: AccountEntity): CardLimit? {
        val base = card.limitPaise ?: card.creditLimitPaise ?: return null
        val since = if (card.limitPaise != null) card.limitAt else 0L
        val after = s.txns.filter { it.accountId == card.id && it.time > since }
        val net = after.sumOf {
            when (it.kind) {
                Kinds.SPEND -> -it.amountPaise
                Kinds.REFUND, Kinds.CARD_PAYMENT -> it.amountPaise
                else -> 0
            }
        }
        val avail = (base + net).let { a -> card.creditLimitPaise?.let { minOf(a, it) } ?: a }
        return CardLimit(avail, card.creditLimitPaise, maxOf(since, after.maxOfOrNull { it.time } ?: since))
    }

    /** The balance at a given moment, worked out from the anchor (last bank figure or one you set). */
    fun bankBalanceAt(s: Snapshot, a: AccountEntity, at: Long): Long? {
        val anchor = a.balancePaise ?: return null
        fun effect(t: TxnEntity) = if (Kinds.isOut(t.kind)) -t.amountPaise else t.amountPaise
        val mine = s.txns.filter { it.accountId == a.id }
        return if (a.balanceAt <= at) anchor + mine.filter { it.time > a.balanceAt && it.time <= at }.sumOf { effect(it) }
        else anchor - mine.filter { it.time > at && it.time <= a.balanceAt }.sumOf { effect(it) }
    }

    /**
     * A bank account's balance: the last balance the bank sent (or you set), then every
     * transaction after it. Card bill payments and transfers move the balance even though
     * they aren't spending; "don't track" ones still count, because the money really moved.
     */
    fun bankBalance(s: Snapshot, a: AccountEntity): BankBalance? {
        val anchor = a.balancePaise ?: return null
        val after = s.txns.filter { it.accountId == a.id && it.time > a.balanceAt }
        if (after.isEmpty()) return BankBalance(anchor, a.balanceAt, false)
        val net = after.sumOf { if (Kinds.isOut(it.kind)) -it.amountPaise else it.amountPaise }
        return BankBalance(anchor + net, maxOf(a.balanceAt, after.maxOf { it.time }), true)
    }

    /** Signed spending effect of a transaction: spends add, refunds subtract, the rest is ignored. */
    fun spendEffect(t: TxnEntity): Long = when {
        t.excluded -> 0
        t.kind == Kinds.SPEND -> t.amountPaise
        t.kind == Kinds.REFUND -> -t.amountPaise
        else -> 0
    }

    fun cardCycle(s: Snapshot, card: AccountEntity, today: LocalDate, cycle: BillingCycle = BillingCycle.forDate(today, card.statementDay)): CardCycle {
        val inCycle = s.txns.filter { it.accountId == card.id && it.time.toLocalDate() in cycle }
        var mine = 0L
        var others = 0L
        val perPerson = mutableMapOf<Long, Long>()
        inCycle.forEach { t ->
            val e = spendEffect(t)
            if (e == 0L) return@forEach
            if (t.personId == null) mine += e else {
                others += e
                perPerson[t.personId] = (perPerson[t.personId] ?: 0) + e
            }
        }
        // EMI instalments are billed once a month on the statement in this cycle.
        val billMonth = YearMonth.from(cycle.end)
        var emiMine = 0L
        var emiOthers = 0L
        s.emis.filter { it.accountId == card.id || (it.accountId == null && s.cards.firstOrNull()?.id == card.id) }.forEach { emi ->
            val plan = emi.plan() ?: return@forEach
            if (!plan.isActiveIn(billMonth)) return@forEach
            if (emi.personId == null) emiMine += emi.monthlyPaise else {
                emiOthers += emi.monthlyPaise
                perPerson[emi.personId] = (perPerson[emi.personId] ?: 0) + emi.monthlyPaise
            }
        }
        return CardCycle(
            card = card,
            cycle = cycle,
            minePaise = mine,
            othersPaise = others,
            emiMinePaise = emiMine,
            emiOthersPaise = emiOthers,
            byPerson = perPerson.entries.sortedByDescending { it.value }.map { it.key to it.value },
            txns = inCycle.filter { !it.excluded }.sortedByDescending { it.time },
            lastBill = lastBill(s, card, today),
        )
    }

    /** The latest bill: from the statement SMS if we have one, else worked out from the previous cycle. */
    fun lastBill(s: Snapshot, card: AccountEntity, today: LocalDate): LastBill? {
        val current = BillingCycle.forDate(today, card.statementDay)
        val prev = current.previous(card.statementDay)
        val statementDue = card.dueDate?.let { LocalDate.ofEpochDay(it) }
        val fromStatement = card.statementPaise != null && statementDue != null && card.statementAt > 0 &&
            !card.statementAt.toLocalDate().isBefore(prev.end.minusDays(3))
        val (amount, due, since) = if (fromStatement) {
            Triple(card.statementPaise!!, statementDue!!, card.statementAt.toLocalDate())
        } else {
            val total = s.txns.filter { it.accountId == card.id && it.time.toLocalDate() in prev }.sumOf { spendEffect(it) } +
                s.emis.filter { it.accountId == card.id }.mapNotNull { it.plan() }
                    .filter { it.isActiveIn(YearMonth.from(prev.end)) }.sumOf { it.monthlyPaise }
            if (total <= 0) return null
            Triple(total, prev.dueDate(card.dueDay), prev.end)
        }
        val paid = s.txns.filter {
            it.accountId == card.id && it.kind == Kinds.CARD_PAYMENT && !it.time.toLocalDate().isBefore(since)
        }.sumOf { it.amountPaise }
        return LastBill(amount, if (fromStatement) card.minDuePaise else null, due, paid, fromStatement)
    }

    fun balances(s: Snapshot, today: LocalDate): List<PersonBalance> {
        val month = YearMonth.from(today)
        return s.people.map { p ->
            val spends = s.txns.filter { it.personId == p.id }.sumOf { spendEffect(it) }
            val emis = s.emis.filter { it.personId == p.id }
            val emiBilled = emis.sumOf { e -> e.plan()?.let { it.billedBy(month) * e.monthlyPaise } ?: 0 }
            val tagged = s.txns.filter { it.personId == p.id && it.kind == Kinds.INCOME && !it.excluded }.sumOf { it.amountPaise }
            val recorded = s.settlements.filter { it.personId == p.id }.sumOf { it.amountPaise }
            PersonBalance(
                person = p,
                chargedPaise = spends + emiBilled,
                paidBackPaise = tagged + recorded,
                activeEmis = emis.count { e -> e.plan()?.let { it.remainingAfter(month) > 0 } == true },
            )
        }.sortedByDescending { it.owedPaise }
    }

    data class MonthFlow(val inPaise: Long, val outPaise: Long)

    /** Money in and out of bank accounts in a month (card bill payments and own transfers left out of "out"). */
    fun bankFlow(s: Snapshot, month: YearMonth): MonthFlow {
        val bankIds = s.banks.map { it.id }.toSet()
        val inMonth = s.visible.filter { (it.accountId in bankIds) && YearMonth.from(it.time.toLocalDate()) == month }
        return MonthFlow(
            inPaise = inMonth.filter { it.kind == Kinds.INCOME || it.kind == Kinds.REFUND }.sumOf { it.amountPaise },
            outPaise = inMonth.filter { it.kind == Kinds.SPEND }.sumOf { it.amountPaise },
        )
    }

    enum class Source(val label: String) { ALL("All"), CARD("Card only"), BANK("Bank only") }

    fun inSource(s: Snapshot, t: TxnEntity, source: Source): Boolean = when (source) {
        Source.ALL -> true
        Source.CARD -> s.account(t.accountId)?.isCard == true
        Source.BANK -> s.account(t.accountId)?.isCard != true
    }

    /** Spending by category for the given dates, from the chosen accounts. */
    fun byCategory(s: Snapshot, from: LocalDate, to: LocalDate, mineOnly: Boolean, source: Source = Source.ALL): List<Pair<String, Long>> =
        s.visible.filter { val d = it.time.toLocalDate(); !d.isBefore(from) && !d.isAfter(to) }
            .filter { !mineOnly || it.personId == null }
            .filter { inSource(s, it, source) }
            .groupBy { it.category }
            .mapValues { (_, l) -> l.sumOf { spendEffect(it) } }
            .filter { it.value > 0 }
            .entries.sortedByDescending { it.value }.map { it.key to it.value }

    fun recurring(s: Snapshot, today: LocalDate): List<RecurringPayment> =
        RecurringDetector.detect(
            s.visible.filter { it.kind == Kinds.SPEND && !it.excluded && it.merchantKey.isNotBlank() }
                .map { Spend(it.merchantKey, it.merchant, it.amountPaise, it.time.toLocalDate(), it.accountId) },
            today,
        )
}
