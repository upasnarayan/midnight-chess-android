package io.github.upasnarayan.midnightchess

import android.content.Context
import android.util.Log
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class NativeStockfish {
    external fun search(history: String, skill: Int, limitStrength: Boolean, elo: Int, time: Int, depth: Int): String
    companion object { init { System.loadLibrary("midnight_stockfish") } }
}

class Stockfish(private val context: Context) {
    companion object { private val lock = Mutex() }
    private val native by lazy { NativeStockfish() }
    @Volatile private var prepared = false
    val isPrepared: Boolean get() = prepared

    suspend fun prepare() = lock.withLock {
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            prepareLibrary()
        }
    }

    private fun prepareLibrary() {
        if (prepared) return
        native // Loads the library containing the embedded Lite model.
        for (name in listOf("nn-1a298aa575a0.nnue", "nn-1a298aa575a0.nnue.tmp")) {
            val legacy = File(context.filesDir, "stockfish/$name")
            if (legacy.exists() && !legacy.delete()) {
                Log.w("MidnightChess", "Unable to remove the obsolete full-size engine file: $name")
            }
        }
        prepared = true
    }

    suspend fun search(moves: List<String>, settings: EngineSettings, depth: Int = 0): SearchResult = lock.withLock {
        settings.validated()
        require(depth in 0..64)
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            prepareLibrary()
            currentCoroutineContext().ensureActive()
            val result = native.search(moves.joinToString(" "), settings.skill,
                settings.limitStrength, settings.elo, settings.time, depth).lines()
            check(result.size == 3 && Regex("[a-h][1-8][a-h][1-8][qrbn]?").matches(result[0])) {
                "Stockfish returned an invalid response."
            }
            val score = result[1].split(' ')
            check(score.size == 2 && score[0] in listOf("cp", "mate")) { "Stockfish returned an invalid score." }
            SearchResult(result[0], Evaluation(score[1].toInt(), score[0] == "mate"), result[2].toInt())
        }
    }
}

