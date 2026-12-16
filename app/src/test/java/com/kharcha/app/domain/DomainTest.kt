package com.kharcha.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class DomainTest {

    @Test fun indianGrouping() {
        assertEquals("₹1,23,456", rupees(12345600))
        assertEquals("₹850", rupees(85000))
        assertEquals("₹1,000.50", rupees(100050))
        assertEquals("₹12,34,56,789", rupees(123456789_00))
        assertEquals("−₹500", rupees(-50000))
        assertEquals(125050L, parseRupees("1,250.50"))
        assertNull(parseRupees("abc"))
    }

    @Test fun cycleAfterStatementDay() {
        val c = BillingCycle.forDate(LocalDate.of(2026, 12, 16), 3)
        assertEquals(LocalDate.of(2026, 12, 4), c.start)
        assertEquals(LocalDate.of(2027, 1, 3), c.end)
        assertEquals(LocalDate.of(2027, 1, 20), c.dueDate(20))
    }

    @Test fun cycleOnStatementDay() {
        val c = BillingCycle.forDate(LocalDate.of(2026, 12, 3), 3)
        assertEquals(LocalDate.of(2026, 11, 4), c.start)
        assertEquals(LocalDate.of(2026, 12, 3), c.end)
        assertEquals(LocalDate.of(2026, 12, 20), c.dueDate(20))
        assertEquals(LocalDate.of(2026, 10, 4), c.previous(3).start)
    }

    @Test fun cycleShortMonth() {
        val c = BillingCycle.forDate(LocalDate.of(2027, 2, 15), 31)
        assertEquals(LocalDate.of(2027, 2, 1), c.start)
        assertEquals(LocalDate.of(2027, 2, 28), c.end)
    }

    @Test fun emiCount() {
        val e = EmiPlan(250000, 6, YearMonth.of(2026, 10))
        assertEquals(0, e.billedBy(YearMonth.of(2026, 9)))
        assertEquals(3, e.billedBy(YearMonth.of(2026, 12)))
        assertEquals(6, e.billedBy(YearMonth.of(2027, 8)))
        assertTrue(e.isActiveIn(YearMonth.of(2027, 3)))
    }

    @Test fun categories() {
        assertEquals(Categories.FOOD, Categorizer.guess("Swiggy", null))
        assertEquals(Categories.TRAVEL, Categorizer.guess("Uber India", null))
        assertEquals(Categories.CASH, Categorizer.guess("ATM withdrawal", null))
        assertEquals(Categories.GROCERIES, Categorizer.guess(null, "blinkit.payu@hdfcbank"))
        assertNull(Categorizer.guess("Rahul Sharma", null))
        assertEquals("zomato", Categorizer.merchantKey("Zomato Ltd", null))
        assertEquals("swiggy", Categorizer.merchantKey("SWIGGY", null))
    }

    @Test fun recurring() {
        val d = LocalDate.of(2026, 9, 12)
        val spends = listOf(
            Spend("netflix", "Netflix", 64900, d, 1),
            Spend("netflix", "Netflix", 64900, d.plusMonths(1), 1),
            Spend("netflix", "Netflix", 64900, d.plusMonths(2), 1),
            Spend("swiggy", "Swiggy", 30000, d, 1),
            Spend("swiggy", "Swiggy", 45000, d.plusDays(3), 1),
            Spend("swiggy", "Swiggy", 28000, d.plusDays(5), 1),
        )
        val r = RecurringDetector.detect(spends, LocalDate.of(2026, 12, 1))
        assertEquals(1, r.size)
        assertEquals("Netflix", r[0].merchant)
        assertEquals(LocalDate.of(2026, 12, 12), r[0].nextExpected)
    }
}
