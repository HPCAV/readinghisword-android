package com.readinghisword.app.ui

import android.content.Context
import com.readinghisword.core.content.ContentEvents
import com.readinghisword.core.content.PackFile
import com.readinghisword.core.content.packVersion
import com.readinghisword.core.content.sha256Hex
import java.io.File

/**
 * Puts a pack on the device as the content engine leaves an installed one (filesDir/content/<id>/ with its
 * files and, last, pack.json in the feed's list format), as if it had been downloaded.
 */
fun installTestPack(context: Context, id: String, base: String, files: Map<String, String>) {
    val dir = File(context.filesDir, "content/$id").apply { mkdirs() }
    val list = files.map { (p, text) ->
        val f = File(dir, p).apply { parentFile?.mkdirs(); writeText(text) }
        PackFile(p, f.length(), sha256Hex(f))
    }.sortedBy { it.p }
    val json = list.joinToString(",", "[", "]") { """{"p":"${it.p}","b":${it.b},"h":"${it.h}"}""" }
    File(dir, "pack.json").writeText("""{"id":"$id","version":"${packVersion(list, base)}","base":"$base","files":$json}""")
    ContentEvents.packChanged(id)
}
