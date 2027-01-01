package io.github.upasnarayan.midnightchess

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import com.github.bhlangonijr.chesslib.move.Move
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ChessViewModel @JvmOverloads constructor(
    application: Application,
    private val restoreSavedState: (suspend () -> SavedState)? = null
) : AndroidViewModel(application) {
    var state by mutableStateOf(SavedState()); private set
    var loaded by mutableStateOf(false); private set
    var selected by mutableStateOf<Square?>(null); private set
    var promotion by mutableStateOf<List<Move>>(emptyList()); private set
    var hint by mutableStateOf<String?>(null); private set
    var mistake by mutableStateOf<Mistake?>(null); private set
    var resetOutcome by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf<String?>(null); private set
    var message by mutableStateOf("Select Suggest move for a Stockfish recommendation."); private set
    var error by mutableStateOf<String?>(null); private set
    var resetWhite by mutableStateOf(true)
    var boardMotion by mutableStateOf<BoardMotion?>(null); private set
    var boardFlipMotion by mutableStateOf<Long?>(null); private set
    private var motionId = 0L
    private val engine = Stockfish(application)
    private val preferences by lazy { application.getSharedPreferences("midnight-chess", 0) }
    private val saves = Channel<SavedState>(Channel.UNLIMITED)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var task: Job? = null
    private var generation = 0
    private class Position(val moves: List<String>) {
        val board: Board = replay(moves)
        val finished: Boolean by lazy { board.finished }
    }
    @Volatile private var replayed: Position? = null
    // Histories are replaced, never edited in place, so list identity tells whether the replay is current.
    private val position: Position get() {
        val moves = state.moves
        return replayed?.takeIf { it.moves === moves } ?: Position(moves).also { replayed = it }
    }
    // Shared by all readers until the history changes, so callers must not mutate it.
    val board: Board get() = position.board
    val finished: Boolean get() = position.finished
    val computerTurn: Boolean get() = state.computer && (state.moves.size % 2 == 0) != state.humanWhite && !finished

    init {
        viewModelScope.launch {
            try {
                state = withContext(Dispatchers.IO) {
                    restoreSavedState?.invoke() ?: preferences.getString("state", null)
                        ?.let { json.decodeFromString<SavedState>(it).validated() } ?: SavedState()
                }
            } catch (failure: Exception) {
                Log.e("MidnightChess", "Saved game restore failed", failure)
                error = "Saved game could not be loaded. A new game is shown. Playing or changing settings will replace the old save."
            }
            loaded = true
            scheduleComputer()
        }
        viewModelScope.launch {
            for (snapshot in saves) {
                try {
                    withContext(Dispatchers.IO) {
                        check(preferences.edit().putString("state", json.encodeToString(snapshot)).commit()) { "Storage write failed." }
                    }
                } catch (failure: Exception) {
                    Log.e("MidnightChess", "Save failed", failure)
                    error = "Unable to save. Keep the app open to retain this game."
                }
            }
        }
    }
    private fun save() { check(saves.trySend(state).isSuccess) { "Save queue is unavailable." } }
    fun dismissError() { error = null }
    fun reportSharingError(failure: Exception) {
        Log.e("MidnightChess", "PGN sharing failed", failure)
        error = "Unable to share the PGN. ${failure.message ?: "Please retry."}"
    }
    fun finishBoardMotion(id: Long) {
        if (boardMotion?.id == id) boardMotion = null
    }
    fun finishBoardFlip(id: Long) {
        if (boardFlipMotion == id) boardFlipMotion = null
    }
    private fun animateMove(previous: List<String>) {
        boardFlipMotion = null
        boardMotion = BoardMotion(++motionId, moveFrames(previous, state.moves))
    }
    private fun invalidateSearch() {
        generation++
        task?.cancel()
        task = null
        busy = null
        hint = null
        mistake = null
        resetOutcome = null
    }
    fun cancel() { invalidateSearch(); message = "Search cancelled. Your game has not changed." }
    fun newGame(computer: Boolean, white: Boolean, settings: EngineSettings) {
        invalidateSearch()
        boardMotion = null
        boardFlipMotion = null
        message = "Select Suggest move for a Stockfish recommendation."
        promotion = emptyList()
        selected = null
        state = state.copy(computer = computer, humanWhite = white, flipped = computer && !white,
            moves = emptyList(), engine = settings.validated())
        error = null
        save()
        scheduleComputer()
    }
    fun setTheme(hex: String) {
        require(Regex("#[0-9a-fA-F]{6}").matches(hex))
        state = state.copy(theme = hex)
        save()
    }
    fun setHints(settings: HintSettings) { state = state.copy(hints = settings.validated()); save() }
    fun flip() {
        boardMotion = null
        boardFlipMotion = ++motionId
        state = state.copy(flipped = !state.flipped)
        save()
    }
    fun toggleLegalHints(value: Boolean) { state = state.copy(legalHints = value); save() }
    fun undo() {
        if (state.moves.isEmpty()) return
        invalidateSearch()
        message = "Move undone."
        promotion = emptyList()
        selected = null
        val previous = state.moves
        var moves = previous.dropLast(1)
        if (state.computer && moves.isNotEmpty() && (moves.size % 2 == 0) != state.humanWhite) moves = moves.dropLast(1)
        state = state.copy(moves = moves)
        animateMove(previous)
        save()
        scheduleComputer()
    }
    fun tap(square: Square) {
        val board = board
        if (!loaded || finished || computerTurn || promotion.isNotEmpty()) return
        boardMotion = null
        val moves = board.legalMoves().filter { it.from == selected && it.to == square }
        if (moves.size > 1) { invalidateSearch(); promotion = moves; return }
        if (moves.size == 1) { play(moves.single()); return }
        selected = if (square == selected) null else
            square.takeIf { board.getPiece(it) != Piece.NONE && board.getPiece(it).pieceSide == board.sideToMove }
    }
    fun cancelPromotion() { promotion = emptyList(); selected = null }
    fun promote(move: Move) { if (promotion.contains(move)) { promotion = emptyList(); play(move) } }
    private fun play(move: Move) {
        check(board.legalMoves().contains(move)) { "Illegal move." }
        invalidateSearch()
        message = "Select Suggest move for a Stockfish recommendation."
        val previous = state.moves
        state = state.copy(moves = previous + move.uci())
        animateMove(previous)
        selected = null
        error = null
        save()
        scheduleComputer()
    }
    private fun runSearch(label: String, action: suspend (Int) -> Unit) {
        invalidateSearch()
        message = label
        val token = generation
        busy = label
        task = viewModelScope.launch {
            try {
                if (!engine.isPrepared) {
                    busy = "Loading engine"
                    message = "Loading the bundled chess engine. No internet connection is needed."
                    engine.prepare()
                    currentCoroutineContext().ensureActive()
                    busy = label
                    message = label
                }
                action(token)
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                Log.e("MidnightChess", "Stockfish task failed", failure)
                if (token == generation) error = "${failure.message ?: "Stockfish failed."} Your game has not changed. You can retry."
            } finally { if (token == generation) busy = null }
        }
    }
    fun scheduleComputer() {
        if (!loaded || !computerTurn || busy != null) return
        val moves = state.moves
        val settings = state.engine
        runSearch("Computer is thinking") { token ->
            val result = engine.search(moves, settings)
            currentCoroutineContext().ensureActive()
            snapshotFlow { boardMotion == null && boardFlipMotion == null }.first { it }
            currentCoroutineContext().ensureActive()
            if (token == generation && moves == state.moves) {
                val move = board.legalMoves().find { it.uci() == result.move } ?: error("Stockfish returned an illegal move.")
                state = state.copy(moves = moves + move.uci())
                animateMove(moves)
                message = "Computer played ${sanHistory(state.moves).last()}."
                save()
            }
        }
    }
    fun suggest() {
        if (busy != null || finished || computerTurn) return
        val moves = state.moves
        val settings = state.hints
        runSearch("Finding a move") { token ->
            val result = engine.search(moves, EngineSettings(20, false, 1320, settings.time), settings.depth)
            if (token == generation && moves == state.moves) {
                check(board.legalMoves().any { it.uci() == result.move }) { "Stockfish returned an illegal suggestion." }
                hint = result.move
                message = "Suggested move: ${sanHistory(moves + result.move).last()}. Search depth ${result.depth}. Play it or choose another."
            }
        }
    }
    fun findMistake() {
        if (busy != null || state.moves.isEmpty() || computerTurn) return
        val moves = state.moves
        val learner = if (if (state.computer) state.humanWhite else resetWhite) Side.WHITE else Side.BLACK
        runSearch("Checking moves") { token ->
            val sans = sanHistory(moves)
            for (index in moves.indices.reversed()) {
                currentCoroutineContext().ensureActive()
                if ((index % 2 == 0) != (learner == Side.WHITE)) continue
                message = "Checking ${moveLabel(index, sans[index])}."
                val before = engine.search(moves.take(index), EngineSettings(20, false, 1320, 300), 18)
                if (before.move == moves[index]) continue
                val afterBoard = replay(moves.take(index + 1))
                val beforeScore = before.score
                val afterScore = when {
                    afterBoard.isMated -> Evaluation(if (afterBoard.sideToMove == learner) -100000 else 100000)
                    afterBoard.drawn -> Evaluation(0)
                    else -> engine.search(moves.take(index + 1), EngineSettings(20, false, 1320, 300), 18)
                        .score.forSide(afterBoard.sideToMove, learner)
                }
                if (significantLoss(beforeScore, afterScore)) {
                    if (token == generation && moves == state.moves)
                        mistake = Mistake(index, sans[index], before.move, sanHistory(moves.take(index) + before.move).last())
                    return@runSearch
                }
            }
            if (token == generation && moves == state.moves) {
                message = "No significant mistake found at this search depth. Your game has not changed."
                resetOutcome = message
            }
        }
    }
    fun dismissResetOutcome() { resetOutcome = null }
    fun dismissMistake() { mistake = null; message = "Reset cancelled. Your game has not changed." }
    fun confirmReset() {
        val reset = mistake ?: return
        invalidateSearch()
        boardMotion = null
        boardFlipMotion = null
        state = state.copy(moves = state.moves.take(reset.index))
        hint = reset.suggested
        selected = null
        message = "Position reset. Suggested move: ${reset.san}."
        save()
    }
    fun pgn(): String {
        val result = if (board.isMated) { if (board.sideToMove == Side.WHITE) "0-1" else "1-0" } else if (board.drawn) "1/2-1/2" else "*"
        val white = if (state.computer && !state.humanWhite) "Stockfish Lite" else "White player"
        val black = if (state.computer && state.humanWhite) "Stockfish Lite" else "Black player"
        val text = sanHistory(state.moves).mapIndexed { index, san -> if (index % 2 == 0) "${index / 2 + 1}. $san" else san }.joinToString(" ")
        return "[Event \"Midnight Chess\"]\n[White \"$white\"]\n[Black \"$black\"]\n[Result \"$result\"]\n\n$text $result\n"
    }
}
