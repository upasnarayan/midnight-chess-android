package io.github.upasnarayan.midnightchess

import android.content.Context
import android.util.Log
import java.io.File
import java.security.MessageDigest
import java.security.DigestInputStream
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
    companion object { private val lock = Mutex() }
    private val native by lazy { NativeStockfish() }
    @Volatile private var prepared = false
    val isPrepared: Boolean get() = prepared
    private val directory get() = File(context.filesDir, "stockfish")

    suspend fun prepare() = lock.withLock {
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            prepareNetwork()
        }
    }

    private fun prepareNetwork() {
        if (prepared) return
        val name = "nn-1a298aa575a0.nnue"
        check(directory.isDirectory || directory.mkdirs()) { "Unable to prepare Stockfish storage." }
        val file = File(directory, name)
        if (file.isFile) {
            val digest = MessageDigest.getInstance("SHA-256")
            DigestInputStream(file.inputStream(), digest).use { stream ->
                val buffer = ByteArray(65536)
                while (stream.read(buffer) != -1) { /* Verify the persisted copy before using it. */ }
            }
            if (digest.matchesNetwork()) {
                prepared = true
                return
            }
            Log.w("MidnightChess", "Cached Stockfish network failed verification; restoring bundled data.")
        }
        val temporary = File(directory, "$name.tmp")
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(context.assets.open(name), digest).use { source ->
            temporary.outputStream().use { source.copyTo(it, 65536) }
        }
        check(digest.matchesNetwork()) { "Bundled Stockfish network failed verification." }
        check(temporary.renameTo(file)) { "Unable to install the bundled Stockfish network." }
        prepared = true
    }

    private fun MessageDigest.matchesNetwork() =
        digest().joinToString("") { "%02x".format(it) }.startsWith("1a298aa575a0")

    suspend fun search(moves: List<String>, settings: EngineSettings, depth: Int = 0): SearchResult = lock.withLock {
        settings.validated()
        require(depth in 0..64)
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            prepareNetwork()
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

