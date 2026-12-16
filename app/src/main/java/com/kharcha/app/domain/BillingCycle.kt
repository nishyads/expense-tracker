package com.kharcha.app.domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * A credit card bill cycle. A statement on day [statementDay] covers spends from the day
 * after the previous statement up to and including the statement day.
 */
data class BillingCycle(val start: LocalDate, val end: LocalDate) {
    operator fun contains(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
    fun daysLeft(today: LocalDate) = ChronoUnit.DAYS.between(today, end).toInt()
    fun previous(statementDay: Int) = forDate(start.minusDays(1), statementDay)
    fun next(statementDay: Int) = forDate(end.plusDays(1), statementDay)

    /** The due date for the bill this cycle produces. */
    fun dueDate(dueDay: Int): LocalDate {
        val ym = YearMonth.from(end).let { if (dueDay <= end.dayOfMonth) it.plusMonths(1) else it }
        return ym.atDay(dueDay.coerceAtMost(ym.lengthOfMonth()))
    }

    companion object {
        fun forDate(date: LocalDate, statementDay: Int): BillingCycle {
            val ym = YearMonth.from(date)
            val thisStatement = ym.atDay(statementDay.coerceIn(1, ym.lengthOfMonth()))
            val end = if (!date.isAfter(thisStatement)) thisStatement
            else ym.plusMonths(1).let { it.atDay(statementDay.coerceIn(1, it.lengthOfMonth())) }
            val prevYm = YearMonth.from(end).minusMonths(1)
            val prevStatement = prevYm.atDay(statementDay.coerceIn(1, prevYm.lengthOfMonth()))
            return BillingCycle(prevStatement.plusDays(1), end)
        }
    }
}

/** A card EMI's instalments, one per month from [firstMonth] for [months] months. */
data class EmiPlan(val monthlyPaise: Long, val months: Int, val firstMonth: YearMonth) {
    val lastMonth: YearMonth get() = firstMonth.plusMonths((months - 1).toLong())

    /** How many instalments have been billed up to and including [month]. */
    fun billedBy(month: YearMonth): Int {
        if (month.isBefore(firstMonth)) return 0
        val n = ChronoUnit.MONTHS.between(firstMonth, month).toInt() + 1
        return n.coerceAtMost(months)
    }

    fun isActiveIn(month: YearMonth) = !month.isBefore(firstMonth) && !month.isAfter(lastMonth)
    fun remainingAfter(month: YearMonth) = months - billedBy(month)
}
