package com.kharcha.app

import android.Manifest
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast

import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.kharcha.app.domain.BillingCycle
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Not a pass/fail test: loads realistic bank messages, walks through every screen like a person would,
 * and saves a screenshot of each step (pulled off the emulator by the UI check workflow).
 * Each step is independent, so one problem doesn't hide the rest.
 */
@RunWith(AndroidJUnit4::class)
class Walkthrough {

    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.POST_NOTIFICATIONS,
    )

    private val instr = InstrumentationRegistry.getInstrumentation()
    private val app get() = instr.targetContext.applicationContext as KharchaApp
    private val dir by lazy { File(instr.targetContext.filesDir, "screens").apply { deleteRecursively(); mkdirs() } }
    private val log = StringBuilder()
    private var n = 0

    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(600)
        compose.waitForIdle()
        n++
        val bmp: Bitmap? = instr.uiAutomation.takeScreenshot()
        if (bmp == null) { log.append("screenshot $name failed\n"); return }
        File(dir, "%02d-%s.png".format(n, name)).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun step(name: String, block: () -> Unit) {
        try {
            block()
            log.append("OK   $name\n")
        } catch (t: Throwable) {
            log.append("FAIL $name: ${t.javaClass.simpleName}: ${t.message?.lineSequence()?.take(6)?.joinToString(" | ")}\n")
            runCatching { shot("FAILED-$name") }
        }
        File(dir, "steps.txt").writeText(log.toString())
    }

    /** The on-screen back arrow when there is one (the system back key can be eaten by the keyboard). */
    private fun back() {
        val arrow = compose.onAllNodes(hasContentDescription("Back"))
        if (arrow.fetchSemanticsNodes().isNotEmpty()) arrow.onFirst().performClick()
        else instr.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        settle()
    }

    /** Lets screen changes finish before the next step looks for something. */
    private fun settle() { compose.waitForIdle(); Thread.sleep(700); compose.waitForIdle() }

    private fun tab(label: String) {
        compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        settle()
    }

    private fun click(text: String) { compose.onAllNodesWithText(text).onFirst().performClick(); settle() }

    /** Scrolls the list until a row with this text is on screen, then taps it. */
    private fun scrollToAndClick(text: String) {
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText(text))
        click(text)
    }
    private fun swipeUp() = compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }
    private fun swipeDown() = compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeDown() }

    @Test
    fun walkThrough() {
        app.settings.onboarded = true
        app.settings.balancesConfirmedFor = java.time.YearMonth.now().toString()
        runBlocking {
            app.repository.seedIfEmpty()
            sampleMessages().forEach { (sender, body, time) -> app.repository.ingest(sender, body, time) }
        }
        ActivityScenario.launch(MainActivity::class.java)

        step("home") { shot("home-top") }
        step("home scroll") { swipeUp(); shot("home-middle"); swipeUp(); shot("home-bottom"); swipeDown(); swipeDown(); swipeDown() }

        step("needs a tag") { compose.onAllNodesWithText("to tag", substring = true).onFirst().performClick(); settle(); shot("review") }
        step("tag to new person") {
            compose.onAllNodesWithText("+ Add").onFirst().performClick()
            shot("add-person-dialog")
            compose.onAllNodes(hasSetTextAction()).onLast().performTextInput("Brother")
            click("Save")
            shot("review-person-picked")
            compose.onAllNodesWithText("Done").onFirst().performClick()
            shot("review-after-done")
        }
        step("tag second") {
            compose.onAllNodesWithText("+ Add").onFirst().performClick()
            compose.onAllNodes(hasSetTextAction()).onLast().performTextInput("Rahul")
            click("Save")
            compose.onAllNodesWithText("🍔 Food").onFirst().performClick()
            compose.onAllNodesWithText("Done").onFirst().performClick()
            shot("review-second-done")
        }
        step("back home") { back(); shot("home-after-tagging") }

        step("people") { tab("People"); shot("people") }
        step("person") { click("Brother"); shot("person-brother") }
        step("add emi") {
            click("Add EMI")
            val fields = compose.onAllNodes(hasSetTextAction())
            fields[0].performTextInput("iPhone")
            fields[1].performTextInput("4500")
            fields[2].performTextClearance()
            fields[2].performTextInput("12")
            shot("emi-dialog")
            compose.onAllNodesWithText("Save").onLast().performClick()
            shot("person-with-emi")
        }
        step("record payment") {
            click("Record payment")
            shot("payment-dialog")
            click("Cancel")
        }
        step("people after") { back(); shot("people-after") }
        step("all-in-one home check") { tab("Home"); shot("home-with-emi") }

        step("spends") { tab("Spends"); shot("spends") }
        step("spend detail") { click("Swiggy"); shot("txn-detail"); swipeUp(); shot("txn-detail-bottom"); back() }
        step("sbi list") { click("SBI ••4321"); shot("spends-sbi-transfers") }
        step("card bill row") { scrollToAndClick("Billdesk"); shot("txn-card-bill"); back() }
        step("transfer row") { click("Kotak ••5678"); shot("spends-kotak"); scrollToAndClick("From SBI ••4321"); shot("txn-transfer"); back() }
        step("dont track") {
            click("All accounts")
            scrollToAndClick("Kapoor Traders")
            swipeUp()
            compose.onAllNodes(isToggleable()).onLast().performClick()
            shot("txn-dont-track")
            compose.onAllNodesWithText("Save").onLast().performClick()
            shot("spends-after-dont-track")
        }
        step("card cycle filter") { click("ICICI Card ••1234"); shot("spends-card-cycle") }
        step("charts") {
            click("Charts"); shot("charts-all")
            click("Card only"); shot("charts-card-only")
            click("Bank only"); shot("charts-bank-only")
            click("All"); swipeUp(); shot("charts-middle"); swipeUp(); shot("charts-bottom"); back()
        }

        step("home again") { tab("Home"); shot("home-final"); swipeUp(); shot("home-final-middle"); swipeDown() }
        step("more") { tab("More"); shot("more"); swipeUp(); shot("more-bottom"); swipeDown() }
        step("not tracked") { click("Not tracked"); shot("not-tracked"); back() }
        step("accounts") { click("Accounts and cards"); shot("accounts"); click("ICICI Card ••1234"); shot("account-dialog"); click("Cancel") }
        step("card limit") {
            click("ICICI Card ••1234")
            val f = compose.onAllNodes(hasSetTextAction())
            f.onLast().performTextInput("200000")
            shot("card-limit-dialog")
            click("Save")
        }
        step("account balance") {
            click("SBI ••4321"); shot("account-balance-dialog"); click("Cancel")
        }
        step("merge") {
            click("SBI ••1111")
            compose.onAllNodesWithText("Same as SBI ••4321").onFirst().performClick()
            shot("merge-dialog")
            click("Merge")
            shot("accounts-after-merge")
            back()
        }
        step("month start popup") {
            app.settings.balancesConfirmedFor = ""
            tab("Spends"); tab("Home")
            shot("month-start-popup")
            val fields = compose.onAllNodes(hasSetTextAction())
            fields[0].performTextClearance()
            fields[0].performTextInput("8000")
            click("Keep")
            shot("home-after-month-start")
            swipeUp(); shot("home-balances-after-month-start"); swipeDown()
        }
        step("dark mode") { tab("More"); click("Dark"); tab("Home"); shot("home-dark"); tab("Spends"); shot("spends-dark") }

        step("card only mode") {
            tab("More"); click("Card-only mode"); shot("more-card-only")
            tab("Home"); shot("home-card-only"); swipeUp(); shot("home-card-only-middle"); swipeDown()
            tab("Spends"); shot("spends-card-only")
            runBlocking { app.repository.ingest("VM-SBIUPI", "Dear UPI user A/C X4321 debited by 99.0 on date today trf to TEST CARDONLY Refno 1. -SBI", System.currentTimeMillis()) }
            tab("More"); click("Card-only mode"); tab("Spends"); shot("spends-card-only-off")
        }

        File(dir, "steps.txt").writeText(log.toString())
    }

    // ---- Fake but realistic bank messages, dated relative to today -------------------

    private fun sampleMessages(): List<Triple<String, String, Long>> {
        val today = LocalDate.now()
        val cycle = BillingCycle.forDate(today, 3)
        val prev = cycle.previous(3)
        val dmy = DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH)
        fun at(d: LocalDate, h: Int = 13) = d.atTime(h, 15).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // A day inside the current cycle, k days ago but not before it started.
        fun inCycle(k: Long) = today.minusDays(k).let { if (it.isBefore(cycle.start)) cycle.start else it }
        fun icici(amount: String, d: LocalDate, merchant: String, limit: String = "1,18,240.00") = Triple(
            "VM-ICICIT",
            "INR $amount spent using ICICI Bank Card XX1234 on ${d.format(dmy)} on $merchant. Avl Limit: INR $limit. If not you, call 1800 2662/SMS BLOCK 1234 to 9215676766.",
            at(d),
        )
        val list = mutableListOf<Triple<String, String, Long>>()

        // Previous cycle on the card, then its statement.
        list += icici("4,200.00", prev.start.plusDays(3), "MYNTRA DESIGNS")
        list += icici("649.00", prev.start.plusDays(8), "NETFLIX.COM")
        list += icici("649.00", prev.previous(3).start.plusDays(8), "NETFLIX.COM")
        list += icici("9,671.00", prev.start.plusDays(12), "CROMA RETAIL")
        list += Triple(
            "VM-ICICIT",
            "ICICI Bank Credit Card XX1234 Statement is sent to ni****@gmail.com. Total of Rs 15,169.00 or minimum of Rs 760.00 is due by ${prev.dueDate(20).format(dmy).uppercase()}.",
            at(prev.end, 9),
        )
        val paid = prev.end.plusDays(2)
        if (!paid.isAfter(today)) list += Triple(
            "JD-ICICIT",
            "Payment of INR 5,000.00 has been received on your ICICI Bank Credit Card Account 4xxx1234 on ${paid.format(dmy)}. Thank you.",
            at(paid, 18),
        )

        // This cycle on the card.
        list += icici("850.00", inCycle(1), "SWIGGY", "1,23,456.00")
        list += icici("2,340.00", inCycle(2), "AMAZON PAY INDIA")
        list += icici("1,200.00", inCycle(3), "SHARMA ENTERPRISES")
        list += icici("760.00", inCycle(4), "UBER INDIA")
        list += icici("3,450.00", inCycle(5), "DECATHLON SPORTS INDIA")
        list += icici("649.00", inCycle(6), "NETFLIX.COM")
        list += icici("2,999.00", inCycle(7), "KAPOOR TRADERS")
        list += Triple(
            "AD-ICICIT-S",
            "ICICI Bank Credit Card XX1234 debited for INR 180.00 on ${inCycle(1).format(dmy)} for UPI-434512345678-RAJU TEA STALL. To dispute call 18001080 or SMS BLOCK 1234 to 9215676766",
            at(inCycle(1), 17),
        )
        list += Triple(
            "VM-ICICIT",
            "Dear Customer, a refund of INR 499.00 from AMAZON has been credited to your ICICI Bank Credit Card XX1234 on ${inCycle(1).format(dmy)}.",
            at(inCycle(1), 20),
        )

        // SBI account.
        list += Triple("AD-SBIINB", "Your A/C XXXXX4321 Credited INR 15,000.00 on ${today.minusDays(9)} -Deposit by transfer from MR RAJESH YADAV. Avl Bal INR 31,432.10-SBI", at(today.minusDays(9), 10))
        list += Triple("VM-SBIUPI", "Dear UPI user A/C X4321 debited by 250.0 on date ${today.minusDays(3)} trf to BLINKIT Refno 434512345678. If not u? call 1800111109. -SBI", at(today.minusDays(3)))
        list += Triple("VM-SBIUPI", "Dear UPI user A/C X4321 debited by 1200.0 on date ${today.minusDays(2)} trf to ANIL KUMAR Refno 434512345679. If not u? call 1800111109. -SBI", at(today.minusDays(2)))
        list += Triple("VK-ATMSBI", "Dear Customer, Your A/C XXXXX4321 has a debit by ATM of Rs 2,000.00 on ${today.minusDays(1)}. Avl Bal Rs 27,982.10. Not you? Call 1800111109", at(today.minusDays(1), 11))

        // Kotak account.
        list += Triple("VM-KOTAKB", "Rs.5000.00 is credited to your Kotak Bank a/c XX5678 on ${today.minusDays(8)} by NEFT. Avl bal Rs.12,840.00", at(today.minusDays(8)))
        list += Triple("JD-KOTAKB", "Sent Rs.320.00 from Kotak Bank AC X5678 to zomato@hdfcbank on ${today.minusDays(2)}.UPI Ref 434512345680. Not you, https://kotak.com/KBANKT/Fraud", at(today.minusDays(2), 21))
        list += Triple("AX-KOTAKB", "Received Rs.500.00 in your Kotak Bank AC X5678 from rahul.k@okaxis on ${today.minusDays(1)}.UPI Ref:434512345681.", at(today.minusDays(1), 19))

        // Savings moved SBI -> Kotak (should pair up as a transfer, not spend/income).
        list += Triple("VM-SBIINB", "Your A/c XX4321 debited by Rs 10,000.00 on ${today.minusDays(4)} and credited to A/c XX5678 (IMPS Ref 434599). -SBI", at(today.minusDays(4), 9))
        list += Triple("VM-KOTAKB", "Rs.10000.00 is credited to your Kotak Bank a/c XX5678 on ${today.minusDays(4)} by IMPS. Avl bal Rs.22,840.00", at(today.minusDays(4), 10))
        // Money from a friend's account: must land in SBI ••4321, not create a new account.
        list += Triple("VM-SBIINB", "Rs 2,000.00 credited to your A/c XX4321 on ${today.minusDays(3)} from A/c XX9988 of AMIT VERMA. Avl Bal Rs 29,982.10 -SBI", at(today.minusDays(3), 16))
        // An old SBI account number (to test merging).
        list += Triple("AD-SBIINB", "Your A/C XXXXX1111 Credited INR 300.00 on ${today.minusDays(6)} -Deposit by transfer from MR SURESH. Avl Bal INR 300.00-SBI", at(today.minusDays(6)))
        // Card bill paid from SBI through a payment gateway (should pair with the ICICI "payment received").
        if (!paid.isAfter(today)) list += Triple(
            "VM-SBIUPI",
            "Dear UPI user A/C X4321 debited by 5000.0 on date $paid trf to BILLDESK Refno 434512345690. If not u? call 1800111109. -SBI",
            at(paid, 17),
        )

        // Should all be ignored.
        list += Triple("VM-ICICIT", "123456 is the OTP for txn of INR 850.00 at SWIGGY on ICICI Bank Card XX1234. Do not share.", at(today))
        list += Triple("VM-KOTAKB", "You are eligible for a pre-approved loan of Rs 5,00,000. Apply now!", at(today))
        list += Triple("VM-SWIGGY", "Rs 250 spent on your order. Enjoy!", at(today))

        return list.sortedBy { it.third }.filter { it.third <= System.currentTimeMillis() }
    }
}
