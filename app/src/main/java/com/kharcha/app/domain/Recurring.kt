package com.kharcha.app.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

data class Spend(val merchantKey: String, val merchant: String, val amountPaise: Long, val date: LocalDate, val accountId: Long?)

data class RecurringPayment(
    val merchant: String,
    val typicalPaise: Long,
    val lastDate: LocalDate,
    val nextExpected: LocalDate,
    val times: Int,
    val accountId: Long?,
)

/** Spots repeating charges (subscriptions, rent, recharges): same merchant, similar amount, about a month apart. */
object RecurringDetector {

    fun detect(spends: List<Spend>, today: LocalDate): List<RecurringPayment> =
        spends.groupBy { it.merchantKey }.mapNotNull { (_, list) -> check(list.sortedBy { it.date }, today) }
            .sortedBy { it.nextExpected }

    private fun check(list: List<Spend>, today: LocalDate): RecurringPayment? {
        if (list.size < 2) return null
        val typical = list.map { it.amountPaise }.sorted()[list.size / 2]
        // Keep the charges close to the usual amount (a one-off bigger order at the same shop isn't a subscription).
        val similar = list.filter { abs(it.amountPaise - typical) <= typical * 0.15 }
        if (similar.size < 2) return null
        // One charge per month: collapse charges in the same month.
        val monthly = similar.distinctBy { it.date.year * 12 + it.date.monthValue }
        if (monthly.size < 2) return null
        val gaps = monthly.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.date, b.date) }
        if (gaps.any { it !in 24..38 }) return null
        val last = monthly.last()
        // Stopped subscriptions drop off after two missed months.
        if (ChronoUnit.DAYS.between(last.date, today) > 70) return null
        val avgGap = gaps.average().toLong()
        return RecurringPayment(
            merchant = last.merchant,
            typicalPaise = typical,
            lastDate = last.date,
            nextExpected = last.date.plusDays(avgGap),
            times = monthly.size,
            accountId = last.accountId,
        )
    }
}
