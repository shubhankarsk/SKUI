package com.example.glasslauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pictures that stand on Home as widgets. SKUI keeps a small copy of each, so that nothing has to be asked for again and the original can be moved or deleted. */
internal object PhotoPicks {
    /** Asks the owner for a picture, set by the screen that can. */
    var pick: (((Uri) -> Unit) -> Unit)? = null

    /** Opens the sheet for the widget of that id. */
    var edit: ((String) -> Unit)? = null

    private val shown = ConcurrentHashMap<String, ImageBitmap>()

    private fun folder(context: Context) = File(context.filesDir, "widget_photos").apply { mkdirs() }

    /** Lets the owner choose, and tells [done] the name under which the copy is kept. */
    fun choose(context: Context, done: (String) -> Unit) {
        val app = context.applicationContext
        pick?.invoke { uri ->
            thread {
                val name = runCatching { keep(app, uri) }.getOrNull()
                Handler(Looper.getMainLooper()).post { if (name != null) done(name) }
            }
        }
    }

    private fun keep(context: Context, from: Uri): String? {
        if (Stored.full(context)) return null
        val picture = read(context, from) ?: return null
        val name = "p${System.currentTimeMillis()}.jpg"
        File(folder(context), name).outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return name
    }

    /** At most [MOST] points on its longer side. */
    private fun read(context: Context, from: Uri): Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, from)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > MOST) decoder.setTargetSize((info.size.width * MOST / longest).coerceAtLeast(1), (info.size.height * MOST / longest).coerceAtLeast(1))
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(from)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / MOST).coerceAtLeast(1) }
        context.contentResolver.openInputStream(from)!!.use { BitmapFactory.decodeStream(it, null, options) }
    }

    fun last(name: String): ImageBitmap? = shown[name]

    /** Not for the main thread. */
    fun open(context: Context, name: String): ImageBitmap? = shown[name] ?: runCatching {
        // Only the name of a file in there, and never a way out of it.
        if (!Regex("p\\d+\\.jpg").matches(name)) return null
        BitmapFactory.decodeFile(File(folder(context), name).path)?.onChip()?.asImageBitmap()
    }.getOrNull()?.also { shown[name] = it }

    /** Deletes the copies that stand in none of [texts], the layouts of Home. */
    fun tidy(context: Context, texts: List<String>) {
        folder(context).listFiles().orEmpty().filter { file -> System.currentTimeMillis() - file.lastModified() > 86_400_000L && texts.none { file.name in it } }.forEach {
            shown.remove(it.name)
            it.delete()
        }
    }

    private const val MOST = 1080
}

/** The widget itself: nothing but the picture, out to its edges. */
@Composable
internal fun BoxScope.PhotoFace(entry: Entry.Widget, enabled: Boolean) {
    val context = LocalContext.current
    val name = entry.set
    val picture by produceState(PhotoPicks.last(name), name) { value = if (name.isEmpty()) null else withContext(Dispatchers.IO) { PhotoPicks.open(context, name) } }
    val art = picture
    if (art != null) {
        Image(art, "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = coverFilter())
        return
    }
    Column(
        Modifier.align(Alignment.Center).clickable(enabled = enabled) { PhotoPicks.edit?.invoke(entry.id) }.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(Signs.Wallpaper, null, Modifier.size(pt(28f)), Color.White.copy(alpha = 0.8f))
        Text("Choose a Photo", color = Color.White, fontSize = ptText(13f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** Edit Widget, for a picture. */
@Composable
internal fun PhotoChoice(chosen: String, onChange: (String) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            if (chosen.isEmpty()) "Choose a Photo" else "Choose Another Photo", color = Color(0xFF0A84FF), fontSize = ptText(17f), fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable { PhotoPicks.choose(context, onChange) }.padding(vertical = 8.dp)
        )
        Text("SKUI keeps a small copy on this phone. It needs no access to your other photos.", color = Color.White.copy(alpha = 0.62f), fontSize = ptText(13f), lineHeight = ptText(17f))
    }
}
