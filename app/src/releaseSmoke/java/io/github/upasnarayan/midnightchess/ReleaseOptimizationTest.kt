package io.github.upasnarayan.midnightchess

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class ReleaseOptimizationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun optimizedAppPlaysWithStockfishAndRestoresItsSavedGame() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertFalse(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val preferences = context.getSharedPreferences("midnight-chess", 0)
        check(preferences.edit().clear().commit())
        val intent = Intent(Intent.ACTION_MAIN).setClassName(
            context.packageName, "${context.packageName}.MainActivity")
        fun launch() = ActivityScenario.launch<Activity>(intent)
        fun savedMoves(): List<String> = preferences.getString("state", null)?.let { state ->
            val moves = JSONObject(state).getJSONArray("moves")
            List(moves.length()) { moves.getString(it) }
        }.orEmpty()

        var scenario = launch()
        try {
            compose.waitUntil(15000) {
                compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("e2, White pawn").performClick()
            compose.onNodeWithContentDescription("e4, empty, legal destination").performClick()
            compose.waitUntil(20000) { savedMoves().size == 2 }
            val moves = savedMoves()
            assertEquals("e2e4", moves.first())
            compose.onNodeWithContentDescription("e4, White pawn", substring = true).assertExists()

            scenario.close()
            scenario = launch()
            compose.waitUntil(15000) {
                compose.onAllNodesWithContentDescription("e4, White pawn", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(moves, savedMoves())
            compose.onAllNodesWithContentDescription(
                "Black's last move ${moves.last().take(2)} to ${moves.last().substring(2, 4)}",
                substring = true
            ).assertCountEquals(2)
        } finally {
            scenario.close()
        }
    }
}
