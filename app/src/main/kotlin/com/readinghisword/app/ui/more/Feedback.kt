package com.readinghisword.app.ui.more

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import com.readinghisword.app.BuildConfig
import com.readinghisword.app.R
import com.readinghisword.app.ui.Languages

/**
 * "Send feedback": opens the reader's own email app with a message to [ADDRESS]. The app sends nothing itself.
 * Below the reader's message it fills in anonymous build details (app version, Android version, phone model,
 * app language), which the reader can read and delete before pressing Send. No account, id or reader data.
 */
object Feedback {
    const val ADDRESS = "play@readinghisword.com"

    fun details(context: Context): String = listOf(
        "App: Reading His Word ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        "Device: ${listOf(Build.MANUFACTURER, Build.MODEL).filter { it.isNotBlank() }.distinct().joinToString(" ")}",
        "App language: ${Languages.current(context).code}",
    ).joinToString("\n")

    fun intent(context: Context): Intent {
        val subject = context.getString(R.string.feedback_subject, BuildConfig.VERSION_NAME)
        val body = "\n\n\n" + context.getString(R.string.feedback_details_heading) + "\n" + details(context)
        val uri = Uri.parse("mailto:$ADDRESS?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")
        return Intent(Intent.ACTION_SENDTO, uri)
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(ADDRESS))
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, body)
    }

    fun open(context: Context) {
        try {
            context.startActivity(intent(context))
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(context, context.getString(R.string.feedback_no_email, ADDRESS), Toast.LENGTH_LONG).show()
        }
    }
}
