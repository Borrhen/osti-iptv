package com.borealis.tv.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.borealis.tv.ui.shell.Section
import com.borealis.tv.ui.shell.Shell
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.Themes
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ShellNavTest {
    @get:Rule val rule = createComposeRule()

    private fun show() = rule.setContent {
        CompositionLocalProvider(LocalTheme provides Themes.byId("aurore")) {
            var s by remember { mutableStateOf(Section.LIVE) }
            Shell(s, { s = it }) { BasicText("section:${s.name}") }
        }
    }

    @Test fun bannerHasExactlyTheFourSectionsInOrder() {
        show()
        listOf("TV en direct", "Films", "Séries", "Réglages").forEach { rule.onAllNodesWithText(it).assertCountEquals(1) }
        rule.onNodeWithText("section:LIVE").assertExists()
    }

    @Test fun downDownEnterSelectsSeries() {
        show()
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionDown); pressKey(Key.Enter) }
        rule.waitForIdle()
        rule.onNodeWithText("section:SERIES").assertExists()
    }

    @Test fun focusPassingOverTheBannerDoesNotSwitchSection() {
        show()
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithText("section:LIVE").assertExists()
    }

    private fun showWithButton(ready: () -> Boolean = { true }) = rule.setContent {
        CompositionLocalProvider(LocalTheme provides Themes.byId("aurore")) {
            var s by remember { mutableStateOf(Section.LIVE) }
            Shell(s, { s = it }) { if (ready()) BasicText("action:${s.name}", Modifier.testTag("action").clickable { }) }
        }
    }

    private fun bannerIs(state: String) = rule.onNodeWithTag("banner").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state))

    @Test fun openAtStartThenSmallAfterChoosingASectionAndFocusGoesToContent() {
        showWithButton()
        rule.waitForIdle(); bannerIs("ouvert")
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.Enter) }
        rule.waitUntil(3_000) { rule.onAllNodes(hasTestTag("action") and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        bannerIs("mini")
    }

    @Test fun leftArrowReachingTheBannerOpensIt() {
        showWithButton()
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.Enter) }
        rule.waitUntil(3_000) { rule.onAllNodes(hasTestTag("action") and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        rule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        rule.waitForIdle(); bannerIs("ouvert")
    }

    @Test fun contentThatArrivesLateStillGetsTheFocusAndTheBannerStaysSmall() {
        val ready = mutableStateOf(false)
        showWithButton { ready.value }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle(); bannerIs("mini")
        rule.runOnIdle { ready.value = true }
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("action") and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        bannerIs("mini")
    }

    @Test fun insideASectionOkOnItAgainReturnsToTheStartScreen() {
        var homes = 0
        rule.setContent {
            CompositionLocalProvider(LocalTheme provides Themes.byId("aurore")) {
                Shell(Section.LIVE, {}, onHome = { homes++ }) { BasicText("action", Modifier.testTag("action").clickable { }) }
            }
        }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        org.junit.Assert.assertEquals(1, homes)
        bannerIs("ouvert")
    }
}
