package com.readinghisword.app.ui.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import com.readinghisword.app.R
import java.io.File

/**
 * Hands the notes the reader picked to another app (an AI chat, email, a document) through Android's share sheet
 * or the clipboard. The app itself sends nothing anywhere: the reader chooses where the text goes.
 */
object ShareNotes {
    /** Android passes at most about 1 MB between apps, shared by everything in flight; longer text goes as a file. */
    const val MAX_TEXT = 100_000

    fun intent(context: Context, text: String): Intent {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.site_my_notes))
        if (text.length <= MAX_TEXT) return send.putExtra(Intent.EXTRA_TEXT, text)
        // One file, replaced each time; .txt because more apps accept it than .md.
        val file = File(File(context.cacheDir, "shared-notes").apply { mkdirs() }, "readinghisword-notes.txt")
        file.writeText(text)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.shared", file)
        return send.putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri(null, uri) }   // carries the permission through the chooser
    }

    fun share(context: Context, text: String) = context.startActivity(Intent.createChooser(intent(context, text), null))

    fun copy(context: Context, text: String) {
        if (text.length > MAX_TEXT) {
            Toast.makeText(context, R.string.share_notes_too_long, Toast.LENGTH_LONG).show()
            return
        }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("notes", text))
        // Android 13 and later show their own confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
    }
}
