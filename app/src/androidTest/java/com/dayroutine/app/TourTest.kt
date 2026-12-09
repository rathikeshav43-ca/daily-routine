package com.dayroutine.app

import android.Manifest
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onRoot
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.io.FileOutputStream

/**
 * A walk through every feature, the way a new user would use it, taking a screenshot of each screen.
 * Steps keep going after a failure so one problem doesn't hide the rest; results go to files/screens/results.txt.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class TourTest {
    @get:Rule(order = 0)
    val perms: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_CALENDAR, Manifest.permission.READ_CONTACTS,
        Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.READ_MEDIA_IMAGES)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val dir by lazy { File(inst.targetContext.filesDir, "screens").apply { mkdirs() } }
    private var n = 0

    companion object { var failures = 0; val log = StringBuilder() }

    private fun shell(cmd: String) { ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() } }
    private fun settle(ms: Long = 500) { rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle() }
    private fun shot(name: String) {
        settle()
        val b: Bitmap = inst.uiAutomation.takeScreenshot() ?: return
        FileOutputStream(File(dir, String.format("%03d_%s.png", ++n, name))).use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
    private fun step(name: String, block: () -> Unit) {
        try { block(); log.append("PASS  $name\n") } catch (t: Throwable) {
            failures++; log.append("FAIL  $name — ${t.javaClass.simpleName}: ${t.message?.lineSequence()?.take(4)?.joinToString(" | ")}\n")
            try { shot("FAIL_$name") } catch (e: Throwable) { }
        }
        File(dir, "results.txt").writeText(log.toString())
    }
    /** A button is found by its words or, for icon/floating buttons, by what a screen reader says. */
    private fun node(text: String, sub: Boolean = false): SemanticsNodeInteraction =
        rule.onAllNodes(hasText(text, substring = sub) or hasContentDescription(text, substring = sub)).onFirst()
    private fun exists(text: String) = rule.onAllNodes(hasText(text) or hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty()
    private fun scrollTo(i: SemanticsNodeInteraction) = try { i.performScrollTo() } catch (e: Throwable) { i }
    private fun click(text: String, sub: Boolean = false) { scrollTo(node(text, sub)).performClick(); settle(300) }
    /** Lazy lists only compose what's on screen, so scroll the list to the item first. */
    private fun lazyClick(text: String) {
        try { rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text)) } catch (e: Throwable) { }
        click(text)
    }
    private fun type(placeholder: String, value: String) { scrollTo(rule.onAllNodes(hasSetTextAction() and hasText(placeholder, substring = true)).onFirst()).performTextInput(value); settle(200) }
    private fun typeExact(placeholder: String, value: String) { scrollTo(rule.onAllNodes(hasSetTextAction() and hasText(placeholder)).onFirst()).performTextInput(value); settle(200) }
    private fun typeAt(index: Int, value: String) { scrollTo(rule.onAllNodes(hasSetTextAction())[index]).performTextInput(value); settle(200) }
    private fun tab(label: String) { rule.onNodeWithTag("tab_$label").performClick(); settle(700) }
    /** System back that doesn't need window focus (an emulator "launcher isn't responding" dialog can steal it). */
    private fun back() { InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); settle(600) }
    private fun hideKeyboard() {
        rule.runOnUiThread { rule.activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(rule.activity.window.decorView.windowToken, 0) }
        settle(300)
    }
    /** Swipe up through the middle of the screen, so the page scrolls rather than a sideways chip row. */
    private fun scrollDown() { rule.onRoot().performTouchInput { swipeUp(startY = centerY + height * 0.25f, endY = centerY - height * 0.25f) }; settle(400) }
    private fun waitFor(text: String, ms: Long = 10_000) { rule.waitUntil(ms) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() } }

    @Test fun t1_setupAndEveryFeature() {
        step("setup: welcome") { waitFor("Welcome to Life Manager"); shot("setup_welcome"); type("Your first name", "Keshav"); click("Next") }
        step("setup: features") { shot("setup_features"); click("Next") }
        step("setup: permissions") { shot("setup_permissions"); click("Start using the app"); waitFor("Keshav", 15_000) }

        // ---------------- Today, habits, unplanned activity
        step("today") { shot("today_top"); scrollDown(); shot("today_scrolled") }
        step("habit: create") { lazyClick("+ New habit"); shot("habit_sheet"); click("🧘 Meditate"); click("Save") }
        step("habit: tick") { lazyClick("+5"); click("+5"); shot("today_habit_ticked") }
        step("extra activity") { lazyClick("+ Log something you did"); shot("extra_sheet"); type("e.g. Evening walk", "Evening walk"); click("Save"); shot("today_with_extra") }
        step("today: add activity sheet") { rule.onNodeWithContentDescription("Add activity").performClick(); settle(); shot("today_add_activity"); back() }

        // ---------------- Workout
        step("workout: profile") {
            tab("Workout"); waitFor("Set up your profile", 15_000); shot("workout_profile_form")
            type("e.g. Keshav", "Keshav"); type("years", "29"); type("172", "175"); type("78", "80"); click("Create profile"); waitFor("FUEL TODAY")
        }
        step("workout: today") { shot("workout_today"); scrollDown(); shot("workout_today_scrolled") }
        step("workout: train") { click("Train"); shot("workout_train"); click("Exercise manual"); shot("workout_manual") }
        step("workout: diet") { click("Diet"); shot("workout_diet"); click("Diary"); shot("workout_diary") }
        step("workout: log set") {
            tab("Workout"); click("Log set"); shot("workout_log_sheet"); type("e.g. Back Squat", "Back Squat"); typeExact("Reps", "8"); typeExact("kg", "60")
            click("Save entry"); settle()
        }
        step("workout: progress & history") { click("Progress"); shot("workout_progress"); click("History"); shot("workout_history") }

        // ---------------- Journal
        step("journal: home") { tab("Journal"); shot("journal_home") }
        step("journal: write") {
            click("New journal entry"); settle(); shot("journal_templates"); if (exists("Blank page")) click("Blank page"); waitFor("What happened?")
            shot("journal_editor"); type("What happened?", "Tested the whole app today. #testing"); type("Title (optional)", "Test day")
            scrollDown(); shot("journal_editor_scrolled"); hideKeyboard(); back(); shot("journal_home_with_entry")
        }
        step("journal: tabs") { click("Photos"); shot("journal_photos"); click("Tags"); shot("journal_tags"); click("Entries") }

        // ---------------- Calendar
        step("calendar") { tab("Calendar"); shot("calendar_top"); scrollDown(); shot("calendar_scrolled") }
        step("calendar: add event") { click("New event"); shot("calendar_event_sheet"); type("e.g. Dentist", "Dentist"); click("Save"); shot("calendar_after_event") }

        // ---------------- Money
        step("money: first run") { tab("Money"); shot("money_first_run") }
        step("money: bank account") { click("+ Bank account"); shot("money_account_sheet"); type("e.g. HDFC Savings", "HDFC Savings"); typeAt(2, "50000"); click("Save"); shot("money_overview") }
        step("money: expense") { click("Add money entry"); shot("money_txn_sheet"); typeAt(0, "450"); click("Save"); shot("money_after_expense") }
        step("money: goal") { click("Goals"); shot("money_goals"); click("+ Add goal"); type("e.g. ₹5 Cr by 50", "₹5 Cr"); typeAt(1, "50000000"); click("Save"); shot("money_goals_added") }
        listOf("Transactions", "Budgets", "Investments", "Loans", "Assets", "Friends & family", "Reports").forEach { s ->
            step("money: $s") { click(s); shot("money_" + s.lowercase().replace(' ', '_').replace("&", "and")) }
        }
        step("money: import sheet") { click("Overview"); click("Import"); shot("money_import"); back() }

        // ---------------- More
        step("more") { tab("More"); shot("more") }
        listOf("Review", "Habits", "Profile & features", "Data folder", "Insights", "Plan", "Settings").forEach { s ->
            step("more: $s") { click(s); settle(if (s in setOf("Insights", "Plan", "Settings")) 3000 else 800); shot("more_" + s.lowercase().replace(' ', '_').replace("&", "and")); back() }
        }
    }

    /** Real phones often run dark mode and bigger text: the screens must still fit. */
    @Test fun t2_darkModeAndLargeText() {
        shell("cmd uimode night yes"); shell("settings put system font_scale 1.3")
        rule.activityRule.scenario.recreate(); settle(1500)
        listOf("Today", "Workout", "Journal", "Calendar", "Money", "More").forEach { t ->
            step("dark+large: $t") { tab(t); shot("dark_large_" + t.lowercase()) }
        }
        step("dark+large: setup-like sheet") { tab("Money"); click("Add money entry"); shot("dark_large_money_sheet"); back() }
        shell("cmd uimode night no"); shell("settings put system font_scale 1.0")
    }

    @Test fun t3_report() {
        File(dir, "results.txt").writeText(log.toString())
        assertTrue("Tour steps failed — see results.txt:\n$log", failures == 0)
    }
}
