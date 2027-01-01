package io.github.upasnarayan.midnightchess

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.github.bhlangonijr.chesslib.Square
import java.io.File

@RunWith(AndroidJUnit4::class)
class OfflineAppTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun mainNode(label: String): SemanticsNodeInteraction {
        val short = when (label) {
            "New game" -> "New"
            "Flip board" -> "Flip"
            "Undo move" -> "Undo"
            "Suggest move" -> "Suggest"
            else -> label
        }
        if (compose.onAllNodesWithText(short).fetchSemanticsNodes().isNotEmpty())
            return compose.onNodeWithText(short)
        if (compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty())
            return compose.onNodeWithText(label)
        compose.onNodeWithContentDescription("More options").performClick()
        return compose.onNode(hasText(short) and hasAnyAncestor(isPopup())).performScrollTo()
    }

    @Test fun nativeStockfishWorksWithBundledAssets() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = Stockfish(context)
        val result = engine.search(emptyList(), EngineSettings(20, false, 1320, 150), 4)
        assertTrue(replay(emptyList()).legalMoves().any { it.uci() == result.move })
        assertTrue(result.depth in 1..4)
        val mateMoves = listOf("f2f3", "e7e5", "g2g4")
        val mate = engine.search(mateMoves, EngineSettings(20, false, 1320, 600), 12)
        assertEquals("d8h4", mate.move)
        assertTrue(replay(mateMoves + mate.move).isMated)
        val limited = engine.search(emptyList(), EngineSettings(limitStrength = true), 0)
        assertTrue(replay(emptyList()).legalMoves().any { it.uci() == limited.move })
    }

    @Test fun replayedBoardIsReusedUntilTheMoveHistoryChanges() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        compose.waitUntil(10000) { vm.loaded }
        compose.runOnIdle {
            vm.newGame(false, true, EngineSettings())
            val start = vm.board
            assertSame(start, vm.board)
            vm.flip()
            assertSame("Display settings must not replay the game", start, vm.board)
            for (square in listOf(Square.F2, Square.F3, Square.E7, Square.E5, Square.G2, Square.G4)) vm.tap(square)
            assertNotSame(start, vm.board)
            assertFalse(vm.finished)
            vm.tap(Square.D8)
            vm.tap(Square.H4)
            assertTrue(vm.finished)
            assertTrue(vm.board.isMated)
            vm.undo()
            assertFalse(vm.finished)
            assertEquals(replay(vm.state.moves).fen, vm.board.fen)
            vm.newGame(false, true, EngineSettings())
            assertEquals("A new game must not reuse the old replay", start.fen, vm.board.fen)
        }
    }

    @Test fun promotionIconGridOffersAllFourPiecesForBothColors() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        compose.waitUntil(10000) { vm.loaded }
        val opening = listOf("a2a4", "h7h5", "a4a5", "h5h4", "a5a6", "h4h3", "a6b7", "h3g2")
        for (black in listOf(false, true)) for (choice in listOf("Queen", "Rook", "Bishop", "Knight")) {
            val moves = opening + if (black) listOf("b7a8q") else emptyList()
            compose.runOnIdle {
                vm.newGame(false, true, EngineSettings())
                for (move in moves) {
                    vm.tap(Square.valueOf(move.take(2).uppercase()))
                    vm.tap(Square.valueOf(move.substring(2, 4).uppercase()))
                    if (move.length == 5) vm.promote(vm.promotion.single {
                        it.promotion.pieceType == com.github.bhlangonijr.chesslib.PieceType.QUEEN
                    })
                }
                vm.tap(if (black) Square.G2 else Square.B7)
                vm.tap(if (black) Square.H1 else Square.A8)
            }
            val bounds = listOf("Queen", "Rook", "Bishop", "Knight").map {
                compose.onNodeWithContentDescription(it).assertIsDisplayed().getUnclippedBoundsInRoot()
            }
            for (button in bounds) {
                assertTrue(button.right - button.left >= 48.dp && button.bottom - button.top >= 48.dp)
            }
            assertEquals(bounds[0].top.value, bounds[1].top.value, 1f)
            assertEquals(bounds[2].top.value, bounds[3].top.value, 1f)
            assertTrue(bounds[0].right < bounds[1].left && bounds[2].right < bounds[3].left)
            assertTrue(bounds[0].bottom <= bounds[2].top && bounds[1].bottom <= bounds[3].top)
            compose.onNodeWithContentDescription("Close Promote pawn").performClick()
            assertEquals(moves, vm.state.moves)
            compose.runOnIdle {
                vm.tap(if (black) Square.G2 else Square.B7)
                vm.tap(if (black) Square.H1 else Square.A8)
            }
            compose.onNodeWithContentDescription(choice).performClick()
            val promoted = vm.board.getPiece(if (black) Square.H1 else Square.A8)
            assertEquals(choice.uppercase(), promoted.pieceType.name)
            assertEquals(black, promoted.pieceSide == com.github.bhlangonijr.chesslib.Side.BLACK)
        }
    }

    @Test fun localGameAndDialogCloseAreNativeAndPlayable() {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
        mainNode("New game").assertIsDisplayed().performClick()
        compose.onNodeWithText("Local", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Start game").performScrollTo().performClick()
        compose.onNodeWithContentDescription("e2, White pawn").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("e4, empty, legal destination").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("e4, White pawn", substring = true).assertExists()
        mainNode("New game").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Close Start a new game").performClick()
        compose.onNodeWithContentDescription("e4, White pawn", substring = true).assertExists()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10000) {
            compose.onAllNodesWithContentDescription("e4, White pawn", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun computerRepliesAndTrainingRemainIndependentOfOpponentSettings() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle {
            vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java]
        }
        compose.waitUntil(10000) { vm.loaded }
        compose.runOnIdle {
            vm.newGame(true, true, EngineSettings(time = 100))
            vm.tap(Square.E2)
            vm.tap(Square.E4)
        }
        compose.waitUntil(15000) { vm.state.moves.size == 2 && vm.busy == null }
        compose.runOnIdle {
            assertFalse(vm.computerTurn)
            vm.setHints(HintSettings(150, 4))
            vm.suggest()
        }
        compose.waitUntil(15000) { vm.hint != null && vm.busy == null }
        compose.runOnIdle {
            assertEquals(2, vm.state.moves.size)
            assertEquals(100, vm.state.engine.time)
            assertEquals(150, vm.state.hints.time)
            assertTrue(vm.board.legalMoves().any { it.uci() == vm.hint })
            vm.undo()
            assertTrue(vm.state.moves.isEmpty())
            vm.newGame(false, true, EngineSettings())
        }
    }

    @Test fun noInternetPermissionAndReadableCustomColors() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        @Suppress("DEPRECATION")
        val permissions = context.packageManager.getPackageInfo(context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse(permissions.contains("android.permission.INTERNET"))
        for (hex in listOf("#000000", "#ffffff", "#0000ff", "#ff0000", "#00ff00", "#123456", "#808080")) {
            val palette = boardPalette(hex)
            assertTrue(ColorUtils.calculateContrast(palette.accent.toArgb(), palette.panel.toArgb()) >= 4.5)
            for (square in listOf(palette.light, palette.dark, palette.whiteTrail, palette.blackTrail)) {
                assertTrue(ColorUtils.calculateContrast(0xff141817.toInt(), square.toArgb()) >= 4.5)
            }
        }
    }

    @Test fun headerBrandUsesTheSelectedAccentForItsBadgeAndDot() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        compose.waitUntil(10000) { vm.loaded }
        val originalTheme = vm.state.theme
        try {
            for (hex in listOf("#c5e99a", "#a2c7eb", "#c7a2eb", "#eba2bb", "#ebcda2", "#a2ebeb",
                "#123456", "#000000", "#ffffff")) {
                compose.runOnIdle { vm.setTheme(hex) }
                compose.waitForIdle()
                val accent = boardPalette(hex).accent
                val badge = compose.onNodeWithTag("brand-badge").assertIsDisplayed().captureToImage().toPixelMap()
                assertEquals("Badge must follow $hex", accent.toArgb(), badge[badge.width / 2, 2].toArgb())
                assertTrue("The knight must be visible", (0 until badge.height).any { y ->
                    (0 until badge.width).any { x -> badge[x, y].toArgb() == 0xff26312d.toInt() }
                })
                val wordmark = compose.onNodeWithTag("brand-wordmark").assertIsDisplayed()
                val layouts = mutableListOf<TextLayoutResult>()
                wordmark.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                val dot = layout.getBoundingBox(layout.layoutInput.text.lastIndex)
                val pixels = wordmark.captureToImage().toPixelMap()
                assertTrue("Wordmark dot must follow $hex", (dot.top.toInt().coerceAtLeast(0) until
                    kotlin.math.ceil(dot.bottom).toInt().coerceAtMost(pixels.height)).any { y ->
                    (dot.left.toInt().coerceAtLeast(0) until
                        kotlin.math.ceil(dot.right).toInt().coerceAtMost(pixels.width)).any { x ->
                        pixels[x, y].toArgb() == accent.toArgb()
                    }
                })
            }
        } finally { compose.runOnIdle { vm.setTheme(originalTheme) } }
    }

    @Test fun liteModelIsEmbeddedWithoutCreatingASecondDataCopy() {
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val file = File(context.filesDir, "stockfish/nn-1a298aa575a0.nnue")
            check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
            file.writeText("Obsolete cache from the full-model alpha")
            val start = android.os.SystemClock.elapsedRealtime()
            val engine = Stockfish(context)
            engine.prepare()
            val loadMs = android.os.SystemClock.elapsedRealtime() - start
            assertFalse("The obsolete large model must be removed", file.exists())
            assertTrue(context.assets.list("").orEmpty().none { it.endsWith(".nnue") })
            val move = engine.search(emptyList(), EngineSettings(20, false, 1320, 150), 4).move
            assertTrue(replay(emptyList()).legalMoves().any { it.uci() == move })
            assertTrue("No engine data file should be extracted",
                context.filesDir.walkTopDown().none { it.isFile && it.name.endsWith(".nnue") })
            android.util.Log.i("MidnightChessTest", "Embedded Lite library loaded in ${loadMs}ms; extracted model copies: 0")
        }
    }

    private fun assertMainControlsFit() {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
        val screen = compose.onNodeWithTag("game-screen").getUnclippedBoundsInRoot()
        val full = compose.onAllNodesWithTag("board-legend").fetchSemanticsNodes().isNotEmpty()
        val condensed = compose.onAllNodes(hasText("Flip") and !hasAnyAncestor(isPopup())).fetchSemanticsNodes().isEmpty()
        val labels = listOf("Undo", "Suggest", "New") + (if (condensed) emptyList() else listOf("Flip", "History", "Training")) +
            if (compose.onAllNodesWithText("midnightchess.").fetchSemanticsNodes().isNotEmpty())
                listOf("midnightchess.") else emptyList()
        for (label in labels) {
            val node = compose.onNodeWithText(label).assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue("Control exceeds screen: $bounds", bounds.left >= screen.left - 1.dp &&
                bounds.top >= screen.top - 1.dp && bounds.right <= screen.right + 1.dp && bounds.bottom <= screen.bottom + 1.dp)
            val layouts = mutableListOf<TextLayoutResult>()
            val text = compose.onNodeWithText(label, useUnmergedTree = true)
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val textBounds = text.getUnclippedBoundsInRoot()
            val density = compose.activity.resources.displayMetrics.density
            val widthPx = (textBounds.right - textBounds.left).value * density
            val heightPx = (textBounds.bottom - textBounds.top).value * density
            // Compose's fast text path can round fractional line widths down by one pixel.
            val complete = layouts.isNotEmpty() && layouts.all { layout ->
                !layout.multiParagraph.didExceedMaxLines && layout.lineCount > 0 &&
                    layout.getLineBottom(layout.lineCount - 1) <= heightPx + 1 &&
                    (0 until layout.lineCount).all { line ->
                        layout.getLineLeft(line) >= -1 && layout.getLineRight(line) <= widthPx + 1
                    }
            }
            assertTrue("Control '$label' text is clipped: ${layouts.map {
                "size=${it.size}, paragraph=${it.multiParagraph.width}x${it.multiParagraph.height}, lines=${it.lineCount}"
            }}, visible=${widthPx}x$heightPx", complete)
            if (label in listOf("Undo", "Suggest", "New")) {
                assertTrue("Short action '$label' must not split across lines: ${layouts.map { it.size to it.layoutInput.style.fontSize }}",
                    layouts.all { it.lineCount == 1 })
            }
        }
        val board = compose.onNodeWithTag("chessboard").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Board exceeds horizontal screen bounds", board.left >= screen.left - 1.dp &&
            board.right <= screen.right + 1.dp)
        val width = board.right - board.left
        val height = board.bottom - board.top
        assertTrue("Board must stay square", kotlin.math.abs(width.value - height.value) <= .75f)
        val config = compose.activity.resources.configuration
        val status = compose.onNodeWithTag("game-status")
        val fullStatus = status.getUnclippedBoundsInRoot()
        val density = compose.activity.resources.displayMetrics.density
        assertEquals("Status must be fully readable, not just a visible sliver",
            (fullStatus.bottom - fullStatus.top).value * density,
            status.fetchSemanticsNode().boundsInRoot.height, density)
        if (config.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT) {
            val opponent = compose.onNodeWithTag("opponent-label").getUnclippedBoundsInRoot()
            val player = compose.onNodeWithTag("player-label").getUnclippedBoundsInRoot()
            assertEquals("Portrait board must fill the available width",
                (screen.right - screen.left - 16.dp).value, width.value, 1f)
            for (strip in listOf(opponent, player)) {
                assertEquals(board.left.value, strip.left.value, 1f)
                assertEquals(board.right.value, strip.right.value, 1f)
            }
            assertTrue(opponent.bottom <= board.top && board.bottom <= player.top)
            if (config.screenWidthDp <= 330 && config.fontScale <= 1.31f) {
                for (color in listOf("white", "black")) {
                    if (compose.onAllNodesWithTag("captured-$color").fetchSemanticsNodes().isNotEmpty()) {
                        val captures = compose.onNodeWithTag("captured-$color")
                        val fullCaptures = captures.getUnclippedBoundsInRoot()
                        val density = compose.activity.resources.displayMetrics.density
                        assertEquals("Capture icons must be fully visible without scrolling",
                            (fullCaptures.bottom - fullCaptures.top).value * density,
                            captures.fetchSemanticsNode().boundsInRoot.height, density)
                    }
                }
            }
            val header = compose.onNodeWithTag("game-header").getUnclippedBoundsInRoot()
            val turn = compose.onNodeWithTag("game-status").getUnclippedBoundsInRoot()
            val actions = compose.onNodeWithTag("main-actions").getUnclippedBoundsInRoot()
            assertEquals("Turn status must sit midway between header and opponent",
                ((header.bottom + opponent.top) / 2).value, ((turn.top + turn.bottom) / 2).value, 1f)
            if (compose.onAllNodesWithText("White to move").fetchSemanticsNodes().isNotEmpty()) {
                assertEquals("Turn text must share the player label's left edge", opponent.left.value,
                    compose.onNodeWithText("White to move").getUnclippedBoundsInRoot().left.value, 1f)
            }
            if (full) {
                val legend = compose.onNodeWithTag("board-legend").getUnclippedBoundsInRoot()
                assertEquals("Legend must sit midway between player and buttons",
                    ((player.bottom + actions.top) / 2).value, ((legend.top + legend.bottom) / 2).value, 1f)
            }
            if (config.screenHeightDp >= 740) {
                val padding = ((screen.bottom - screen.top) * .03f).coerceIn(8.dp, 32.dp)
                val topPadding = header.top - screen.top
                val bottomPadding = screen.bottom - actions.bottom
                if (full)
                    assertEquals("Top and bottom padding must stay balanced", topPadding.value, bottomPadding.value, 1f)
                assertTrue("Padding must stay within the screen-relative limit",
                    topPadding >= 0.dp && topPadding <= padding + 1.dp)
                val legendHeight = if (full) {
                    val bounds = compose.onNodeWithTag("board-legend").getUnclippedBoundsInRoot()
                    bounds.bottom - bounds.top
                } else 0.dp
                val contentHeight = (header.bottom - header.top) + (turn.bottom - turn.top) +
                    (opponent.bottom - opponent.top) + width + (player.bottom - player.top) +
                    legendHeight + (actions.bottom - actions.top) + 24.dp
                if (full && screen.bottom - screen.top - contentHeight >= padding * 2)
                    assertEquals("Spare space must preserve 3% edge padding", padding.value, topPadding.value, 1f)
            }
        } else {
            val controls = compose.onNodeWithTag("left-controls").getUnclippedBoundsInRoot()
            assertTrue("Landscape controls must be left of the board", controls.right <= board.left)
            assertEquals("Landscape rail must not leave an unused outer gutter", (screen.left + 8.dp).value, controls.left.value, 1f)
            assertEquals("Board must use the right edge", (screen.right - 8.dp).value, board.right.value, 1f)
            val largestSide = minOf(screen.right - screen.left - 224.dp, screen.bottom - screen.top - 16.dp)
            assertEquals("Controls cannot reduce the maximum board", largestSide.value, width.value, 1f)
            val gap = 8.dp + minOf(16.dp, (screen.right - screen.left - width - 224.dp).coerceAtLeast(0.dp))
            assertEquals("Use spare width for a deliberate board gap", gap.value, (board.left - controls.right).value, 1f)
            val names = listOf("white", "black").map {
                compose.onNodeWithTag("player-name-$it").getUnclippedBoundsInRoot()
            }.sortedBy { it.top.value }
            assertEquals("Upper player name must align with the board top", board.top.value, names.first().top.value, 1f)
            assertEquals("Lower player name must align with the board bottom", board.bottom.value, names.last().bottom.value, 1f)
        }
        if (compose.onAllNodesWithContentDescription("More options").fetchSemanticsNodes().isNotEmpty()) {
            val more = compose.onNodeWithContentDescription("More options").assertIsDisplayed().getUnclippedBoundsInRoot()
            val new = compose.onNodeWithText("New").getUnclippedBoundsInRoot()
            assertTrue("More options follows New", more.left >= new.right - 1.dp)
            assertEquals("More options stays alongside New", ((more.top + more.bottom) / 2).value,
                ((new.top + new.bottom) / 2).value, 1f)
        }
        val portrait = config.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        val roomy = listOf(360 to 800, 411 to 845, 411 to 891, 600 to 960, 800 to 1280, 960 to 600, 1280 to 800)
            .any { (width, height) -> kotlin.math.abs(config.screenWidthDp - width) <= 2 &&
                kotlin.math.abs(config.screenHeightDp - height) <= 2 }
        if (config.fontScale <= 1.01f && roomy) {
            assertFalse("Roomy phones and tablets must show all six buttons directly", condensed)
        }
        // Rotation can move navigation to the right, leaving a narrower rail at the same logical size.
        val wideLandscapeRail = !portrait &&
            compose.onNodeWithTag("left-controls").getUnclippedBoundsInRoot().let { it.right - it.left >= 280.dp }
        if (portrait && config.screenWidthDp == 360 && config.screenHeightDp == 640 && config.fontScale <= 1.01f ||
            wideLandscapeRail && config.screenWidthDp == 568 && config.screenHeightDp == 320 && config.fontScale <= 1.31f) {
            assertFalse("Measured dense layouts must retain all six buttons", condensed)
        }
        android.util.Log.i("MidnightChessTest",
            "All main actions and board fully visible: ${config.screenWidthDp}x${config.screenHeightDp}dp, font scale ${config.fontScale}")
    }

    private fun shell(command: String) {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
    }

    private fun assertReachableAction(label: String) {
        val node = mainNode(label)
        if (!node.isDisplayed()) node.performScrollTo()
        node.assertIsDisplayed().assertHasClickAction()
        val bounds = node.getUnclippedBoundsInRoot()
        val visible = node.fetchSemanticsNode().boundsInRoot
        val density = compose.activity.resources.displayMetrics.density
        assertEquals("$label width must not be clipped", (bounds.right - bounds.left).value * density,
            visible.width, density)
        assertEquals("$label height must not be clipped", (bounds.bottom - bounds.top).value * density,
            visible.height, density)
        val layouts = mutableListOf<TextLayoutResult>()
        val text = compose.onNodeWithText(label, useUnmergedTree = true)
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val textBounds = text.getUnclippedBoundsInRoot()
        val widthPx = (textBounds.right - textBounds.left).value * density
        val heightPx = (textBounds.bottom - textBounds.top).value * density
        // Match the existing geometry checks' one-pixel tolerance for Compose's fast text path.
        assertTrue("$label text must fit without truncation: ${layouts.map {
            "size=${it.size}, paragraph=${it.multiParagraph.width}x${it.multiParagraph.height}, lines=${it.lineCount}"
        }}, visible=${widthPx}x$heightPx", layouts.isNotEmpty() && layouts.all {
            !it.multiParagraph.didExceedMaxLines && it.lineCount > 0 &&
                it.getLineBottom(it.lineCount - 1) <= heightPx + 1 &&
                (0 until it.lineCount).all { line ->
                    it.getLineLeft(line) >= -1 && it.getLineRight(line) <= widthPx + 1
                }
        })
    }

    @Test fun twoHundredPercentTextKeepsAllControlsReachableOn360x800() {
        val density = compose.activity.resources.displayMetrics.density
        val originalScale = compose.activity.resources.configuration.fontScale
        try {
            shell("wm size ${(360 * density).toInt()}x${(800 * density).toInt()}")
            shell("settings put system font_scale 2.0")
            compose.waitUntil(10000) {
                val config = compose.activity.resources.configuration
                kotlin.math.abs(config.screenWidthDp - 360) <= 2 &&
                    kotlin.math.abs(config.screenHeightDp - 800) <= 2 &&
                    kotlin.math.abs(config.fontScale - 2f) < .01f &&
                    compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty()
            }
            for (label in listOf("Undo", "Suggest", "New", "Flip", "History", "Training", "Theme", "About"))
                assertReachableAction(label)
            shell("input keyevent KEYCODE_BACK")
            compose.waitUntil(10000) { compose.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty() }
            for (label in listOf("Undo", "Suggest", "New", "Flip", "History", "Training"))
                compose.onNode(hasText(label) and !hasAnyAncestor(isPopup())).assertIsDisplayed()
            val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            saveValidationArtifact("accessibility-360x800-text-200-percent.png", "image/png") {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        } finally {
            shell("settings put system font_scale $originalScale")
            shell("wm size reset")
        }
    }

    @Test fun exceptionallyNarrowWindowShowsSixActionsWithoutOverflowDuplicates() {
        val density = compose.activity.resources.displayMetrics.density
        try {
            shell("wm size ${(196 * density).toInt()}x${(800 * density).toInt()}")
            compose.waitUntil(10000) {
                kotlin.math.abs(compose.activity.resources.configuration.screenWidthDp - 196) <= 2 &&
                    compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty()
            }
            val labels = listOf("Undo", "Suggest", "New", "Flip", "History", "Training")
            for (label in labels) assertReachableAction(label)
            val rows = labels.chunked(2).map { pair ->
                pair.map { compose.onNodeWithText(it).getUnclippedBoundsInRoot() }
            }
            for ((left, right) in rows) {
                assertEquals(left.top.value, right.top.value, 1f)
                assertTrue(left.right <= right.left)
            }
            assertTrue(rows.zipWithNext().all { (upper, lower) -> upper[0].bottom <= lower[0].top })
            val board = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
            val screen = compose.onNodeWithTag("game-screen").getUnclippedBoundsInRoot()
            assertEquals((screen.right - screen.left - 16.dp).value, (board.right - board.left).value, 1f)
            compose.onNodeWithContentDescription("More options").performClick()
            for (label in labels) compose.onAllNodes(hasText(label) and hasAnyAncestor(isPopup())).assertCountEquals(0)
            for (label in listOf("Theme", "About")) assertReachableAction(label)
        } finally { shell("wm size reset") }
    }

    @Test fun boardItselfIsCenteredWithControlsInMeasuredRegionsOnTallAndSmallPhones() {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
        val density = compose.activity.resources.displayMetrics.density
        val originalFontScale = compose.activity.resources.configuration.fontScale
        try {
            for ((width, height) in listOf(360 to 740, 411 to 845, 411 to 891, 360 to 800, 320 to 568)) {
                shell("wm size ${(width * density).toInt()}x${(height * density).toInt()}")
                compose.waitUntil(10000) {
                    val config = compose.activity.resources.configuration
                    kotlin.math.abs(config.screenWidthDp - width) <= 2 &&
                        kotlin.math.abs(config.screenHeightDp - height) <= 2
                }
                compose.waitForIdle()
                assertMainControlsFit()
                val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                saveValidationArtifact("board-first-${width}x$height.png", "image/png") {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        } finally {
            shell("settings put system font_scale $originalFontScale")
            shell("wm size reset")
        }
    }

    @Test fun compactBarKeepsTouchTargetsAndSecondaryActionsAccessible() {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
        val originalDensity = compose.activity.resources.displayMetrics.density
        try {
            shell("wm size ${(320 * originalDensity).toInt()}x${(568 * originalDensity).toInt()}")
            compose.waitUntil(10000) { compose.activity.resources.configuration.screenWidthDp <= 330 }
            for (label in listOf("Undo", "Suggest", "New")) {
                val bounds = compose.onNodeWithText(label).assertIsDisplayed().getUnclippedBoundsInRoot()
                assertTrue("$label needs a readable 36dp visual surface", bounds.bottom - bounds.top >= 36.dp)
            }
            val surfaces = listOf("Undo", "Suggest", "New").map {
                compose.onNodeWithTag("action-$it").getUnclippedBoundsInRoot()
            }
            for ((left, right) in surfaces.zipWithNext())
                assertTrue("Visible button surfaces need at least 8dp separation", right.left - left.right >= 7.dp)
            val group = compose.onNodeWithTag("main-actions").getUnclippedBoundsInRoot()
            assertTrue("The compact bar must retain 48dp touch regions", group.bottom - group.top >= 48.dp)
            val screen = compose.onNodeWithTag("game-screen").fetchSemanticsNode().boundsInRoot
            val options = compose.onNodeWithText("New").fetchSemanticsNode().boundsInRoot
            val density = compose.activity.resources.displayMetrics.density
            compose.onNodeWithTag("game-screen").performTouchInput {
                click(Offset(options.center.x - screen.left, options.top - screen.top - 2 * density))
            }
            compose.onNodeWithContentDescription("Close Start a new game").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("More options").performClick()
            for (label in listOf("Undo", "Suggest", "New"))
                compose.onAllNodes(hasText(label) and hasAnyAncestor(isPopup())).assertCountEquals(0)
            for (label in listOf("Flip", "History", "Training", "Theme", "About")) {
                compose.onNode(hasText(label) and hasAnyAncestor(isPopup())).performScrollTo().assertIsDisplayed()
            }
            compose.onNode(hasText("Theme") and hasAnyAncestor(isPopup())).performScrollTo().performClick()
            compose.onNodeWithContentDescription("Close Color theme").performClick()
        } finally { shell("wm size reset") }
    }

    @Test fun nearSquareWindowKeepsPrimaryActionsPinnedWhileTheBoardScrolls() {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
        val density = compose.activity.resources.displayMetrics.density
        try {
            shell("wm size ${(673 * density).toInt()}x${(841 * density).toInt()}")
            compose.waitUntil(10000) {
                val config = compose.activity.resources.configuration
                kotlin.math.abs(config.screenWidthDp - 673) <= 2 &&
                    kotlin.math.abs(config.screenHeightDp - 841) <= 2
            }
            assertMainControlsFit()
            val actions = compose.onNodeWithTag("main-actions").getUnclippedBoundsInRoot()
            compose.onNodeWithTag("player-label").performScrollTo().assertIsDisplayed()
            assertEquals("Primary actions stay pinned while scrolling the board content", actions,
                compose.onNodeWithTag("main-actions").getUnclippedBoundsInRoot())
            mainNode("New game").performClick()
            compose.onNodeWithContentDescription("Close Start a new game").assertIsDisplayed().performClick()
        } finally { shell("wm size reset") }
    }

    @Test fun capturedPiecesFollowPlayersAcrossFlipRestoreUndoAndSmallLayouts() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        compose.waitUntil(10000) { vm.loaded }
        compose.runOnIdle { vm.newGame(false, true, EngineSettings()) }
        val originalBoard = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
        compose.runOnIdle {
            for ((from, to) in listOf(Square.E2 to Square.E4, Square.D7 to Square.D5,
                Square.E4 to Square.D5, Square.D8 to Square.D5)) {
                vm.tap(from); vm.tap(to)
            }
        }
        assertEquals("Captures must not change board size or position", originalBoard,
            compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
        fun assertCapturedRows() {
            compose.onNodeWithContentDescription("White captured: Black pawn").assertIsDisplayed()
            compose.onNodeWithContentDescription("Black captured: White pawn").assertIsDisplayed()
            assertMainControlsFit()
        }
        assertCapturedRows()
        val board = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
        val opponent = compose.onNodeWithTag("opponent-label").getUnclippedBoundsInRoot()
        val player = compose.onNodeWithTag("player-label").getUnclippedBoundsInRoot()
        val upperCaptures = compose.onNodeWithTag("captured-black").getUnclippedBoundsInRoot()
        val lowerCaptures = compose.onNodeWithTag("captured-white").getUnclippedBoundsInRoot()
        assertTrue("Upper captures must fit inside their player strip",
            upperCaptures.top >= opponent.top && upperCaptures.bottom <= opponent.bottom)
        assertTrue("Lower captures must fit inside their player strip",
            lowerCaptures.top >= player.top && lowerCaptures.bottom <= player.bottom)
        fun saveFrame(filename: String) {
            compose.mainClock.advanceTimeBy(600)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            android.os.SystemClock.sleep(300)
            val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            saveValidationArtifact(filename, "image/png") {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
        fun capturePlayerRows(filename: String, menu: Boolean = false) {
            saveFrame(filename)
            if (menu) {
                val secondaryVisible = compose.onAllNodesWithText("Flip").fetchSemanticsNodes().isNotEmpty()
                compose.onNodeWithContentDescription("More options").performClick()
                for (label in listOf("Undo", "Suggest", "New"))
                    compose.onAllNodes(hasText(label) and hasAnyAncestor(isPopup())).assertCountEquals(0)
                for (label in if (secondaryVisible) listOf("Theme", "About") else listOf("Flip", "History", "Training"))
                    compose.onNode(hasText(label) and hasAnyAncestor(isPopup())).assertIsDisplayed()
                saveFrame(filename.removeSuffix(".png") + "-menu.png")
                compose.onNode(hasText("Theme") and hasAnyAncestor(isPopup())).performScrollTo().performClick()
                compose.onNodeWithContentDescription("Close Color theme").performClick()
            }
        }
        capturePlayerRows("captured-pieces-portrait.png")
        val previewDensity = compose.activity.resources.displayMetrics.density
        try {
            for ((width, height) in listOf(320 to 568, 568 to 320, 360 to 640, 360 to 800, 411 to 891, 600 to 960, 960 to 600,
                800 to 1280, 1280 to 800)) {
                shell("wm size ${(width * previewDensity).toInt()}x${(height * previewDensity).toInt()}")
                compose.waitUntil(10000) {
                    val config = compose.activity.resources.configuration
                    kotlin.math.abs(config.screenWidthDp - width) <= 2 &&
                        kotlin.math.abs(config.screenHeightDp - height) <= 2
                }
                compose.onNodeWithContentDescription("White captured: Black pawn").assertIsDisplayed()
                compose.onNodeWithContentDescription("Black captured: White pawn").assertIsDisplayed()
                assertMainControlsFit()
                capturePlayerRows("captured-pieces-${width}x$height.png", menu = width == 320 || width == 568)
            }
        } finally { shell("wm size reset") }
        compose.waitForIdle()
        val whiteBefore = compose.onNodeWithTag("captured-white").getUnclippedBoundsInRoot()
        val blackBefore = compose.onNodeWithTag("captured-black").getUnclippedBoundsInRoot()
        assertTrue(blackBefore.bottom < whiteBefore.top)
        compose.runOnIdle { vm.flip() }
        assertCapturedRows()
        assertTrue(compose.onNodeWithTag("captured-white").getUnclippedBoundsInRoot().bottom <
            compose.onNodeWithTag("captured-black").getUnclippedBoundsInRoot().top)
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10000) {
            compose.onAllNodesWithContentDescription("White captured: Black pawn").fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        assertCapturedRows()
        val density = compose.activity.resources.displayMetrics.density
        val originalScale = compose.activity.resources.configuration.fontScale
        try {
            shell("wm size ${(320 * density).toInt()}x${(568 * density).toInt()}")
            shell("settings put system font_scale 1.3")
            compose.waitUntil(10000) {
                val config = compose.activity.resources.configuration
                config.screenWidthDp <= 330 && config.fontScale >= 1.29f
            }
            assertCapturedRows()
            capturePlayerRows("captured-pieces-small-portrait.png", menu = true)
            compose.activityRule.scenario.onActivity {
                it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            compose.waitUntil(10000) {
                compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            }
            assertCapturedRows()
            capturePlayerRows("captured-pieces-small-landscape.png", menu = true)
            compose.runOnIdle {
                vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java]
                vm.setHints(HintSettings(100, 4))
            }
            val beforeHint = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
            compose.runOnIdle { vm.suggest() }
            compose.waitUntil(15000) { vm.hint != null && vm.busy == null }
            for (label in listOf("Undo", "Suggest", "New"))
                compose.onNodeWithText(label).assertIsDisplayed()
            compose.onNodeWithContentDescription("More options").assertIsDisplayed()
            val turn = compose.onNodeWithTag("turn-status-label", useUnmergedTree = true)
            val hint = compose.onNodeWithTag("hint-status", useUnmergedTree = true)
            assertTrue("Hint needs a clear gap from turn status",
                hint.getUnclippedBoundsInRoot().left - turn.getUnclippedBoundsInRoot().right >= 7.dp)
            for (text in listOf(turn, hint)) {
                val layouts = mutableListOf<TextLayoutResult>()
                text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                assertTrue("Hint and turn must each stay on one line", layouts.all { it.lineCount == 1 })
            }
            assertEquals("Suggestions cannot move the board", beforeHint,
                compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
            capturePlayerRows("captured-pieces-small-landscape-suggestion.png", menu = true)
        } finally {
            compose.activityRule.scenario.onActivity {
                it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            shell("settings put system font_scale $originalScale")
            shell("wm size reset")
        }
        compose.runOnIdle {
            vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java]
            vm.undo()
        }
        compose.onNodeWithTag("captured-black").assertDoesNotExist()
        compose.onNodeWithContentDescription("White captured: Black pawn").assertIsDisplayed()
        compose.runOnIdle { vm.undo() }
        compose.onNodeWithTag("captured-white").assertDoesNotExist()
        compose.runOnIdle { vm.newGame(false, true, EngineSettings()); vm.setHints(HintSettings()) }
    }

    @Test fun entryButtonsAndBoardFitSmallPortraitAndLandscapeWithoutScrolling() {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
        assertMainControlsFit()
        val density = compose.activity.resources.displayMetrics.density
        val originalFontScale = compose.activity.resources.configuration.fontScale
        try {
            shell("wm size ${(320 * density).toInt()}x${(568 * density).toInt()}")
            compose.waitUntil(10000) { compose.activity.resources.configuration.screenWidthDp <= 330 }
            compose.waitForIdle()
            assertMainControlsFit()
            mainNode("Training").performClick()
            compose.onNodeWithText("Reset to last good move").assertIsDisplayed()
            compose.onNodeWithText("Suggestion settings").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("Close Suggestion settings").performClick()
            compose.onNodeWithContentDescription("Close Training tools").performClick()
            mainNode("History").performClick()
            compose.onNodeWithText("Move history").assertIsDisplayed()
            compose.onAllNodes(hasTestTag("board-legend") and hasAnyAncestor(isDialog())).assertCountEquals(0)
            compose.onNodeWithText("Share PGN").assertIsDisplayed()
            compose.onNodeWithContentDescription("Close Move history").performClick()
            assertMainControlsFit()
            shell("settings put system font_scale 1.3")
            compose.waitUntil(10000) { compose.activity.resources.configuration.fontScale >= 1.29f }
            compose.waitForIdle()
            assertMainControlsFit()
            compose.activityRule.scenario.onActivity {
                it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            compose.waitUntil(10000) {
                compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            }
            compose.waitForIdle()
            assertMainControlsFit()
            lateinit var vm: ChessViewModel
            compose.runOnIdle {
                vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java]
                vm.newGame(false, true, EngineSettings())
                vm.setHints(HintSettings(5000, 64))
                vm.suggest()
            }
            try {
                compose.onNodeWithText("Cancel search").assertDoesNotExist()
                compose.onNodeWithText("Finding a move").assertIsDisplayed()
                assertMainControlsFit()
            } finally {
                compose.runOnIdle { vm.cancel(); vm.setHints(HintSettings()) }
                runBlocking {
                    Stockfish(InstrumentationRegistry.getInstrumentation().targetContext).prepare()
                }
            }
        } finally {
            compose.activityRule.scenario.onActivity {
                it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            shell("settings put system font_scale $originalFontScale")
            shell("wm size reset")
        }
        compose.activityRule.scenario.onActivity {
            it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        try {
            compose.waitUntil(10000) {
                val config = compose.activity.resources.configuration
                config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && config.screenWidthDp >= 600
            }
            compose.waitForIdle()
            assertMainControlsFit()
        } finally {
            compose.activityRule.scenario.onActivity {
                it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }

    }

    @Test fun suggestedMoveBordersStayInsideCorrectSquaresInBothBoardOrientations() {
            lateinit var vm: ChessViewModel
            compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
            compose.waitUntil(10000) { vm.loaded }
            compose.runOnIdle {
                vm.newGame(false, true, EngineSettings())
                vm.setTheme("#c5e99a")
                vm.setHints(HintSettings(150, 4))
                vm.suggest()
            }
            compose.waitUntil(15000) { vm.hint != null && vm.busy == null }
            repeat(2) {
                compose.waitForIdle()
                val hint = vm.hint!!
                val board = compose.onNodeWithTag("chessboard")
                val boardBounds = board.fetchSemanticsNode().boundsInRoot
                val expected = listOf(hint.take(2), hint.substring(2, 4)).map { square ->
                    compose.onNodeWithTag("square-$square").fetchSemanticsNode().boundsInRoot.inflate(1f)
                }
                val squareBounds = ('a'..'h').flatMap { file ->
                    (1..8).map { rank ->
                        compose.onNodeWithTag("square-$file$rank").fetchSemanticsNode().boundsInRoot
                    }
                }
                val labels = ('a'..'h').map { "file-$it" } + (1..8).map { "rank-$it" }
                for (coordinate in labels) {
                    val bounds = compose.onNodeWithTag(coordinate, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                    assertTrue("Coordinate $coordinate must stay inside the original board",
                        squareBounds.any { it.contains(bounds.topLeft) && it.contains(bounds.bottomRight - Offset(.1f, .1f)) })
                    assertTrue("Coordinates must not cover more than 30% of a square",
                        bounds.width <= squareBounds.first().width * .3f + 1 &&
                            bounds.height <= squareBounds.first().height * .3f + 1)
                }
                val frame = board.getUnclippedBoundsInRoot()
                val squareWidths = ('a'..'h').map {
                    val bounds = compose.onNodeWithTag("square-${it}1").getUnclippedBoundsInRoot()
                    (bounds.right - bounds.left).value
                }.sum()
                assertTrue("Coordinates must not shrink or shift the grid",
                    kotlin.math.abs(squareWidths - (frame.right - frame.left).value) <= 1f)
                val coordinateImages = labels.associateWith {
                    compose.onNodeWithTag(it, useUnmergedTree = true).captureToImage().toPixelMap()
                }
                val pixels = board.captureToImage().toPixelMap()
                val color = boardPalette(vm.state.theme).suggestion
                var highlighted = 0
                for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                    val pixel = pixels[x, y]
                    if (kotlin.math.abs(pixel.red - color.red) < .06f &&
                        kotlin.math.abs(pixel.green - color.green) < .06f &&
                        kotlin.math.abs(pixel.blue - color.blue) < .06f) {
                        highlighted++
                        val position = Offset(boardBounds.left + x + .5f, boardBounds.top + y + .5f)
                        assertTrue("Suggested highlight escaped its source/destination square", expected.any { it.contains(position) })
                    }
                }
                assertTrue("Suggestion must be visibly highlighted", highlighted > 100)
                assertTrue(vm.state.moves.isEmpty())
                compose.runOnIdle { vm.cancel() }
                for ((coordinate, before) in coordinateImages) {
                    val after = compose.onNodeWithTag(coordinate, useUnmergedTree = true).captureToImage().toPixelMap()
                    assertEquals(before.width, after.width)
                    assertEquals(before.height, after.height)
                    for (y in 0 until before.height) for (x in 0 until before.width) {
                        assertEquals("Highlights must not cover $coordinate", before[x, y], after[x, y])
                    }
                }
                if (it == 0) {
                    compose.runOnIdle { vm.flip(); vm.suggest() }
                    compose.waitUntil(15000) { vm.hint != null && vm.busy == null }
                }
            }
            compose.runOnIdle { vm.setHints(HintSettings()); vm.cancel() }
        }

    @Test fun selectedCornerCoordinatesRemainUnchangedWithoutExternalGutters() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        compose.waitUntil(10000) { vm.loaded }
        compose.runOnIdle { vm.newGame(false, true, EngineSettings()) }
        for ((flipped, corner, labels) in listOf(
            Triple(false, Square.A1, listOf("file-a", "rank-1")),
            Triple(true, Square.H8, listOf("file-h", "rank-8"))
        )) {
            if (flipped) compose.runOnIdle { vm.tap(Square.E2); vm.tap(Square.E4); vm.flip() }
            val before = labels.associateWith { compose.onNodeWithTag(it, useUnmergedTree = true).captureToImage().toPixelMap() }
            compose.runOnIdle { vm.tap(corner) }
            assertEquals(corner, vm.selected)
            for ((label, first) in before) {
                val next = compose.onNodeWithTag(label, useUnmergedTree = true).captureToImage().toPixelMap()
                for (y in 0 until first.height) for (x in 0 until first.width) {
                    assertEquals("Selection must leave $label readable", first[x, y], next[x, y])
                }
            }
            compose.runOnIdle { vm.tap(corner) }
        }
    }

        private fun assertThemeMenuFits() {
            val dialog = compose.onNodeWithTag("dialog-Color theme").getUnclippedBoundsInRoot()
            val body = compose.onNodeWithTag("dialog-body-Color theme").getUnclippedBoundsInRoot()
            for (label in listOf("Green", "Blue", "Purple", "Rose", "Amber", "Teal", "Custom RGB")) {
                val bounds = compose.onNodeWithText(label).assertIsDisplayed().getUnclippedBoundsInRoot()
                assertTrue("Theme option '$label' needs scrolling", bounds.top >= body.top - 1.dp && bounds.bottom <= body.bottom + 1.dp)
            }
            val footer = compose.onNodeWithTag("theme-footer").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("Theme footer must stay visible", footer.top >= dialog.top && footer.bottom <= dialog.bottom)
        }

    @Test fun themePresetsDropdownAndPinnedFooterFitSmallPhones() {
            compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
            val density = compose.activity.resources.displayMetrics.density
            val originalFontScale = compose.activity.resources.configuration.fontScale
            try {
                shell("wm size ${(320 * density).toInt()}x${(568 * density).toInt()}")
                shell("settings put system font_scale 1.3")
                compose.waitUntil(10000) {
                    val config = compose.activity.resources.configuration
                    config.screenWidthDp <= 330 && config.fontScale >= 1.29f
                }
                mainNode("Theme").performClick()
                assertThemeMenuFits()
                compose.mainClock.advanceTimeBy(100)
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                android.os.SystemClock.sleep(300)
                val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                saveValidationArtifact("theme-footer-simplified.png", "image/png") {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
                bitmap.recycle()
                compose.onNodeWithContentDescription("Red color").assertDoesNotExist()
                compose.onNodeWithText("Custom RGB").performClick()
                compose.onNodeWithContentDescription("Red color").assertExists()
                compose.onNodeWithTag("theme-footer").assertIsDisplayed()
                compose.onNodeWithText("Custom RGB").performScrollTo().performClick()
                assertThemeMenuFits()
                compose.onNodeWithContentDescription("Close Color theme").performClick()
            } finally {
                shell("settings put system font_scale $originalFontScale")
                shell("wm size reset")
            }
    }

    private fun dialogNode(label: String, unmerged: Boolean = false) =
        compose.onNode(hasText(label) and hasAnyAncestor(isDialog()), useUnmergedTree = unmerged)

    private fun assertCenteredButton(label: String, hasSwatch: Boolean = false) {
        val button = dialogNode(label).performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
        val text = dialogNode(label, unmerged = true)
        val bounds = text.getUnclippedBoundsInRoot()
        val results = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        assertTrue("Text must fit inside '$label'", bounds.left >= button.left && bounds.right <= button.right &&
            bounds.top >= button.top && bounds.bottom <= button.bottom)
        val content = if (hasSwatch) compose.onNodeWithTag("theme-content-$label", useUnmergedTree = true)
            .getUnclippedBoundsInRoot() else bounds
        assertTrue("Content '$label' must be vertically centered",
            kotlin.math.abs(((content.top + content.bottom) / 2 - (button.top + button.bottom) / 2).value) <= 1f)
        assertTrue("Label '$label' must be center-aligned", results.isNotEmpty() &&
            results.all { it.layoutInput.style.textAlign == androidx.compose.ui.text.style.TextAlign.Center })
    }

    private fun assertEqualButtonPair(first: String, second: String, hasSwatch: Boolean = false) {
        assertCenteredButton(first, hasSwatch)
        assertCenteredButton(second, hasSwatch)
        val a = dialogNode(first).getUnclippedBoundsInRoot()
        val b = dialogNode(second).getUnclippedBoundsInRoot()
        assertTrue("Paired buttons must have equal widths",
            kotlin.math.abs(((a.right - a.left) - (b.right - b.left)).value) <= 1f)
        assertTrue("Paired buttons must have equal top and bottom alignment",
            kotlin.math.abs((a.top - b.top).value) <= 1f && kotlin.math.abs((a.bottom - b.bottom).value) <= 1f)
    }

    private fun assertFullWidthDialogAction(label: String, title: String) {
        assertCenteredButton(label)
        val button = dialogNode(label).getUnclippedBoundsInRoot()
        val body = compose.onNodeWithTag("dialog-body-$title").getUnclippedBoundsInRoot()
        assertTrue("Standalone '$label' must align with dialog content",
            kotlin.math.abs((button.left - body.left - 20.dp).value) <= 1f &&
                kotlin.math.abs((body.right - button.right - 20.dp).value) <= 1f)
    }

    private fun assertWiderDialogFits(title: String) {
        val dialog = compose.onNodeWithTag("dialog-$title").assertIsDisplayed().getUnclippedBoundsInRoot()
        val screenWidth = compose.activity.resources.configuration.screenWidthDp.dp
        val expected = minOf(screenWidth * .9f, 600.dp)
        assertTrue("Dialog '$title' must use the wider responsive size",
            kotlin.math.abs(((dialog.right - dialog.left) - expected).value) <= 2f)
        assertTrue("Dialog '$title' must retain balanced screen margins",
            kotlin.math.abs(((dialog.left + dialog.right) / 2 - screenWidth / 2).value) <= 2f)
        compose.onNodeWithContentDescription("Close $title").assertIsDisplayed()
    }

    @Test fun dialogButtonsHaveCenteredLabelsAndConsistentDimensionsAcrossPhoneSizes() {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
        val density = compose.activity.resources.displayMetrics.density
        val originalFontScale = compose.activity.resources.configuration.fontScale
        try {
            for (small in listOf(false, true)) {
                if (small) {
                    shell("wm size ${(320 * density).toInt()}x${(568 * density).toInt()}")
                    shell("settings put system font_scale 1.3")
                    compose.waitUntil(10000) {
                        val config = compose.activity.resources.configuration
                        config.screenWidthDp <= 330 && config.fontScale >= 1.29f
                    }
                }
                compose.waitForIdle()
                mainNode("Training").performClick()
                assertWiderDialogFits("Training tools")
                assertFullWidthDialogAction("Suggest move", "Training tools")
                assertFullWidthDialogAction("Reset to last good move", "Training tools")
                val suggest = dialogNode("Suggest move").getUnclippedBoundsInRoot()
                val reset = dialogNode("Reset to last good move").getUnclippedBoundsInRoot()
                assertTrue("Training actions must use separate rows", reset.top >= suggest.bottom + 11.dp)
                assertFullWidthDialogAction("Suggestion settings", "Training tools")
                assertFullWidthDialogAction("How reset works", "Training tools")
                dialogNode("Suggestion settings").performScrollTo().performClick()
                assertWiderDialogFits("Suggestion settings")
                assertEqualButtonPair("Default", "Advanced")
                assertFullWidthDialogAction("Apply settings", "Suggestion settings")
                compose.onNodeWithContentDescription("Close Suggestion settings").performClick()
                compose.onNodeWithContentDescription("Close Training tools").performClick()
                mainNode("New game").performClick()
                assertWiderDialogFits("Start a new game")
                assertEqualButtonPair("Computer", "Local")
                dialogNode("Computer").performScrollTo().performClick()
                assertEqualButtonPair("White", "Black")
                assertEqualButtonPair("Default", "Advanced")
                assertFullWidthDialogAction("Start game", "Start a new game")
                compose.onNodeWithContentDescription("Close Start a new game").performClick()
                mainNode("Theme").performClick()
                assertWiderDialogFits("Color theme")
                for (pair in listOf("Green" to "Blue", "Rose" to "Amber")) {
                    assertEqualButtonPair(pair.first, pair.second, hasSwatch = true)
                }
                compose.onNodeWithContentDescription("Close Color theme").performClick()
                mainNode("About").performClick()
                assertWiderDialogFits("About Midnight Chess")
                assertFullWidthDialogAction("Privacy policy", "About Midnight Chess")
                assertFullWidthDialogAction("Read licenses", "About Midnight Chess")
                compose.onNodeWithContentDescription("Close About Midnight Chess").performClick()
                mainNode("History").performClick()
                assertWiderDialogFits("Move history")
                assertFullWidthDialogAction("Share PGN", "Move history")
                compose.onNodeWithContentDescription("Close Move history").performClick()
            }
        } finally {
            shell("settings put system font_scale $originalFontScale")
            shell("wm size reset")
        }
    }

    @Test fun bothMainActionRowsUseVisibleAccentLabelsAndBordersInEveryTheme() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        compose.waitUntil(10000) { vm.loaded }
        compose.runOnIdle {
            vm.newGame(false, true, EngineSettings())
            vm.tap(Square.E2)
            vm.tap(Square.E4)
        }
        for (hex in listOf("#c5e99a", "#a2c7eb", "#c7a2eb", "#eba2bb", "#ebcda2", "#a2ebeb", "#000000")) {
            compose.runOnIdle { vm.setTheme(hex) }
            val accent = boardPalette(hex).accent
            for (label in listOf("Suggest", "Undo")) {
                val button = compose.onNodeWithText(label).assertIsDisplayed()
                val pixels = button.captureToImage().toPixelMap()
                fun isAccent(x: Int, y: Int): Boolean {
                    val pixel = pixels[x, y]
                    return kotlin.math.abs(pixel.red - accent.red) < .07f &&
                        kotlin.math.abs(pixel.green - accent.green) < .07f &&
                        kotlin.math.abs(pixel.blue - accent.blue) < .07f
                }
                assertTrue("$label border must follow $hex", (0 until pixels.height / 5).any {
                    isAccent(pixels.width / 2, it)
                })
                var textPixels = 0
                for (y in pixels.height / 4 until pixels.height * 3 / 4) {
                    for (x in pixels.width / 4 until pixels.width * 3 / 4) {
                        if (isAccent(x, y)) textPixels++
                    }
                }
                assertTrue("$label label must use the active accent $hex", textPixels > 20)
            }
        }
        compose.runOnIdle { vm.setTheme("#c5e99a") }
    }

    @Test fun pgnSharingProvidesAReadableFileWithTemporaryReadPermission() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pgn = "[Event \"Midnight Chess\"]\n\n1. e4 e5 *\n"
        val intent = pgnShareIntent(context, pgn)
        assertEquals("application/x-chess-pgn", intent.type)
        assertTrue(intent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION")
        val uri = intent.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)
        assertNotNull(uri)
        assertEquals(uri, intent.clipData!!.getItemAt(0).uri)
        assertEquals("content", uri!!.scheme)
        val actual = checkNotNull(context.contentResolver.openInputStream(uri)).bufferedReader().use { it.readText() }
        assertEquals(pgn, actual)
    }

    @Test fun privacyPolicyIsReadableOfflineAndReturnsToAboutWithoutChangingTheGame() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        compose.waitUntil(10000) { vm.loaded }
        compose.runOnIdle {
            vm.newGame(false, true, EngineSettings())
            vm.tap(Square.E2)
            vm.tap(Square.E4)
        }
        val original = vm.state
        mainNode("About").performClick()
        dialogNode("Privacy policy").performScrollTo().performClick()
        assertWiderDialogFits("Privacy policy")
        compose.onNodeWithText("The app does not collect or transmit", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10000) {
            compose.onAllNodesWithContentDescription("Close Privacy policy").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Copies you have shared or saved elsewhere", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Public policy: https://", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Close Privacy policy").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Close About Midnight Chess").assertIsDisplayed().performClick()
        compose.onNodeWithTag("chessboard").assertIsDisplayed()
        compose.runOnIdle {
            val restored = ViewModelProvider(compose.activity)[ChessViewModel::class.java]
            assertEquals(original, restored.state)
        }
    }

    @Test fun licensesAreReadableOfflineAndReturnToAboutWithoutChangingTheGame() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        compose.waitUntil(10000) { vm.loaded }
        compose.runOnIdle {
            vm.newGame(false, true, EngineSettings())
            vm.tap(Square.E2)
            vm.tap(Square.E4)
        }
        val original = vm.state
        mainNode("About").performClick()
        dialogNode("Read licenses").performScrollTo().performClick()
        assertWiderDialogFits("Licenses")
        compose.onNodeWithContentDescription("Close About Midnight Chess").assertDoesNotExist()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10000) {
            compose.onAllNodesWithContentDescription("Close Licenses").fetchSemanticsNodes().isNotEmpty()
        }
        val context = compose.activity
        for (file in listOf("NOTICE.txt", "STOCKFISH-GPL-3.0.txt", "CHESSLIB-APACHE-2.0.txt")) {
            val text = context.assets.open(file).bufferedReader().use { it.readText() }
            compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithContentDescription("Close Licenses").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Close About Midnight Chess").assertIsDisplayed()
        dialogNode("Read licenses").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Close Licenses").assertIsDisplayed()
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitUntil(10000) {
            compose.onAllNodesWithContentDescription("Close About Midnight Chess").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Close Licenses").assertDoesNotExist()
        compose.onNodeWithContentDescription("Close About Midnight Chess").performClick()
        compose.onNodeWithTag("chessboard").assertIsDisplayed()
        compose.runOnIdle {
            val restored = ViewModelProvider(compose.activity)[ChessViewModel::class.java]
            assertEquals(original, restored.state)
        }
    }

    @Test fun difficultySliderUsesNativeSkillAndAdvancedEloIsExplicitlyOptIn() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        compose.waitUntil(10000) { vm.loaded }
        compose.runOnIdle { vm.newGame(false, true, EngineSettings()) }
        mainNode("New game").performClick()
        dialogNode("Computer").performClick()
        compose.onNodeWithContentDescription("Computer skill level").performScrollTo().performSemanticsAction(
            SemanticsActions.SetProgress) { it(7f) }
        dialogNode("Start game").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(EngineSettings(skill = 7), vm.state.engine)
            assertFalse(vm.state.engine.limitStrength)
        }
        mainNode("New game").performClick()
        dialogNode("Advanced").performScrollTo().performClick()
        val checkbox = compose.onNodeWithContentDescription("Use Elo instead of skill level")
        checkbox.assertIsOff()
        val skillBounds = compose.onNodeWithText("Skill Level (0 to 20)").getUnclippedBoundsInRoot()
        val timeBounds = compose.onNodeWithText("Search time (100 to 5000 ms)").getUnclippedBoundsInRoot()
        val eloBounds = compose.onNodeWithText("UCI_Elo (1320 to 3190)").getUnclippedBoundsInRoot()
        assertTrue("Advanced controls must show Skill Level, time, then Elo",
            skillBounds.bottom <= timeBounds.top && timeBounds.bottom <= eloBounds.top)
        compose.onNode(hasSetTextAction() and hasText("Skill Level (0 to 20)")).assertIsEnabled()
        compose.onNodeWithText("UCI_Elo (1320 to 3190)").assertIsNotEnabled()
        checkbox.performScrollTo().performClick()
        checkbox.assertIsOn()
        compose.onNodeWithContentDescription("Computer skill level").assertIsNotEnabled()
        compose.onNodeWithText("Skill Level (0 to 20)").assertIsNotEnabled()
        compose.onNode(hasSetTextAction() and hasText("UCI_Elo (1320 to 3190)"))
            .performScrollTo().performTextReplacement("1600")
        compose.onNode(hasSetTextAction() and hasText("Search time (100 to 5000 ms)"))
            .performScrollTo().performTextReplacement("250")
        dialogNode("Start game").performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(vm.state.engine.limitStrength)
            assertEquals(1600, vm.state.engine.elo)
            assertEquals(250, vm.state.engine.time)
            assertEquals(HintSettings(), vm.state.hints)
            vm.newGame(false, true, EngineSettings())
        }
    }

    @Test fun longDialogsUseAdditionalHeightOnTallPhonesWithoutHidingTheirCloseButton() {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
        val density = compose.activity.resources.displayMetrics.density
        try {
            shell("wm size ${(411 * density).toInt()}x${(891 * density).toInt()}")
            compose.waitUntil(10000) { compose.activity.resources.configuration.screenHeightDp >= 880 }
            compose.waitForIdle()
            mainNode("About").performClick()
            dialogNode("Read licenses").performScrollTo().performClick()
            val dialog = compose.onNodeWithTag("dialog-Licenses").getUnclippedBoundsInRoot()
            assertTrue("Long dialogs must be allowed past the former 650dp height cap",
                dialog.bottom - dialog.top > 650.dp)
            assertWiderDialogFits("Licenses")
            val close = compose.onNodeWithContentDescription("Close Licenses")
                .assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(close.top >= dialog.top && close.bottom <= dialog.bottom)
            compose.onNodeWithTag("dialog-body-Licenses").performTouchInput { swipeUp() }
            compose.onNodeWithContentDescription("Close Licenses").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("Close About Midnight Chess").assertIsDisplayed().performClick()
        } finally { shell("wm size reset") }
    }

    @Test fun dialogKeyboardDoesNotResizeTheBoardOrChangeItsLayoutMode() {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
        val density = compose.activity.resources.displayMetrics.density
        try {
            for ((width, height) in listOf(411 to 891, 960 to 600)) {
                shell("wm size ${(width * density).toInt()}x${(height * density).toInt()}")
                compose.waitUntil(10000) {
                    val config = compose.activity.resources.configuration
                    kotlin.math.abs(config.screenWidthDp - width) <= 2 &&
                        kotlin.math.abs(config.screenHeightDp - height) <= 2
                }
                val before = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
                mainNode("Training").performClick()
                dialogNode("Suggestion settings").performScrollTo().performClick()
                dialogNode("Advanced").performScrollTo().performClick()
                compose.onNode(hasSetTextAction() and hasText("Search time (100 to 5000 ms)"))
                    .performScrollTo().performClick()
                compose.waitUntil(10000) {
                    ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                }
                assertEquals("Keyboard must not resize the non-editable game screen", before,
                    compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
                compose.onNodeWithContentDescription("Close Suggestion settings").performClick()
                compose.onNodeWithContentDescription("Close Training tools").performClick()
                compose.waitUntil(10000) {
                    ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) != true
                }
                assertEquals(before, compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
            }
        } finally { shell("wm size reset") }
    }

    @Test fun unconfirmedGameAndSuggestionChoicesSurviveActivityRecreation() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java] }
        compose.waitUntil(10000) { vm.loaded }
        compose.runOnIdle { vm.newGame(false, true, EngineSettings()) }
        mainNode("New game").performClick()
        dialogNode("Computer").performClick()
        dialogNode("Black").performClick()
        dialogNode("Advanced").performClick()
        compose.onNode(hasSetTextAction() and hasText("Search time (100 to 5000 ms)")).performScrollTo().performTextReplacement("750")
        compose.activityRule.scenario.recreate()
        dialogNode("Computer").assertIsSelected()
        dialogNode("Black").assertIsSelected()
        dialogNode("Advanced").assertIsSelected()
        compose.onNode(hasSetTextAction() and hasText("Search time (100 to 5000 ms)")).assertTextContains("750")
        dialogNode("Start game").performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(vm.state.computer)
            assertFalse(vm.state.humanWhite)
            assertEquals(750, vm.state.engine.time)
            vm.newGame(false, true, EngineSettings())
        }
        mainNode("Training").performClick()
        dialogNode("Suggestion settings").performClick()
        dialogNode("Advanced").performClick()
        compose.onNode(hasSetTextAction() and hasText("Search time (100 to 5000 ms)")).performTextReplacement("220")
        compose.onNode(hasSetTextAction() and hasText("Depth limit (1 to 64 plies)")).performTextReplacement("6")
        compose.activityRule.scenario.recreate()
        dialogNode("Advanced").assertIsSelected()
        compose.onNode(hasSetTextAction() and hasText("Search time (100 to 5000 ms)")).assertTextContains("220")
        compose.onNode(hasSetTextAction() and hasText("Depth limit (1 to 64 plies)")).assertTextContains("6")
        dialogNode("Apply settings").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(HintSettings(220, 6), vm.state.hints)
            vm.setHints(HintSettings())
        }
        compose.onNodeWithContentDescription("Close Training tools").performClick()
    }
}

