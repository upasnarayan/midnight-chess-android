package io.github.upasnarayan.midnightchess

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class NativeStockfish {
    external fun search(directory: String, history: String, skill: Int, limitStrength: Boolean, elo: Int, time: Int, depth: Int): String
    companion object { init { System.loadLibrary("midnight_stockfish") } }
}

class Stockfish(private val context: Context) {
    private val lock = Mutex()
    private val native by lazy { NativeStockfish() }
    private var prepared = false

    suspend fun search(moves: List<String>, settings: EngineSettings, depth: Int = 0): SearchResult = lock.withLock {
        settings.validated()
        require(depth in 0..64)
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            val name = "nn-1a298aa575a0.nnue"
            val directory = File(context.filesDir, "stockfish")
            check(directory.isDirectory || directory.mkdirs()) { "Unable to prepare Stockfish storage." }
            val file = File(directory, name)
            if (!prepared) {
                val temporary = File(directory, "$name.tmp")
                context.assets.open(name).use { source -> temporary.outputStream().use { source.copyTo(it) } }
                val digest = MessageDigest.getInstance("SHA-256")
                temporary.inputStream().use { stream ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                check(digest.digest().joinToString("") { "%02x".format(it) }.startsWith("1a298aa575a0")) {
                    "Bundled Stockfish network failed verification."
                }
                check(temporary.renameTo(file)) { "Unable to install the bundled Stockfish network." }
                prepared = true
            }
            currentCoroutineContext().ensureActive()
            val result = native.search(directory.absolutePath, moves.joinToString(" "), settings.skill,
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

