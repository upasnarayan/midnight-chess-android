package io.github.upasnarayan.midnightchess

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Square
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class UITourTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val chapter = checkNotNull(InstrumentationRegistry.getArguments().getString("tourChapter"))
    private val planned = mapOf(
        "01-play" to listOf("startup-loading", "new-local", "legal-move-undo", "castling", "en-passant",
            "promote-queen", "promote-rook", "promote-bishop", "promote-knight", "computer-reply"),
        "02-menus-settings" to listOf("expanded-menu", "flip-history-share", "difficulty-and-validation",
            "difficulty-save", "theme-rgb", "privacy-and-licenses", "restore-save"),
        "03-training-endings" to listOf("suggestion-settings", "suggest", "training-controls",
            "reset-cancel-confirm", "win-result", "local-result", "loss-result", "maximum-captures-draw")
    )
    private val events = JSONArray(checkNotNull(planned[chapter]).map {
        JSONObject().put("id", it).put("description", "Not reached").put("status", "not-run")
    })
    private val started = InstrumentationRegistry.getArguments().getString("tourStartMs")?.toLong()
        ?: SystemClock.elapsedRealtime()
    private var seedId = 0
    private var activeEvent: JSONObject? = null
    private lateinit var vm: ChessViewModel
    private val output by lazy {
        File(checkNotNull(instrumentation.targetContext.getExternalFilesDir(null)), "visual-review")
            .apply { check(isDirectory || mkdirs()) }
    }

    private fun seed(moves: List<String> = emptyList(), computer: Boolean = false, white: Boolean = true,
        engineTime: Int = 100) {
        if (::vm.isInitialized) compose.runOnIdle { vm.cancel() }
        val saved = SavedState(computer = computer, humanWhite = white, moves = moves,
            engine = EngineSettings(20, false, 1320, engineTime), hints = HintSettings(100, 4))
        compose.activityRule.scenario.onActivity { activity ->
            vm = ChessViewModel(activity.application) { saved }
            val id = ++seedId
            activity.setContent { key(id) { MidnightApp(vm) } }
        }
        compose.waitUntil(20000) { vm.loaded }
        compose.onNodeWithTag("chessboard").assertIsDisplayed()
        assertNull(vm.error)
        hold()
        assertStatusReadable()
        assertControlsAndCapturesVisible()
    }

    private fun hold(frames: Int = 45) {
        repeat(frames) {
            SystemClock.sleep(16)
            compose.mainClock.advanceTimeByFrame()
        }
        instrumentation.waitForIdleSync()
    }

    private fun assertStatusReadable() {
        val config = compose.activity.resources.configuration
        if (config.screenWidthDp <= config.screenHeightDp) return
        val node = compose.onNodeWithTag("game-status")
        val full = node.getUnclippedBoundsInRoot()
        val density = compose.activity.resources.displayMetrics.density
        assertEquals("Turn/result text must be fully visible",
            (full.bottom - full.top).value * density, node.fetchSemanticsNode().boundsInRoot.height, density)
    }

    private fun assertControlsAndCapturesVisible() {
        val condensed = compose.onAllNodes(hasText("Flip") and !hasAnyAncestor(isPopup())).fetchSemanticsNodes().isEmpty()
        for (label in listOf("Undo", "Suggest", "New") +
            if (condensed) emptyList() else listOf("Flip", "History", "Training")) {
            compose.onNodeWithText(label).assertIsDisplayed()
        }
        val config = compose.activity.resources.configuration
        if (config.screenWidthDp < config.screenHeightDp) {
            for (color in listOf("white", "black")) {
                if (compose.onAllNodesWithTag("captured-$color").fetchSemanticsNodes().isNotEmpty()) {
                    val node = compose.onNodeWithTag("captured-$color")
                    val full = node.getUnclippedBoundsInRoot()
                    val density = compose.activity.resources.displayMetrics.density
                    assertEquals("Capture icons must be fully visible",
                        (full.bottom - full.top).value * density, node.fetchSemanticsNode().boundsInRoot.height, density)
                }
            }
        }
    }

    private fun checkpoint(id: String, description: String) {
        hold(20)
        val event = checkNotNull(activeEvent)
        val filename = "$chapter-${event.getString("id")}-$id.png"
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(output, filename).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        val checkpoints = event.optJSONArray("checkpoints") ?: JSONArray().also { event.put("checkpoints", it) }
        checkpoints.put(JSONObject().put("id", id).put("description", description).put("still", filename)
            .put("timeMs", SystemClock.elapsedRealtime() - started))
    }

    private fun stage(id: String, description: String, action: () -> Unit) {
        val event = (0 until events.length()).map { events.getJSONObject(it) }.single { it.getString("id") == id }
        event.put("description", description)
            .put("startMs", SystemClock.elapsedRealtime() - started).put("status", "failed")
        activeEvent = event
        try {
            action()
            hold()
            assertStatusReadable()
            assertControlsAndCapturesVisible()
            assertNull(vm.error)
            val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
            val filename = "$chapter-$id.png"
            File(output, filename).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
            event.put("status", "passed").put("still", filename)
        } finally {
            activeEvent = null
            event.put("endMs", SystemClock.elapsedRealtime() - started)
            val config = compose.activity.resources.configuration
            File(output, "$chapter.json").writeText(JSONObject()
                .put("chapter", chapter).put("events", events).put("api", android.os.Build.VERSION.SDK_INT)
                .put("widthDp", config.screenWidthDp).put("heightDp", config.screenHeightDp)
                .put("fontScale", config.fontScale).put("densityDpi", config.densityDpi).toString(2))
        }
    }

    private fun dialog(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(isDialog()))
    private fun field(label: String) = compose.onNode(hasText(label) and hasSetTextAction())
    private fun action(label: String) {
        val short = when (label) {
            "New game" -> "New"
            "Suggest move" -> "Suggest"
            "Undo move" -> "Undo"
            "Flip board" -> "Flip"
            else -> label
        }
        for (text in listOf(short, label).distinct()) {
            val matcher = hasText(text) and !hasAnyAncestor(isDialog()) and !hasAnyAncestor(isPopup())
            if (compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()) {
                compose.onNode(matcher).performClick()
                return
            }
        }
        openMenu()
        if (compose.onAllNodes(isPopup()).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNode(hasText(short) and hasAnyAncestor(isPopup())).performScrollTo().performClick()
        } else dialog(label).performScrollTo().performClick()
    }

    private fun openMenu() {
        if (compose.onAllNodesWithContentDescription("More options").fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithContentDescription("More options").performClick()
        else compose.onNodeWithText("Options").performClick()
        hold()
    }

    private fun close(title: String) {
        compose.onNodeWithContentDescription("Close $title").performClick()
        hold()
    }

    private fun tap(square: String) = compose.onNodeWithTag("square-$square").performClick()
    private fun move(from: String, to: String) { tap(from); tap(to); hold() }

    @Test fun recordedTour() {
        if (InstrumentationRegistry.getArguments().getString("tourOrientation") == "landscape") {
            compose.activityRule.scenario.onActivity {
                it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            compose.waitUntil(10000) {
                compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            }
        }
        runBlocking { Stockfish(instrumentation.targetContext).prepare() }
        when (chapter) {
            "01-play" -> play()
            "02-menus-settings" -> menus()
            "03-training-endings" -> training()
            else -> error("Unknown tour chapter: $chapter")
        }
    }

    private fun play() {
        stage("startup-loading", "Real loading screen, reduced-motion loading and restored board") {
            val gate = CompletableDeferred<SavedState>()
            val originalScale = Settings.Global.getString(instrumentation.targetContext.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE)
            instrumentation.uiAutomation.adoptShellPermissionIdentity("android.permission.WRITE_SECURE_SETTINGS")
            try {
                compose.activityRule.scenario.onActivity { activity ->
                    vm = ChessViewModel(activity.application) { gate.await() }
                    val id = ++seedId
                    activity.setContent { key(id) { MidnightApp(vm) } }
                }
                compose.onNodeWithText("Loading game").assertIsDisplayed()
                compose.onNodeWithTag("loading-spinner", useUnmergedTree = true).assertExists()
                checkpoint("loading", "Real startup while background saved-game restoration is held by the test")
                assertTrue(Settings.Global.putFloat(instrumentation.targetContext.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE, 0f))
                compose.waitUntil(10000) {
                    compose.onAllNodesWithTag("loading-spinner", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
                }
                compose.onNodeWithText("Restoring saved game").assertIsDisplayed()
                checkpoint("loading-reduced-motion", "Loading with system animations disabled: text instead of a frozen spinner")
                assertTrue(Settings.Global.putString(instrumentation.targetContext.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE, originalScale))
                gate.complete(SavedState(computer = false, moves = listOf("e2e4")))
                compose.waitUntil(20000) { vm.loaded }
                checkpoint("restored-board", "Restored game after startup completes")
            } finally {
                gate.complete(SavedState(computer = false))
                assertTrue(Settings.Global.putString(instrumentation.targetContext.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE, originalScale))
                instrumentation.uiAutomation.dropShellPermissionIdentity()
            }
        }
        seed()
        stage("new-local", "Start a local game through New") {
            checkpoint("main-controls", "All six actions where space permits; compact primary bar only when constrained")
            action("New game")
            dialog("Local").performScrollTo().performClick()
            checkpoint("new-local-dialog", "Local-game setup before starting")
            dialog("Start game").performScrollTo().performClick()
            assertTrue(vm.state.moves.isEmpty())
            assertFalse(vm.state.computer)
        }
        stage("legal-move-undo", "Select e2, show legal destinations, play e4, then Undo") {
            tap("e2")
            hold()
            compose.onNodeWithContentDescription("e4, empty, legal destination").assertExists()
            checkpoint("legal-destinations", "Selected pawn and legal destinations before playing")
            tap("e4")
            hold()
            assertEquals(listOf("e2e4"), vm.state.moves)
            action("Undo move")
            compose.waitUntil(10000) { vm.state.moves.isEmpty() }
        }
        seed(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5"))
        stage("castling", "Castle through the board") {
            move("e1", "g1")
            assertEquals(Piece.WHITE_KING, vm.board.getPiece(Square.G1))
            assertEquals(Piece.WHITE_ROOK, vm.board.getPiece(Square.F1))
        }
        seed(listOf("e2e4", "a7a6", "e4e5", "d7d5"))
        stage("en-passant", "Capture en passant and show the capture strip") {
            move("e5", "d6")
            assertEquals(Piece.NONE, vm.board.getPiece(Square.D5))
            assertEquals(Piece.WHITE_PAWN, vm.board.getPiece(Square.D6))
        }
        val promotion = listOf("a2a4", "b7b5", "a4b5", "a7a6", "b5a6", "c8b7", "a6b7", "h7h6")
        for ((label, piece) in listOf("Queen" to Piece.WHITE_QUEEN, "Rook" to Piece.WHITE_ROOK,
            "Bishop" to Piece.WHITE_BISHOP, "Knight" to Piece.WHITE_KNIGHT)) {
            seed(promotion)
            stage("promote-${label.lowercase()}", "Promotion to $label, including cancellation") {
                move("b7", "a8")
                close("Promote pawn")
                assertEquals(promotion, vm.state.moves)
                move("b7", "a8")
                checkpoint("piece-picker", "Promotion icon buttons: Queen/Rook above Bishop/Knight")
                compose.onNode(hasContentDescription(label) and hasAnyAncestor(isDialog())).performScrollTo().performClick()
                assertEquals(piece, vm.board.getPiece(Square.A8))
            }
        }
        seed(listOf("e2e4", "e7e5", "d1h5", "b8c6"), computer = true)
        stage("computer-reply", "Real Stockfish forced king capture and two-ply Undo") {
            move("h5", "f7")
            compose.waitUntil(20000) { vm.state.moves.size == 6 && vm.busy == null }
            assertEquals("e8f7", vm.state.moves.last())
            hold()
            action("Undo move")
            compose.waitUntil(10000) { vm.state.moves.size == 4 }
        }
    }

    private fun menus() {
        val moves = listOf("e2e4", "d7d5", "e4d5", "d8d5")
        seed(moves)
        stage("expanded-menu", "Open overflow with only hidden actions; inspect History") {
            if (compose.onAllNodesWithContentDescription("More options").fetchSemanticsNodes().isNotEmpty()) {
                val secondaryVisible = compose.onAllNodesWithText("Flip").fetchSemanticsNodes().isNotEmpty()
                openMenu()
                hold()
                for (text in listOf("Undo", "Suggest", "New") +
                    if (secondaryVisible) listOf("Flip", "History", "Training") else emptyList())
                    compose.onAllNodes(hasText(text) and hasAnyAncestor(isPopup())).assertCountEquals(0)
                for (text in if (secondaryVisible) listOf("Theme", "About") else listOf("Flip", "History", "Training"))
                    compose.onNode(hasText(text) and hasAnyAncestor(isPopup())).performScrollTo().assertIsDisplayed()
                checkpoint("menu-open", "Overflow shows only actions not already visible")
                if (secondaryVisible) {
                    compose.onNode(hasText("Theme") and hasAnyAncestor(isPopup())).performScrollTo().performClick()
                    close("Color theme")
                    action("History")
                } else compose.onNode(hasText("History") and hasAnyAncestor(isPopup())).performScrollTo().performClick()
            } else {
                checkpoint("all-actions", "All six actions visible directly without opening a menu")
                action("History")
            }
            compose.onNodeWithText("Move history").assertIsDisplayed()
            checkpoint("history-dialog", "Move history dialog")
            close("Move history")
        }
        stage("flip-history-share", "Flip twice; inspect History and intercept PGN sharing without sending") {
            val before = vm.state.flipped
            action("Flip board")
            hold()
            assertEquals(!before, vm.state.flipped)
            checkpoint("flipped", "Flipped board with player/capture strips")
            action("Flip board")
            assertEquals(before, vm.state.flipped)
            action("History")
            checkpoint("history", "Move history and PGN export action")
            val monitor = instrumentation.addMonitor(IntentFilter(Intent.ACTION_CHOOSER),
                Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
            try {
                dialog("Share PGN").performScrollTo().performClick()
                compose.waitUntil(10000) { monitor.hits > 0 }
                assertEquals(moves, vm.state.moves)
            } finally { instrumentation.removeMonitor(monitor) }
            close("Move history")
        }
        stage("difficulty-and-validation", "Choose skill, Advanced Elo, Black, and reject invalid time") {
            action("New game")
            dialog("Computer").performScrollTo().performClick()
            dialog("Black").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Computer skill level").performScrollTo()
                .performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
            checkpoint("skill-controls", "Computer setup with skill slider and human playing Black")
            dialog("Advanced").performScrollTo().performClick()
            checkpoint("advanced-controls", "Advanced computer settings before editing")
            compose.onNodeWithContentDescription("Use Elo instead of skill level").performScrollTo().performClick()
            field("UCI_Elo (1320 to 3190)").performScrollTo().performTextReplacement("1600")
            field("Search time (100 to 5000 ms)").performScrollTo().performTextReplacement("99")
            dialog("Start game").performScrollTo().performClick()
            compose.onNodeWithText("Use whole numbers within the stated ranges.").performScrollTo().assertIsDisplayed()
            checkpoint("invalid-time", "Advanced Elo options showing the invalid search-time error")
            close("Start a new game")
            assertEquals(moves, vm.state.moves)
        }
        stage("difficulty-save", "Save native skill 7, then Advanced Elo 1600 without changing training strength") {
            action("New game")
            dialog("Computer").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Computer skill level").performScrollTo()
                .performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
            dialog("Start game").performScrollTo().performClick()
            assertEquals(7, vm.state.engine.skill)
            assertFalse(vm.state.engine.limitStrength)
            action("New game")
            dialog("Black").performScrollTo().performClick()
            dialog("Advanced").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Use Elo instead of skill level").performScrollTo().performClick()
            field("UCI_Elo (1320 to 3190)").performScrollTo().performTextReplacement("1600")
            field("Search time (100 to 5000 ms)").performScrollTo().performTextReplacement("100")
            dialog("Start game").performScrollTo().performClick()
            assertTrue(vm.state.engine.limitStrength)
            assertEquals(1600, vm.state.engine.elo)
            assertEquals(HintSettings(100, 4), vm.state.hints)
            assertFalse(vm.state.humanWhite)
            assertTrue(vm.state.flipped)
            compose.waitUntil(20000) { vm.state.moves.size == 1 }
            checkpoint("computer-black", "Saved Elo settings: human plays Black after a computer opening")
        }
        stage("theme-rgb", "Apply Blue and adjust Custom RGB") {
            action("Theme")
            for (preset in listOf("Green", "Purple", "Rose", "Amber", "Teal")) {
                dialog(preset).performScrollTo().performClick()
                hold()
                checkpoint("theme-${preset.lowercase()}", "$preset theme selected in the color picker")
            }
            dialog("Blue").performScrollTo().performClick()
            assertEquals("#a2c7eb", vm.state.theme)
            checkpoint("blue-preset", "Blue theme selected in the color picker")
            dialog("Custom RGB").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Red color").performScrollTo()
                .performSemanticsAction(SemanticsActions.SetProgress) { it(64f) }
            assertNotEquals("#a2c7eb", vm.state.theme)
            checkpoint("custom-rgb", "Custom RGB sliders after adjusting Red")
            close("Color theme")
        }
        stage("privacy-and-licenses", "Read the offline privacy policy and license notices") {
            action("About")
            checkpoint("about", "About dialog before opening privacy and licenses")
            dialog("Privacy policy").performScrollTo().performClick()
            compose.onNodeWithText("Public policy: https://", substring = true).performScrollTo().assertIsDisplayed()
            checkpoint("policy", "Offline privacy policy, public URL and contact")
            close("Privacy policy")
            dialog("Read licenses").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Close Licenses").assertIsDisplayed()
            compose.onNodeWithTag("dialog-body-Licenses").performTouchInput { swipeUp() }
            checkpoint("licenses", "Bundled corresponding-source and license notices")
            hold()
            close("Licenses")
            close("About Midnight Chess")
        }
        stage("restore-save", "Restore the actual saved game, theme, and board orientation") {
            action("New game")
            dialog("Local").performScrollTo().performClick()
            dialog("Start game").performScrollTo().performClick()
            move("e2", "e4")
            action("Flip board")
            hold()
            val expected = vm.state
            compose.waitUntil(10000) {
                val encoded = instrumentation.targetContext.getSharedPreferences("midnight-chess", 0)
                    .getString("state", null)
                encoded != null && Json.decodeFromString<SavedState>(encoded) == expected
            }
            compose.activityRule.scenario.onActivity { activity ->
                vm.cancel()
                vm = ChessViewModel(activity.application)
                val id = ++seedId
                activity.setContent { key(id) { MidnightApp(vm) } }
            }
            compose.waitUntil(20000) { vm.loaded }
            assertEquals(expected, vm.state)
        }
    }

    private fun training() {
        seed(listOf("e2e4", "e7e5", "d1h5", "b8c6", "h5f7"))
        stage("suggestion-settings", "Reject depth 65, then save time 100ms and depth 1") {
            action("Training")
            checkpoint("training-dialog", "Training tools and suggestion limits")
            dialog("Suggestion settings").performScrollTo().performClick()
            checkpoint("default-suggestion-settings", "Default suggestion settings")
            dialog("Advanced").performScrollTo().performClick()
            field("Depth limit (1 to 64 plies)").performScrollTo().performTextReplacement("65")
            dialog("Apply settings").performScrollTo().performClick()
            compose.onNodeWithText("Use whole numbers within the stated ranges.").performScrollTo().assertIsDisplayed()
            checkpoint("invalid-depth", "Suggestion settings reject depth 65")
            field("Depth limit (1 to 64 plies)").performScrollTo().performTextReplacement("1")
            field("Search time (100 to 5000 ms)").performScrollTo().performTextReplacement("100")
            dialog("Apply settings").performScrollTo().performClick()
            close("Training tools")
            assertEquals(HintSettings(100, 1), vm.state.hints)
        }
        stage("suggest", "Request a real forced-move suggestion without changing the game") {
            val before = vm.state.moves
            action("Suggest move")
            compose.waitUntil(20000) { vm.hint != null && vm.busy == null }
            assertEquals("e8f7", vm.hint)
            assertEquals(before, vm.state.moves)
        }
        stage("training-controls", "Open reset help and toggle legal-move hints") {
            action("Training")
            dialog("How reset works").performScrollTo().performClick()
            compose.onNodeWithText("Checks your moves from latest", substring = true).performScrollTo().assertIsDisplayed()
            checkpoint("reset-help", "Training explanation of mistake rewinds")
            compose.onNode(isToggleable() and hasAnyAncestor(isDialog())).performScrollTo().performClick()
            assertFalse(vm.state.legalHints)
            close("Training tools")
            tap("e8")
            hold()
            checkpoint("legal-hints-off", "Selected king with legal-move hints disabled")
            action("Training")
            compose.onNode(isToggleable() and hasAnyAncestor(isDialog())).performScrollTo().performClick()
            assertTrue(vm.state.legalHints)
            close("Training tools")
            tap("e8")
            tap("e8")
            hold()
            checkpoint("legal-hints-on", "Selected king with legal-move hints enabled")
        }
        val mate = listOf("f2f3", "e7e5", "g2g4", "d8h4")
        seed(mate)
        stage("reset-cancel-confirm", "Find the latest losing move, cancel once, then confirm the rewind") {
            action("Training")
            dialog("Reset to last good move").performScrollTo().performClick()
            compose.waitUntil(30000) { vm.busy == null && (vm.mistake != null || vm.resetOutcome != null) }
            assertNotNull("Expected the decisive g4 mistake", vm.mistake)
            assertEquals(2, vm.mistake!!.index)
            checkpoint("confirm-reset", "Reset confirmation before cancelling")
            close("Reset to last good move?")
            assertEquals(mate, vm.state.moves)
            action("Training")
            dialog("Reset to last good move").performScrollTo().performClick()
            compose.waitUntil(30000) { vm.busy == null && vm.mistake != null }
            dialog("Reset position").performScrollTo().performClick()
            assertEquals(listOf("f2f3", "e7e5"), vm.state.moves)
            checkpoint("rewound-board", "Board after confirming the mistake rewind")
        }
        seed(listOf("e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6"), computer = true)
        stage("win-result", "Play checkmate and show the win result treatment") {
            move("h5", "f7")
            assertTrue(vm.board.isMated)
            compose.onNodeWithText("You won · Checkmate").assertIsDisplayed()
            checkpoint("winning-board", "Final board and human-win result")
            action("New game")
            checkpoint("new-after-win", "New-game dialog over the finished winning board")
            close("Start a new game")
        }
        seed(mate.dropLast(1))
        stage("local-result", "Play Black's checkmate in a local game") {
            move("d8", "h4")
            assertTrue(vm.board.isMated)
            compose.onNodeWithText("Black wins · Checkmate").assertIsDisplayed()
        }
        seed(mate.take(2), computer = true, engineTime = 1000)
        stage("loss-result", "Computer delivers checkmate and animates the human-loss result") {
            move("g2", "g4")
            compose.waitUntil(20000) { vm.state.moves.size == 4 && vm.busy == null }
            assertTrue("Real Stockfish should find the mate in one", vm.board.isMated)
            compose.onNodeWithText("You lost · Checkmate").assertIsDisplayed()
        }
        val maximum = instrumentation.context.assets.open("max-captures.txt").bufferedReader()
            .use { it.readText().trim().split(Regex("\\s+")) }
        seed(maximum.dropLast(1))
        stage("maximum-captures-draw", "Finish a legal game with 15 captured pieces per side and a draw") {
            checkpoint("before-final-capture", "Board immediately before the final capture and draw")
            val before = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
            move("f5", "g5")
            assertTrue(vm.board.hasInsufficientMaterial)
            assertEquals(15, vm.board.capturedBy(com.github.bhlangonijr.chesslib.Side.WHITE).size)
            assertEquals(15, vm.board.capturedBy(com.github.bhlangonijr.chesslib.Side.BLACK).size)
            compose.onNodeWithText("Draw by insufficient material").assertExists()
            for (color in listOf("white", "black")) {
                val last = compose.onNodeWithTag("captured-$color-14", useUnmergedTree = true)
                val config = compose.activity.resources.configuration
                if (config.screenWidthDp < config.screenHeightDp) last.performScrollTo()
                last.assertIsDisplayed()
            }
            val after = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
            assertEquals(before.right - before.left, after.right - after.left)
        }
    }
}
