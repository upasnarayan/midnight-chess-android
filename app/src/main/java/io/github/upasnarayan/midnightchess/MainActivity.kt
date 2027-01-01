package io.github.upasnarayan.midnightchess

import android.content.Intent
import android.animation.ValueAnimator
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.database.ContentObserver
import android.graphics.Paint
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.content.res.ColorStateList
import android.widget.ProgressBar
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import android.view.animation.PathInterpolator
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import java.io.IOException
import android.content.ActivityNotFoundException
import kotlinx.coroutines.launch
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent { MidnightApp() }
    }
}

@Composable
private fun SpacedPortrait(
    height: Dp,
    compact: Boolean,
    dense: Boolean,
    header: @Composable () -> Unit,
    status: @Composable () -> Unit,
    opponent: @Composable () -> Unit,
    player: @Composable () -> Unit,
    legend: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    board: @Composable () -> Unit
) {
    val padding = if (dense) 4.dp else (height * .03f).coerceIn(8.dp, 32.dp)
    if (compact) {
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                SpacedPortraitContent(maxHeight, padding, false, header, status, opponent, player,
                    legend, {}, board)
            }
            Box(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = padding)) { actions() }
        }
    } else {
        SpacedPortraitContent(height, padding, true, header, status, opponent, player, legend, actions, board)
    }
}

@Composable
private fun SpacedPortraitContent(
    height: Dp,
    edgePadding: Dp,
    bottomEdge: Boolean,
    header: @Composable () -> Unit,
    status: @Composable () -> Unit,
    opponent: @Composable () -> Unit,
    player: @Composable () -> Unit,
    legend: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    board: @Composable () -> Unit
) {
    Layout(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp).verticalScroll(rememberScrollState())
        .testTag("portrait-content"), content = {
        Box { header() }
        Box { status() }
        Box(Modifier.testTag("opponent-label")) { opponent() }
        Box { board() }
        Box(Modifier.testTag("player-label")) { player() }
        Box { legend() }
        Box { actions() }
    }) { measurables, constraints ->
        val width = constraints.maxWidth
        val controls = Constraints(minWidth = width, maxWidth = width)
        val measured = measurables.mapIndexed { index, measurable ->
            measurable.measure(if (index == 3) Constraints.fixed(width, width) else controls)
        }
        val (header, turn, opponent) = measured.take(3)
        val board = measured[3]
        val player = measured[4]
        val legend = measured[5]
        val actions = measured[6]
        val viewport = height.roundToPx()
        val gap = (if (edgePadding <= 4.dp) 1.dp else 4.dp).roundToPx()
        val gapCount = if (bottomEdge) 6 else 4
        val elements = measured.sumOf { it.height }
        val edges = if (bottomEdge) 2 else 1
        val padding = edgePadding.roundToPx()
            .coerceAtMost(((viewport - elements - gapCount * gap) / edges).coerceAtLeast(0))
        val total = maxOf(viewport, elements + gapCount * gap + edges * padding)
        val extra = total - elements - gapCount * gap - edges * padding
        val headerY = padding
        val opponentY = headerY + header.height + turn.height + 2 * gap + (extra * .45f).roundToInt()
        val boardY = opponentY + opponent.height + gap
        val playerY = boardY + board.height + gap
        val actionsY = total - (if (bottomEdge) padding else 0) - actions.height
        layout(width, total) {
            header.placeRelative(0, headerY)
            turn.placeRelative(0, (headerY + header.height + opponentY - turn.height) / 2)
            opponent.placeRelative(0, opponentY)
            board.placeRelative(0, boardY)
            player.placeRelative(0, playerY)
            legend.placeRelative(0, (playerY + player.height + actionsY - legend.height) / 2)
            actions.placeRelative(0, actionsY)
        }
    }
}

@Composable
private fun actionColumnWidths(): List<Dp> {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium
    return remember(density, measurer, style) {
        listOf(listOf("Undo", "Flip"), listOf("Suggest", "History"), listOf("New", "Training")).map { labels ->
            with(density) {
                maxOf(48.dp, (labels.maxOf { measurer.measure(it, style).size.width } +
                    2 * (3.dp.roundToPx() + 4.dp.roundToPx()) + 1).toDp())
            }
        }
    }
}

internal data class ControlLayout(val dense: Boolean, val allActions: Boolean, val legend: Boolean,
    val twoColumns: Boolean = false)

internal data class ControlCandidate(val layout: ControlLayout, val requiredHeight: Int, val labelsFit: Boolean)

internal fun chooseControlLayout(candidates: List<ControlCandidate>, height: Int): ControlLayout =
    candidates.firstOrNull { it.labelsFit && it.requiredHeight <= height }?.layout
        ?: ControlLayout(true, false, false)

@Composable
private fun controlLayout(width: Dp, height: Dp, landscape: Boolean): ControlLayout {
    return chooseControlLayout(controlCandidates(width, landscape), with(LocalDensity.current) { height.roundToPx() })
}

@Composable
internal fun controlCandidates(width: Dp, landscape: Boolean): List<ControlCandidate> {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val columns = actionColumnWidths()
    val typography = MaterialTheme.typography
    return remember(width, landscape, density, measurer, columns, typography) {
        with(density) {
            fun textHeight(text: String, style: TextStyle, available: Int = width.roundToPx()) =
                measurer.measure(text, style, constraints = Constraints(maxWidth = available.coerceAtLeast(1))).size.height
            val name = maxOf(18.dp.roundToPx(), textHeight("White player", typography.labelMedium))
            val status = maxOf(24.dp.roundToPx(), textHeight("White to move", typography.titleSmall))
            val normalHeader = maxOf(48.dp.roundToPx(), textHeight("midnightchess.", TextStyle(fontSize = 23.sp)),
                listOf("Theme", "About").maxOf { textHeight(it, typography.labelLarge) } + 16.dp.roundToPx())
            val denseHeader = maxOf(24.dp.roundToPx(), textHeight("midnightchess.", TextStyle(fontSize = 16.sp)))
            val minimumBrand = 48.dp.roundToPx() +
                measurer.measure("midnightchess.", TextStyle(fontSize = 10.sp, letterSpacing = (-.7).sp)).size.width
            val headerButtons = listOf("Theme", "About").sumOf {
                maxOf(58.dp.roundToPx(), measurer.measure(it, typography.labelLarge).size.width + 24.dp.roundToPx())
            }
            fun captureHeight(dense: Boolean): Int {
                val icon = if (dense) 16.dp else 18.dp
                val gap = if (dense) 1.dp else 2.dp
                val count = ((width + gap) / (icon + gap)).toInt().coerceAtLeast(1)
                val rows = (15 + count - 1) / count
                return (icon * rows + gap * (rows - 1)).roundToPx()
            }
            var labelsFit = true
            fun buttonRow(labels: List<String>, widths: List<Dp>) = labels.mapIndexed { index, label ->
                val available = widths[index].roundToPx() - 2 * (3.dp.roundToPx() + 4.dp.roundToPx()) - 1
                val measured = measurer.measure(label, typography.labelMedium,
                    constraints = Constraints(maxWidth = available.coerceAtLeast(1)))
                if (measured.lineCount > 1 || measured.hasVisualOverflow) labelsFit = false
                maxOf(48.dp.roundToPx(), measured.size.height + 2 * (6.dp.roundToPx() + 4.dp.roundToPx()))
            }.max()
            fun actionHeight(dense: Boolean, twoColumns: Boolean): Int {
                if (twoColumns) {
                    val slots = List(2) { (width - 6.dp) / 2 }
                    return listOf(listOf("Undo", "Suggest"), listOf("New", "Flip"), listOf("History", "Training"))
                        .sumOf { buttonRow(it, slots) } + 8.dp.roundToPx()
                }
                if (dense) {
                    val oneRow = columns.reduce { total, value -> total + value } + 66.dp <= width
                    val extra = if (oneRow) (width - columns.reduce { total, value -> total + value } - 66.dp) / 3 else 0.dp
                    val slots = if (oneRow) columns.map { it + extra } else List(3) { (width - 12.dp) / 3 }
                    return buttonRow(listOf("Undo", "Suggest", "New"), slots) +
                        buttonRow(listOf("Flip", "History", "Training"), slots) +
                        4.dp.roundToPx() + if (oneRow) 0 else 52.dp.roundToPx()
                }
                val gap = if (width >= 400.dp) 10.dp else 6.dp
                val slots = List(3) { (width - gap * 2) / 3 }
                return buttonRow(listOf("Undo", "Suggest", "New"), slots) +
                    buttonRow(listOf("Flip", "History", "Training"), slots) + 6.dp.roundToPx()
            }
            var legendRows = 1
            var lineWidth = 0
            var legendLine = 0
            for (label in listOf("White's last move", "Black's last move", "Suggested move")) {
                val text = measurer.measure(label, typography.bodyLarge.copy(fontSize = 11.sp, lineHeight = 15.sp))
                val item = 11.dp.roundToPx() + 4.dp.roundToPx() + text.size.width
                if (lineWidth > 0 && lineWidth + 8.dp.roundToPx() + item > width.roundToPx()) {
                    legendRows++
                    lineWidth = 0
                }
                lineWidth += (if (lineWidth == 0) 0 else 8.dp.roundToPx()) + item
                legendLine = maxOf(legendLine, text.size.height, 11.dp.roundToPx())
            }
            val legend = legendRows * legendLine + (legendRows - 1) * 4.dp.roundToPx()
            val candidates = mutableListOf<ControlCandidate>()
            var threeColumnLabelsFit = false
            for (choice in listOf(ControlLayout(false, true, true), ControlLayout(false, true, false),
                ControlLayout(true, true, false), ControlLayout(true, true, false, twoColumns = true))) {
                labelsFit = true
                if (choice.twoColumns && threeColumnLabelsFit) continue
                val actions = actionHeight(choice.dense, choice.twoColumns)
                if (!choice.twoColumns) threeColumnLabelsFit = threeColumnLabelsFit || labelsFit
                if (!choice.dense && minimumBrand + headerButtons > width.roundToPx()) labelsFit = false
                val strip = name + captureHeight(choice.dense) + if (choice.dense) 0 else 2.dp.roundToPx()
                val gaps = if (landscape) (if (choice.dense) 4.dp else 8.dp).roundToPx()
                    else (if (choice.dense) 1.dp else 4.dp).roundToPx() * 6
                val required = strip * 2 + status + (if (choice.twoColumns) maxOf(denseHeader, 48.dp.roundToPx())
                    else if (choice.dense) denseHeader else normalHeader) +
                    actions + (if (choice.legend) legend else 0) + gaps
                candidates += ControlCandidate(choice, required, labelsFit)
            }
            candidates
        }
    }
}

@Composable
private fun BoardFirstScreen(vm: ChessViewModel, palette: BoardPalette, showDialog: (String) -> Unit) {
    val top = if (vm.state.flipped) Side.WHITE else Side.BLACK
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight && maxWidth >= 480.dp
        if (landscape) {
            val side = minOf(maxWidth - 224.dp, maxHeight - 16.dp).coerceAtLeast(1.dp)
            val spare = (maxWidth - side - 224.dp).coerceAtLeast(0.dp)
            val boardGap = 8.dp + minOf(16.dp, spare)
            val rail = maxWidth - side - 16.dp - boardGap
            val layout = controlLayout(rail, side, landscape = true)
            Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(rail).height(side).testTag("left-controls"),
                    verticalArrangement = Arrangement.spacedBy(if (layout.dense) 1.dp else 4.dp)) {
                    Box(Modifier.testTag("opponent-label")) { PlayerLabel(top, vm, tight = layout.dense, smallCaptures = layout.dense) }
                    val middle = Modifier.weight(1f).fillMaxWidth()
                    Column(if (layout.allActions) middle else middle.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.SpaceEvenly) {
                        GameHeader(showDialog, Modifier.fillMaxWidth(), compact = layout.dense, dense = layout.dense,
                            options = layout.twoColumns)
                        GameStatus(vm)
                        if (layout.twoColumns) NarrowActions(vm, showDialog)
                        else if (layout.dense) CompactActions(vm, showDialog, showSecondary = layout.allActions)
                        else MainActions(vm, showDialog, spacious = false, gap = if (rail >= 400.dp) 10.dp else 6.dp)
                        if (layout.legend) BoardLegend(palette)
                    }
                    Box(Modifier.testTag("player-label")) {
                        PlayerLabel(top.flip(), vm, tight = layout.dense, smallCaptures = layout.dense, capturesAbove = true)
                    }
                }
                Spacer(Modifier.width(boardGap))
                Box(Modifier.size(side).testTag("fitted-board-region")) {
                    BoardArea(vm, palette, Modifier.fillMaxSize(), compact = true)
                }
            }
        } else {
            val side = (maxWidth - 16.dp).coerceAtLeast(1.dp)
            val layout = controlLayout(side, maxHeight - side, landscape = false)
            SpacedPortrait(maxHeight, !layout.allActions, layout.dense,
                header = { GameHeader(showDialog, Modifier.fillMaxWidth(), layout.dense, layout.dense,
                    options = layout.twoColumns) },
                status = { GameStatus(vm) },
                opponent = { PlayerLabel(top, vm, tight = layout.dense, smallCaptures = layout.dense) },
                player = { PlayerLabel(top.flip(), vm, tight = layout.dense, smallCaptures = layout.dense) },
                legend = { if (layout.legend) BoardLegend(palette) },
                actions = {
                    if (layout.twoColumns) NarrowActions(vm, showDialog)
                    else if (layout.dense) CompactActions(vm, showDialog, showSecondary = layout.allActions)
                    else MainActions(vm, showDialog, spacious = false, gap = if (side >= 400.dp) 10.dp else 6.dp)
                },
                board = { BoardArea(vm, palette, Modifier.size(side), compact = true) })
        }
    }
}

data class BoardPalette(
    val accent: Color, val light: Color, val dark: Color, val whiteTrail: Color,
    val blackTrail: Color, val suggestion: Color, val panel: Color, val background: Color
)

fun boardPalette(hex: String): BoardPalette {
    val source = android.graphics.Color.parseColor(hex)
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(source, hsl)
    fun hslColor(offset: Float, saturation: Float, lightness: Float) =
        Color(ColorUtils.HSLToColor(floatArrayOf((hsl[0] + offset + 360) % 360, saturation, lightness)))
    val panel = hslColor(0f, .1f.coerceAtMost(hsl[1]), .12f)
    fun readable(value: Int): Color {
        for (step in 0..100) {
            val adjusted = ColorUtils.blendARGB(value, android.graphics.Color.WHITE, step / 100f)
            if (ColorUtils.calculateContrast(adjusted, panel.toArgb()) >= 4.5) return Color(adjusted)
        }
        return Color.White
    }
    return BoardPalette(readable(source), hslColor(0f, .2f.coerceAtMost(hsl[1]), .78f),
        hslColor(0f, .2f.coerceAtMost(hsl[1]), .64f), hslColor(-40f, .55f, .77f),
        hslColor(110f, .45f, .77f), readable(hslColor(190f, .75f, .76f).toArgb()),
        panel, hslColor(0f, .1f.coerceAtMost(hsl[1]), .08f))
}

@Composable
fun MidnightApp(vm: ChessViewModel = viewModel()) {
    val palette = remember(vm.state.theme) { boardPalette(vm.state.theme) }
    val scheme = darkColorScheme(primary = palette.accent, onPrimary = Color(0xff141817),
        background = palette.background, surface = palette.panel, onSurface = Color(0xffedf0e9),
        onBackground = Color(0xffedf0e9), onSurfaceVariant = Color(0xffadb4af),
        secondary = palette.accent, onSecondary = Color(0xff141817),
        secondaryContainer = Color(ColorUtils.blendARGB(palette.panel.toArgb(), palette.accent.toArgb(), .18f)),
        onSecondaryContainer = palette.accent, surfaceVariant = palette.panel,
        surfaceContainer = palette.panel, surfaceContainerLow = palette.panel,
        surfaceContainerHigh = palette.panel, surfaceContainerHighest = palette.panel,
        outline = palette.accent, outlineVariant = Color(0xffadb4af), surfaceTint = palette.accent)
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize()) {
            if (!vm.loaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingContent()
                }
            } else {
                Column(Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                    .testTag("game-screen")) {
                    BoardFirstScreen(vm, palette) { dialog = it }
                }
            }
            vm.error?.let { message ->
                AppDialog("Unable to complete action", vm::dismissError) { Text(message) }
            }
            when (dialog) {
                "new" -> NewGameDialog(vm, onClose = { dialog = null })
                "training" -> AppDialog("Training tools", { dialog = null }) {
                    TrainingTools(vm, onSuggest = { vm.suggest(); dialog = null },
                        onReset = { vm.findMistake(); dialog = null }, onSettings = { dialog = "hints" })
                }
                "history" -> AppDialog("Move history", { dialog = null }) {
                    MoveHistory(vm) {
                        val pgn = vm.pgn()
                        scope.launch {
                            try {
                                val intent = pgnShareIntent(context, pgn)
                                context.startActivity(Intent.createChooser(intent, "Share game"))
                            } catch (failure: IOException) {
                                vm.reportSharingError(failure)
                            } catch (failure: ActivityNotFoundException) {
                                vm.reportSharingError(failure)
                            } catch (failure: IllegalArgumentException) {
                                vm.reportSharingError(failure)
                            }
                        }
                    }
                }
                "hints" -> HintDialog(vm, onClose = { dialog = "training" })
                "theme" -> ThemeDialog(vm, onClose = { dialog = null })
                "about" -> AppDialog("About Midnight Chess", { dialog = null }) {
                    Text("Native Android chess. Play locally or against the computer and train offline.")
                    Text("Version ${BuildConfig.VERSION_NAME}. No accounts, ads, analytics, or internet permission.")
                    DialogAction("Privacy policy", outlined = true, onClick = { dialog = "privacy" })
                    Text("Stockfish 19 Lite (Stockfish.js 19.0.2 native build): GPLv3. Chesslib 1.3.7: Apache 2.0. App source: GPLv3.")
                    SelectionText("https://github.com/upasnarayan/midnight-chess-android")
                    Text("Licenses and corresponding source instructions are bundled with the app.")
                    var licenses by remember { mutableStateOf<String?>(null) }
                    DialogAction("Read licenses", outlined = true, onClick = {
                        licenses = context.assets.open("NOTICE.txt").bufferedReader().use { it.readText() } +
                            "\n\n" + context.assets.open("STOCKFISH-GPL-3.0.txt").bufferedReader().use { it.readText() } +
                            "\n\n" + context.assets.open("CHESSLIB-APACHE-2.0.txt").bufferedReader().use { it.readText() }
                    })
                    licenses?.let { SelectionText(it) }
                }
                "privacy" -> AppDialog("Privacy policy", { dialog = "about" }) {
                    val policy = remember(context) {
                        context.assets.open("privacy-policy.txt").bufferedReader().use { it.readText() }
                    }
                    policy.trim().split("\n\n").forEach { SelectionText(it) }
                }
            }
            if (vm.promotion.isNotEmpty()) AppDialog("Promote pawn", vm::cancelPromotion) {
                Text("Choose your pawn's new piece.")
                listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT).chunked(2).forEach { pieces ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pieces.forEach { type ->
                            val move = vm.promotion.single { it.promotion.pieceType == type }
                            val label = type.name.lowercase().replaceFirstChar { it.uppercase() }
                            Button(onClick = { vm.promote(move) },
                                modifier = Modifier.weight(1f).heightIn(min = 64.dp)
                                    .semantics { contentDescription = label },
                                contentPadding = PaddingValues(8.dp)) {
                                PieceDrawing(move.promotion, Modifier.size(40.dp))
                            }
                        }
                    }
                }
            }
            vm.mistake?.takeIf { dialog == null }?.let { reset ->
                AppDialog("Reset to last good move?", vm::dismissMistake) {
                    Text("Return to before ${moveLabel(reset.index, reset.played)}. Stockfish suggests ${reset.san}.")
                    Text("Later moves and the saved game will be replaced. Share the PGN first if you want to keep them.")
                    DialogAction("Reset position", onClick = vm::confirmReset)
                }
            }
            vm.resetOutcome?.takeIf { dialog == null }?.let { result ->
                AppDialog("Reset analysis", vm::dismissResetOutcome) { Text(result) }
            }
        }
    }
}

@Composable
private fun GameHeader(showDialog: (String) -> Unit, modifier: Modifier = Modifier, compact: Boolean = false,
    dense: Boolean = false, options: Boolean = false) {
    Row(modifier.heightIn(min = if (dense) 24.dp else if (compact) 40.dp else 48.dp).testTag("game-header"),
        verticalAlignment = Alignment.CenterVertically) {
        val colors = MaterialTheme.colorScheme
        Row(Modifier.weight(1f).padding(end = 8.dp).testTag("header-brand"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val badge = if (dense) 24.dp else 32.dp
            Box(Modifier.size(badge).background(colors.primary, RoundedCornerShape(9.dp))
                .testTag("brand-badge").clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                Text("\u265e", color = colors.onPrimary, fontSize = ((badge.value - 4) / LocalDensity.current.fontScale).sp,
                    lineHeight = (badge.value / LocalDensity.current.fontScale).sp)
            }
            BasicText(buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("midnight") }
                withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = colors.onSurfaceVariant)) { append("chess") }
                withStyle(SpanStyle(color = colors.primary)) { append(".") }
            }, modifier = Modifier.weight(1f).testTag("brand-wordmark").semantics { heading() },
                style = TextStyle(color = colors.onSurface, fontFamily = FontFamily.SansSerif, letterSpacing = (-.7).sp),
                maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = if (dense) 16.sp else 23.sp, stepSize = .5.sp))
        }
        if (!compact) {
            TextButton(onClick = { showDialog("theme") }) { Text("Theme") }
            TextButton(onClick = { showDialog("about") }) { Text("About") }
        }
        if (options) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            Box {
                IconButton({ expanded = !expanded }, Modifier.size(48.dp).testTag("more-options")
                    .semantics { contentDescription = "More options" }) {
                    Text("\u22ee", color = colors.primary, fontSize = 24.sp)
                }
                DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                    for ((label, dialog) in listOf("Theme" to "theme", "About" to "about")) {
                        DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; showDialog(dialog) })
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberSystemAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    val resolver = context.contentResolver
    fun systemAnimationsEnabled() =
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f &&
            ValueAnimator.areAnimatorsEnabled()
    var animationsEnabled by remember(resolver) { mutableStateOf(systemAnimationsEnabled()) }
    DisposableEffect(resolver) {
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) { animationsEnabled = systemAnimationsEnabled() }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        animationsEnabled = systemAnimationsEnabled()
        val stopObservingNativeScale: () -> Unit
        if (Build.VERSION.SDK_INT >= 33) {
            val listener = ValueAnimator.DurationScaleChangeListener {
                animationsEnabled = systemAnimationsEnabled()
            }
            ValueAnimator.registerDurationScaleChangeListener(listener)
            stopObservingNativeScale = { ValueAnimator.unregisterDurationScaleChangeListener(listener) }
        } else {
            // Older Android versions do not expose the native animator-scale callback.
            val refresh = object : Runnable {
                override fun run() {
                    animationsEnabled = systemAnimationsEnabled()
                    handler.postDelayed(this, 100)
                }
            }
            handler.post(refresh)
            stopObservingNativeScale = { handler.removeCallbacks(refresh) }
        }
        animationsEnabled = systemAnimationsEnabled()
        onDispose {
            resolver.unregisterContentObserver(observer)
            stopObservingNativeScale()
        }
    }
    return animationsEnabled
}

@Composable
fun LoadingContent() {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        if (animationsEnabled) LoadingIndicator()
        Text("Loading game")
        if (!animationsEnabled) Text("Restoring saved game", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun LoadingIndicator(modifier: Modifier = Modifier.size(48.dp)) {
    val color = MaterialTheme.colorScheme.primary
    AndroidView(modifier = modifier.testTag("loading-spinner").semantics {
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }, factory = { context ->
        ProgressBar(context, null, android.R.attr.progressBarStyleLarge).apply {
            isIndeterminate = true
        }
    }, update = { it.indeterminateTintList = ColorStateList.valueOf(color.toArgb()) })
}

@Composable
private fun SelectionText(text: String) {
    androidx.compose.foundation.text.selection.SelectionContainer { Text(text, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun GameStatus(vm: ChessViewModel) {
    val board = remember(vm.state.moves) { vm.board }
    val gameOver = board.finished
    val finished = gameOver && vm.busy == null
    val background = when {
        !finished -> Color.Transparent
        !board.isMated -> Color(0xffd0d3d8)
        !vm.state.computer || (board.sideToMove == Side.BLACK) == vm.state.humanWhite -> Color(0xfff2c14e)
        else -> Color(0xff9db4d0)
    }
    val animations = rememberSystemAnimationsEnabled()
    var previouslyFinished by remember { mutableStateOf(gameOver) }
    var reveal by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(gameOver, animations) {
        val animate = gameOver && !previouslyFinished && animations
        previouslyFinished = gameOver
        if (animate) {
            reveal = 0f
            animatePieceMovement(duration = 650) { reveal = it }
        } else reveal = 1f
    }
    val visibleReveal = if (gameOver && !previouslyFinished && animations) 0f else reveal
    val hint = vm.hint?.takeIf { vm.busy == null && !gameOver }
    val san = remember(vm.state.moves, hint) { hint?.let { sanHistory(vm.state.moves + it).last() } }
    val statusText = vm.busy ?: board.resultLabel(vm.state.computer, vm.state.humanWhite)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fullHint = san?.let { "Suggested: $it" }
    val needsShortHint = fullHint != null && with(density) {
        measurer.measure(statusText, style = MaterialTheme.typography.titleSmall).size.width +
            measurer.measure(fullHint, style = MaterialTheme.typography.bodySmall).size.width + 8.dp.toPx() > maxWidth.toPx()
    }
    val shownStatus = if (needsShortHint && board.isKingAttacked && vm.busy == null && !gameOver)
        "${board.sideToMove.label()} · Check" else statusText
    val hintWidth = maxWidth * .45f
    Row(Modifier.fillMaxWidth().heightIn(min = 24.dp).testTag("game-status")
        .clip(RoundedCornerShape(6.dp))
        .background(if (finished) Color(0xffadb4af) else Color.Transparent)
        .drawWithContent {
            if (finished) clipRect(right = size.width * visibleReveal) { drawRect(background) }
            drawContent()
        }
        .padding(horizontal = if (finished) 8.dp else 0.dp)
        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(shownStatus, Modifier.weight(1f).testTag("turn-status-label")
                .semantics { contentDescription = statusText },
                color = if (finished) Color(0xff141817) else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            if (san != null) {
                Text(if (needsShortHint) "Hint: $san" else "Suggested: $san",
                    Modifier.widthIn(max = hintWidth).testTag("hint-status")
                        .semantics { contentDescription = "Suggested move: $san" },
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (vm.busy == null && vm.computerTurn) Text("Retry move",
            Modifier.clickable(role = Role.Button, onClick = vm::scheduleComputer),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
    }
}

@Composable
private fun NarrowActions(vm: ChessViewModel, showDialog: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("main-actions"),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (labels in listOf(listOf("Undo", "Suggest"), listOf("New", "Flip"), listOf("History", "Training"))) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (label in labels) {
                    val enabled = when (label) {
                        "Undo" -> vm.state.moves.isNotEmpty() &&
                            !(vm.state.computer && !vm.state.humanWhite && vm.state.moves.size == 1)
                        "Suggest" -> vm.busy == null && !vm.computerTurn && !vm.board.finished
                        else -> true
                    }
                    DialogAction(label, {
                        when (label) {
                            "Undo" -> vm.undo()
                            "Suggest" -> vm.suggest()
                            "Flip" -> vm.flip()
                            "New" -> showDialog("new")
                            "History" -> showDialog("history")
                            "Training" -> showDialog("training")
                        }
                    }, modifier = Modifier.weight(1f).semantics {
                        when (label) {
                            "New" -> contentDescription = "New game"
                            "Flip" -> contentDescription = "Flip board"
                        }
                    }, outlined = label != "New", enabled = enabled, compact = true)
                }
            }
        }
    }
}

@Composable
private fun CompactActions(vm: ChessViewModel, showDialog: (String) -> Unit, showSecondary: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val canUndo = vm.state.moves.isNotEmpty() &&
        !(vm.state.computer && !vm.state.humanWhite && vm.state.moves.size == 1)
    val canSuggest = vm.busy == null && !vm.computerTurn && !vm.board.finished
    val outlinedColors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary,
        disabledContentColor = colors.onSurface.copy(alpha = .55f))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labelStyle = MaterialTheme.typography.labelMedium
        val gap = 6.dp
        val widths = actionColumnWidths()
        val oneRow = widths.reduce { total, width -> total + width } + 48.dp + gap * 3 <= maxWidth
        val extra = if (oneRow) (maxWidth - widths.reduce { total, width -> total + width } - 48.dp - gap * 3) / 3 else 0.dp
        var expanded by rememberSaveable { mutableStateOf(false) }
        val verticalInset = 6.dp
        val visualHeight = 36.dp
        val buttons: @Composable RowScope.(Boolean) -> Unit = { singleRow ->
            OutlinedButton(vm::undo,
                (if (singleRow) Modifier.width(widths[0] + extra) else Modifier.weight(1f))
                    .heightIn(min = 48.dp).padding(horizontal = 3.dp, vertical = verticalInset)
                    .heightIn(min = visualHeight).testTag("action-Undo"),
                shape = RoundedCornerShape(8.dp), enabled = canUndo, colors = outlinedColors,
                border = BorderStroke(1.dp, if (canUndo) colors.primary else colors.onSurface.copy(alpha = .4f)),
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)) { Text("Undo", style = labelStyle) }
            OutlinedButton(vm::suggest,
                (if (singleRow) Modifier.width(widths[1] + extra) else Modifier.weight(1f))
                    .heightIn(min = 48.dp).padding(horizontal = 3.dp, vertical = verticalInset)
                    .heightIn(min = visualHeight).testTag("action-Suggest"),
                shape = RoundedCornerShape(8.dp), enabled = canSuggest, colors = outlinedColors,
                border = BorderStroke(1.dp, if (canSuggest) colors.primary else colors.onSurface.copy(alpha = .4f)),
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)) { Text("Suggest", style = labelStyle) }
        }
        val newAndMore: @Composable RowScope.(Boolean) -> Unit = { singleRow ->
            Button({ showDialog("new") },
                (if (singleRow) Modifier.width(widths[2] + extra) else Modifier.weight(1f))
                    .heightIn(min = 48.dp).padding(horizontal = 3.dp, vertical = verticalInset)
                    .heightIn(min = visualHeight).testTag("action-New"),
                shape = RoundedCornerShape(8.dp), contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)) {
                Text("New", style = labelStyle)
            }
            Box {
                IconButton(onClick = { expanded = !expanded },
                    modifier = Modifier.size(48.dp).testTag("more-options")
                        .semantics { contentDescription = "More options" }) {
                    Text("\u22ee", color = colors.primary, fontSize = 24.sp)
                }
                DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                    Column(Modifier.width(288.dp).padding(horizontal = 8.dp)) {
                        if (!showSecondary) {
                            SecondaryActions(vm, {
                                expanded = false
                                showDialog(it)
                            }, onAction = { expanded = false })
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        }
                        Row(Modifier.fillMaxWidth()) {
                            TextButton({ expanded = false; showDialog("theme") }, Modifier.weight(1f)) { Text("Theme") }
                            TextButton({ expanded = false; showDialog("about") }, Modifier.weight(1f)) { Text("About") }
                        }
                    }
                }
            }
        }
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Column(Modifier.fillMaxWidth().testTag("main-actions"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    buttons(oneRow)
                    if (oneRow) newAndMore(true)
                }
                if (!oneRow) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    newAndMore(false)
                }
                if (showSecondary) SecondaryActions(vm, showDialog,
                    columnWidths = if (oneRow) widths.map { it + extra } else emptyList(), overflowSpace = oneRow)
            }
        }
    }
}

@Composable
private fun MainActions(vm: ChessViewModel, showDialog: (String) -> Unit, spacious: Boolean = true,
    modifier: Modifier = Modifier, onAction: () -> Unit = {}, gap: Dp = 6.dp) {
        Column(modifier.fillMaxWidth().testTag("main-actions").padding(top = if (spacious) 8.dp else 0.dp,
            bottom = if (spacious) 12.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap)) {
                DialogAction("Undo", { onAction(); vm.undo() }, enabled = vm.state.moves.isNotEmpty() &&
                    !(vm.state.computer && !vm.state.humanWhite && vm.state.moves.size == 1),
                    modifier = Modifier.weight(1f), outlined = true, compact = true)
                DialogAction("Suggest", { onAction(); vm.suggest() }, enabled = vm.busy == null && !vm.computerTurn && !vm.board.finished,
                    modifier = Modifier.weight(1f), outlined = true, compact = true)
                DialogAction("New", { showDialog("new") }, modifier = Modifier.weight(1f)
                    .semantics { contentDescription = "New game" }, compact = true)
            }
            SecondaryActions(vm, showDialog, onAction, gap = gap)
    }
}

@Composable
private fun SecondaryActions(vm: ChessViewModel, showDialog: (String) -> Unit, onAction: () -> Unit = {},
    columnWidths: List<Dp> = emptyList(), overflowSpace: Boolean = false, gap: Dp = 6.dp) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap)) {
        fun column(index: Int) = if (columnWidths.isEmpty()) Modifier.weight(1f) else Modifier.width(columnWidths[index])
        DialogAction("Flip", { onAction(); vm.flip() }, modifier = column(0)
            .semantics { contentDescription = "Flip board" }, outlined = true, compact = true)
        DialogAction("History", { showDialog("history") }, modifier = column(1),
            outlined = true, compact = true)
        DialogAction("Training", { showDialog("training") }, modifier = column(2),
            outlined = true, compact = true)
        if (overflowSpace) Spacer(Modifier.width(48.dp))
    }
}

@Composable
fun BoardArea(vm: ChessViewModel, palette: BoardPalette, modifier: Modifier = Modifier, compact: Boolean = false) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = vm.boardMotion
    val flipMotion = vm.boardFlipMotion
    var flipProgress by remember(flipMotion) { mutableFloatStateOf(if (flipMotion == null) 1f else 0f) }
    val flipping = animationsEnabled && flipMotion != null
    val boardAngle = if (flipping) 180f * (1f - flipProgress) else 0f
    LaunchedEffect(flipMotion, animationsEnabled) {
        val id = flipMotion ?: return@LaunchedEffect
        if (animationsEnabled) animatePieceMovement { flipProgress = it }
        vm.finishBoardFlip(id)
    }
    var animationFrame by remember(motion?.id) { mutableStateOf(motion?.frames?.firstOrNull()) }
    var movement by remember(motion?.id) { mutableFloatStateOf(0f) }
    var boardPixels by remember { mutableStateOf(IntSize.Zero) }
    val activeFrame = animationFrame.takeIf { animationsEnabled && motion != null }
    LaunchedEffect(motion?.id, animationsEnabled) {
        val transition = motion ?: return@LaunchedEffect
        if (animationsEnabled) {
            for (frame in transition.frames) {
                movement = 0f
                animationFrame = frame
                animatePieceMovement { movement = it }
            }
        }
        animationFrame = null
        vm.finishBoardMotion(transition.id)
    }
    DisposableEffect(vm) {
        onDispose {
            vm.boardMotion?.let { vm.finishBoardMotion(it.id) }
            vm.boardFlipMotion?.let { vm.finishBoardFlip(it) }
        }
    }
    val board = remember(vm.state.moves) { vm.board }
    val finished = remember(board) { board.finished }
    val computerTurn = vm.state.computer && (board.sideToMove == Side.WHITE) != vm.state.humanWhite && !finished
    val lastWhite = vm.state.moves.filterIndexed { index, _ -> index % 2 == 0 }.lastOrNull()
    val lastBlack = vm.state.moves.filterIndexed { index, _ -> index % 2 == 1 }.lastOrNull()
    val last = vm.state.moves.lastOrNull()
    val legal = remember(vm.state.moves, vm.selected) { board.legalMoves().filter { it.from == vm.selected }.map { it.to }.toSet() }
    val top = if (vm.state.flipped) Side.WHITE else Side.BLACK
    val fontScale = LocalDensity.current.fontScale
    Column(modifier.testTag("board-area"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!compact) PlayerLabel(top, vm)
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f).testTag("chessboard")
            .background(palette.panel).clipToBounds()
            .graphicsLayer { rotationZ = boardAngle }
            .onSizeChanged { size ->
                if (boardPixels != IntSize.Zero && boardPixels != size) {
                    vm.boardMotion?.let { vm.finishBoardMotion(it.id) }
                    vm.boardFlipMotion?.let { vm.finishBoardFlip(it) }
                }
                boardPixels = size
            }) {
            val cellSize = maxWidth / 8
            val coordinateSize = minOf(14.dp * fontScale, cellSize * .3f)
            val coordinateFont = (coordinateSize.value * .64f / fontScale).sp
            val coordinateLine = (coordinateSize.value / fontScale).sp
            Column(Modifier.fillMaxSize()) {
            for (row in 0..7) {
                Row(Modifier.weight(1f)) {
                    val rank = if (vm.state.flipped) row else 7 - row
                    for (col in 0..7) {
                        val file = if (vm.state.flipped) 7 - col else col
                        val square = Square.squareAt(rank * 8 + file)
                        val name = square.name.lowercase()
                        val piece = board.getPiece(square)
                        val visiblePiece = activeFrame?.pieces?.get(square) ?: piece
                        val movingDestination = activeFrame?.motions?.any { it.to == square } == true
                        val trail = listOfNotNull(last, lastWhite, lastBlack).firstOrNull {
                            it.take(2) == name || it.substring(2, 4) == name
                        }
                        val isWhiteTrail = trail != null && trail == lastWhite
                        val isHint = vm.hint?.let { it.take(2) == name || it.substring(2, 4) == name } == true
                        val checked = board.isKingAttacked && piece.pieceType == PieceType.KING && piece.pieceSide == board.sideToMove
                        val base = when {
                            checked -> Color(0xffce8077)
                            trail != null -> if (isWhiteTrail) palette.whiteTrail else palette.blackTrail
                            (file + rank) % 2 == 0 -> palette.dark
                            else -> palette.light
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().clipToBounds().background(base).testTag("square-$name")
                            .semantics(mergeDescendants = true) {
                                contentDescription = "$name, ${piece.description()}${if (square in legal) ", legal destination" else ""}${if (isHint) ", suggested move" else ""}" +
                                    if (trail != null) ", ${if (isWhiteTrail) "White" else "Black"}'s last move ${trail.take(2)} to ${trail.substring(2, 4)}" else ""
                                selected = vm.selected == square
                                role = Role.Button
                            }
                            .clickable(enabled = !finished && !computerTurn && !flipping) { vm.tap(square) },
                            contentAlignment = Alignment.Center) {
                            if (visiblePiece != Piece.NONE && !movingDestination)
                                PieceDrawing(visiblePiece, Modifier.fillMaxSize(.88f).graphicsLayer { rotationZ = -boardAngle })
                            Canvas(Modifier.fillMaxSize()) {
                                val dark = Color(0xff141817)
                                val coordinateExtent = (coordinateSize + 1.dp).toPx()
                                var markerArea = Path().apply {
                                    addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                                }
                                if (col == 0) markerArea = Path.combine(PathOperation.Difference, markerArea,
                                    Path().apply { addRect(androidx.compose.ui.geometry.Rect(0f, 0f, coordinateExtent, coordinateExtent)) })
                                if (row == 7) markerArea = Path.combine(PathOperation.Difference, markerArea,
                                    Path().apply { addRect(androidx.compose.ui.geometry.Rect(
                                        size.width - coordinateExtent, size.height - coordinateExtent, size.width, size.height)) })
                                clipPath(markerArea) {
                                if (trail?.substring(2, 4) == name && !checked)
                                    drawRect(dark, topLeft = androidx.compose.ui.geometry.Offset(2.dp.toPx(), 2.dp.toPx()),
                                        size = size.copy(width = size.width - 4.dp.toPx(), height = size.height - 4.dp.toPx()),
                                        style = Stroke(1.5.dp.toPx()))
                                if (isHint || vm.selected == square) {
                                    val inset = 3.dp.toPx()
                                    val origin = androidx.compose.ui.geometry.Offset(inset, inset)
                                    val frame = androidx.compose.ui.geometry.Size(
                                        (size.width - 2 * inset).coerceAtLeast(0f),
                                        (size.height - 2 * inset).coerceAtLeast(0f))
                                    drawRect(dark, topLeft = origin, size = frame, style = Stroke(4.5.dp.toPx()))
                                    drawRect(if (vm.selected == square) palette.accent else palette.suggestion,
                                        topLeft = origin, size = frame, style = Stroke(2.5.dp.toPx(),
                                            pathEffect = if (vm.selected == square)
                                                PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 4.dp.toPx())) else null))
                                }
                                if (square in legal && vm.state.legalHints) {
                                    if (piece == Piece.NONE) drawCircle(dark, radius = size.minDimension * .12f)
                                    else drawCircle(dark, radius = size.minDimension * .43f, style = Stroke(2.dp.toPx()))
                                }
                                }
                            }
                            if (col == 0) Box(Modifier.align(Alignment.TopStart).size(coordinateSize)
                                .graphicsLayer { alpha = if (flipping) 0f else 1f }
                                .testTag("rank-${rank + 1}"), contentAlignment = Alignment.Center) {
                                Text("${rank + 1}", color = Color(0xff141817), fontSize = coordinateFont, lineHeight = coordinateLine)
                            }
                            if (row == 7) Box(Modifier.align(Alignment.BottomEnd).size(coordinateSize)
                                .graphicsLayer { alpha = if (flipping) 0f else 1f }
                                .testTag("file-${'a' + file}"), contentAlignment = Alignment.Center) {
                                Text("${'a' + file}", color = Color(0xff141817), fontSize = coordinateFont, lineHeight = coordinateLine)
                            }
                        }
                    }
                }
            }
            }
            if (activeFrame != null) Box(Modifier.matchParentSize()) {
            activeFrame.motions.forEach { path ->
                fun column(square: Square) = if (vm.state.flipped) 7 - square.ordinal % 8 else square.ordinal % 8
                fun row(square: Square) = if (vm.state.flipped) square.ordinal / 8 else 7 - square.ordinal / 8
                Box(Modifier.offset {
                    val cell = boardPixels.width / 8f
                    IntOffset(
                        ((column(path.from) + (column(path.to) - column(path.from)) * movement) * cell).roundToInt(),
                        ((row(path.from) + (row(path.to) - row(path.from)) * movement) * cell).roundToInt())
                }.size(cellSize).testTag("moving-piece-${path.from.name.lowercase()}-${path.to.name.lowercase()}")
                    .clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                    PieceDrawing(path.piece, Modifier.fillMaxSize(.88f))
                }
            }
            }
        }
        if (!compact) {
            PlayerLabel(top.flip(), vm)
            BoardLegend(palette)
        }
    }
}

private suspend fun animatePieceMovement(duration: Long = 480, onProgress: (Float) -> Unit) = suspendCancellableCoroutine<Unit> { continuation ->
    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        this.duration = duration
        interpolator = PathInterpolator(.25f, .7f, .25f, 1f)
        addUpdateListener { onProgress(it.animatedValue as Float) }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (continuation.isActive) continuation.resume(Unit)
            }
        })
    }
    continuation.invokeOnCancellation { animator.cancel() }
    animator.start()
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun BoardLegend(palette: BoardPalette) {
    FlowRow(Modifier.fillMaxWidth().testTag("board-legend"), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Legend(palette.whiteTrail, "White's last move")
        Legend(palette.blackTrail, "Black's last move")
        Legend(palette.suggestion, "Suggested move")
    }
}
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun PlayerLabel(side: Side, vm: ChessViewModel, tight: Boolean = false,
    smallCaptures: Boolean = false, capturesAbove: Boolean = false) {
    val computer = vm.state.computer && (side == Side.WHITE) != vm.state.humanWhite
    val name = if (computer) "Computer" else if (vm.state.computer) "You" else "${side.label()} player"
    val captured = remember(vm.state.moves, side) { vm.board.capturedBy(side) }
    val captureDescription = "${side.label()} captured: ${captured.joinToString { it.description() }}"
    val palette = remember(vm.state.theme) { boardPalette(vm.state.theme) }
    val label: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().heightIn(min = 18.dp).testTag("player-name-${side.name.lowercase()}"),
            verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${side.label()} pieces", style = MaterialTheme.typography.labelMedium)
        }
    }
    val pieces: @Composable () -> Unit = {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val icon = if (smallCaptures) 16.dp else 18.dp
            val gap = if (smallCaptures) 1.dp else 2.dp
            val columns = ((maxWidth + gap) / (icon + gap)).toInt().coerceAtLeast(1)
            val rows = (15 + columns - 1) / columns
            val height = icon * rows + gap * (rows - 1)
            Box(Modifier.fillMaxWidth().height(height)) {
                if (captured.isNotEmpty()) FlowRow(Modifier.fillMaxWidth()
                    .testTag("captured-${side.name.lowercase()}")
                    .semantics(mergeDescendants = true) { contentDescription = captureDescription },
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(gap)) {
                    captured.forEachIndexed { index, piece ->
                        PieceDrawing(piece, Modifier.size(icon)
                            .testTag("captured-${side.name.lowercase()}-$index")
                            .background(palette.light, RoundedCornerShape(3.dp)))
                    }
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (tight) 0.dp else 2.dp)) {
        if (capturesAbove) { pieces(); label() } else { label(); pieces() }
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(11.dp).background(color))
        Text(label, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun PieceDrawing(piece: Piece, modifier: Modifier) {
    val symbols = mapOf(PieceType.KING to "\u265a", PieceType.QUEEN to "\u265b", PieceType.ROOK to "\u265c",
        PieceType.BISHOP to "\u265d", PieceType.KNIGHT to "\u265e", PieceType.PAWN to "\u265f")
    val symbol = symbols[piece.pieceType] ?: return
    Canvas(modifier) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size.minDimension * .92f
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL)
        }
        val y = size.height / 2 - (paint.ascent() + paint.descent()) / 2
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size.minDimension * .035f
        paint.color = if (piece.pieceSide == Side.WHITE) 0xff26312d.toInt() else 0xffd3ddc9.toInt()
        drawContext.canvas.nativeCanvas.drawText(symbol, size.width / 2, y, paint)
        paint.style = Paint.Style.FILL
        paint.color = if (piece.pieceSide == Side.WHITE) 0xfff5f0df.toInt() else 0xff26312d.toInt()
        drawContext.canvas.nativeCanvas.drawText(symbol, size.width / 2, y, paint)
    }
}

@Composable
private fun TrainingTools(vm: ChessViewModel, onSuggest: () -> Unit, onReset: () -> Unit, onSettings: () -> Unit) {
    val board = remember(vm.state.moves) { vm.board }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogAction("Suggest move", onSuggest, outlined = true,
                    enabled = vm.busy == null && !vm.computerTurn && !board.finished,
                    modifier = Modifier.weight(1f).fillMaxHeight())
                DialogAction("Reset to last good move", onReset, outlined = true,
                    enabled = vm.busy == null && !vm.computerTurn && vm.state.moves.isNotEmpty(),
                    modifier = Modifier.weight(1f).fillMaxHeight())
            }
            DialogAction("Suggestion settings", onSettings, outlined = true, enabled = vm.busy == null)
            Text("${vm.state.hints.time} ms · Depth ${vm.state.hints.depth}", style = MaterialTheme.typography.bodySmall)
            if (!vm.state.computer) {
                Text("Reset for")
                DialogChoices("White", "Black", !vm.resetWhite, { vm.resetWhite = !it }, enabled = vm.busy == null)
            }
            Text(vm.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall)
            var help by rememberSaveable { mutableStateOf(false) }
            DialogAction("How reset works", { help = !help }, outlined = true)
            if (help) Text("Checks your moves from latest to earliest for a loss of at least one pawn of Stockfish evaluation. Confirm before later moves are removed. A better move is not necessarily a winning move.",
                style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Show legal moves", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Switch(vm.state.legalHints, vm::toggleLegalHints)
            }
    }
}

@Composable
private fun MoveHistory(vm: ChessViewModel, share: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(vm.board.status())
            val history = remember(vm.state.moves) { sanHistory(vm.state.moves) }
            if (history.isEmpty()) Text("No moves yet")
            else Column {
                history.chunked(2).forEachIndexed { index, pair ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text("${index + 1}.", Modifier.width(36.dp))
                        Text(pair[0], Modifier.weight(1f))
                        Text(pair.getOrElse(1) { "" }, Modifier.weight(1f))
                    }
                }
            }
            DialogAction("Share PGN", share, outlined = true, enabled = history.isNotEmpty())
    }
}

@Composable
fun AppDialog(title: String, onClose: () -> Unit, footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val heightLimit = (maxHeight + minOf(650.dp, maxHeight * .9f)) / 2
            Surface(
                modifier = Modifier.width(minOf(maxWidth * .9f, 600.dp)).heightIn(max = heightLimit)
                    .testTag("dialog-$title"),
                shape = RoundedCornerShape(18.dp), tonalElevation = 4.dp
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        IconButton(onClick = onClose, modifier = Modifier.semantics { contentDescription = "Close $title" }) {
                            Text("\u00d7", fontSize = 28.sp)
                        }
                    }
                    Column(Modifier.weight(1f, fill = false).testTag("dialog-body-$title")
                        .verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                    if (footer != null) Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp)) {
                        footer()
                    }
                }
            }
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, change: (String) -> Unit, enabled: Boolean = true) {
    OutlinedTextField(value, change, label = { Text(label) }, singleLine = true, enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
}

@Composable
private fun DialogAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    outlined: Boolean = false, enabled: Boolean = true, compact: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val actionModifier = (if (compact) modifier.heightIn(min = 48.dp).padding(horizontal = 3.dp, vertical = 6.dp) else modifier)
        .fillMaxWidth().heightIn(min = if (compact) 36.dp else 48.dp).testTag("action-$label")
    val padding = PaddingValues(horizontal = if (compact) 4.dp else 12.dp, vertical = if (compact) 4.dp else 10.dp)
    val shape = if (compact) RoundedCornerShape(8.dp) else ButtonDefaults.shape
    val content: @Composable RowScope.() -> Unit = {
        Text(label, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge)
    }
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides if (compact) 0.dp else 48.dp) {
        if (outlined) OutlinedButton(onClick, actionModifier, enabled = enabled, contentPadding = padding, shape = shape,
            border = BorderStroke(1.dp, if (enabled) scheme.primary else scheme.onSurface.copy(alpha = .4f)),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = scheme.surface, contentColor = scheme.primary,
                disabledContainerColor = scheme.surface, disabledContentColor = scheme.onSurface.copy(alpha = .55f)),
            content = content)
        else Button(onClick, actionModifier, enabled = enabled, contentPadding = padding, shape = shape, content = content)
    }
}

@Composable
private fun DialogChoices(first: String, second: String, secondSelected: Boolean,
    onSelect: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((index, label) in listOf(first, second).withIndex()) {
            FilterChip(selected = secondSelected == (index == 1), onClick = { onSelect(index == 1) },
                enabled = enabled, modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp),
                label = { Text(label, Modifier.fillMaxWidth(), textAlign = TextAlign.Center) })
        }
    }
}

@Composable
private fun NewGameDialog(vm: ChessViewModel, onClose: () -> Unit) {
    var computer by rememberSaveable { mutableStateOf(vm.state.computer) }
    var white by rememberSaveable { mutableStateOf(vm.state.humanWhite) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var skill by rememberSaveable { mutableStateOf("0") }
    var time by rememberSaveable { mutableStateOf(vm.state.engine.time.toString()) }
    var elo by rememberSaveable { mutableStateOf(vm.state.engine.elo.toString()) }
    var limited by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AppDialog("Start a new game", onClose) {
        Text("Starting a new game replaces your current board.")
        DialogChoices("Computer", "Local", !computer, { computer = !it })
        if (computer) {
            Text("Your pieces")
            DialogChoices("White", "Black", !white, { white = !it })
            Text("Difficulty")
            Text("Skill level: ${skill.toIntOrNull() ?: 0}")
            Slider(value = skill.toFloatOrNull()?.coerceIn(0f, 20f) ?: 0f, valueRange = 0f..20f, steps = 19,
                enabled = !advanced || !limited, onValueChange = { skill = it.roundToInt().toString() },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Computer skill level" })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("0 · Lowest", style = MaterialTheme.typography.bodySmall)
                Text("20 · Full strength", style = MaterialTheme.typography.bodySmall)
            }
            DialogChoices("Default", "Advanced", advanced, {
                advanced = it
                if (!it) { skill = "0"; limited = false }
            })
            if (advanced) {
                NumberField("Skill Level (0 to 20)", skill, { skill = it }, !limited)
                NumberField("Search time (100 to 5000 ms)", time, { time = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(limited, { limited = it }, modifier = Modifier.semantics {
                        contentDescription = "Use Elo instead of skill level"
                    })
                    Text("Use Elo instead of skill level")
                }
                NumberField("UCI_Elo (1320 to 3190)", elo, { elo = it }, limited)
                Text("Elo limiting overrides Skill Level. Rating targets are approximate. Search time is not a rating.")
            } else Text("Uses native Stockfish Skill Level with 600 ms per move. Level 0 can still be challenging. Levels are not guaranteed Elo ratings.")
        } else Text("Both players share this device. Online multiplayer is not included.")
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        DialogAction("Start game", onClick = {
            val settings = if (!computer) vm.state.engine else if (!advanced) EngineSettings(skill = skill.toInt()) else {
                val parsedTime = time.toIntOrNull()
                val parsedSkill = if (limited) vm.state.engine.skill else skill.toIntOrNull()
                val parsedElo = if (limited) elo.toIntOrNull() else vm.state.engine.elo
                if (parsedTime == null || parsedTime !in 100..5000 || parsedSkill == null || parsedSkill !in 0..20 ||
                    parsedElo == null || parsedElo !in 1320..3190) {
                    error = "Use whole numbers within the stated ranges."
                    return@DialogAction
                }
                EngineSettings(parsedSkill, limited, parsedElo, parsedTime)
            }
            vm.newGame(computer, white, settings)
            onClose()
        })
    }
}

@Composable
private fun HintDialog(vm: ChessViewModel, onClose: () -> Unit) {
    var advanced by rememberSaveable { mutableStateOf(vm.state.hints != HintSettings()) }
    var time by rememberSaveable { mutableStateOf(vm.state.hints.time.toString()) }
    var depth by rememberSaveable { mutableStateOf(vm.state.hints.depth.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    AppDialog("Suggestion settings", onClose) {
        Text("Applies only to Suggest move. Opponent settings and mistake rewinds are unchanged.")
        DialogChoices("Default", "Advanced", advanced, { advanced = it })
        if (advanced) {
            NumberField("Search time (100 to 5000 ms)", time, { time = it })
            NumberField("Depth limit (1 to 64 plies)", depth, { depth = it })
        } else Text("600 ms, depth 20.")
        Text("A ply is one player's move. Search stops at whichever limit is reached first. Lower limits return sooner but may miss tactics. Engine startup adds to the wait time.")
        Text("Suggestions always use full-strength Stockfish, with no Elo limiter.")
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        DialogAction("Apply settings", onClick = {
            val settings = if (!advanced) HintSettings() else {
                val t = time.toIntOrNull()
                val d = depth.toIntOrNull()
                if (t == null || t !in 100..5000 || d == null || d !in 1..64) {
                    error = "Use whole numbers within the stated ranges."
                    return@DialogAction
                }
                HintSettings(t, d)
            }
            vm.setHints(settings)
            onClose()
        })
    }
}

@Composable
private fun ThemeDialog(vm: ChessViewModel, onClose: () -> Unit) {
    val presets = listOf("Green" to "#c5e99a", "Blue" to "#a2c7eb", "Purple" to "#c7a2eb",
        "Rose" to "#eba2bb", "Amber" to "#ebcda2", "Teal" to "#a2ebeb")
    val parsed = android.graphics.Color.parseColor(vm.state.theme)
    var customExpanded by rememberSaveable { mutableStateOf(false) }
    AppDialog("Color theme", onClose, footer = {
        Text("Saved on this device · Colors adjust for contrast",
            Modifier.testTag("theme-footer"), style = MaterialTheme.typography.bodySmall)
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (name, hex) ->
                        OutlinedButton(onClick = { vm.setTheme(hex) }, contentPadding = PaddingValues(4.dp),
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)) {
                            Column(Modifier.fillMaxWidth().testTag("theme-content-$name"),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(18.dp).background(Color(android.graphics.Color.parseColor(hex)), RoundedCornerShape(12.dp)))
                                Text(name, Modifier.fillMaxWidth(), fontSize = 11.sp, lineHeight = 14.sp, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
            OutlinedButton(onClick = { customExpanded = !customExpanded },
                modifier = Modifier.fillMaxWidth().semantics {
                    stateDescription = if (customExpanded) "Expanded" else "Collapsed"
                }) {
                Text("Custom RGB", Modifier.weight(1f))
                Text(if (customExpanded) "\u25b4" else "\u25be", Modifier.clearAndSetSemantics { })
            }
            if (customExpanded) {
                Text(vm.state.theme.uppercase(Locale.ROOT), style = MaterialTheme.typography.bodySmall)
                val channels = listOf(android.graphics.Color.red(parsed), android.graphics.Color.green(parsed), android.graphics.Color.blue(parsed))
                listOf("Red", "Green", "Blue").forEachIndexed { index, label ->
                    Text("$label: ${channels[index]}", style = MaterialTheme.typography.bodySmall)
                    Slider(value = channels[index].toFloat(), valueRange = 0f..255f, steps = 254,
                        onValueChange = { value ->
                            val next = channels.toMutableList()
                            next[index] = value.toInt()
                            vm.setTheme("#%02x%02x%02x".format(next[0], next[1], next[2]))
                        }, modifier = Modifier.semantics { contentDescription = "$label color" })
                }
            }
        }
    }
}
