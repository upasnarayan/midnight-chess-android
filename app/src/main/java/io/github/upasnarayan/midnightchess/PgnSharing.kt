package io.github.upasnarayan.midnightchess

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun pgnShareIntent(context: Context, pgn: String): Intent = withContext(Dispatchers.IO) {
    val directory = File(context.cacheDir, "shared-games")
    if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Unable to prepare the PGN file.")
    val file = File(directory, "midnight-chess.pgn").apply { writeText(pgn) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    Intent(Intent.ACTION_SEND).apply {
        type = "application/x-chess-pgn"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, pgn)
        clipData = ClipData.newUri(context.contentResolver, "Midnight Chess PGN", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
