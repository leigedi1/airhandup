package app.airhand.android.ui.phone

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// 封面和图标有不同的尺寸限制。独立缓存，避免浏览应用列表时挤掉封面。
private class ImageCache(maxBytes: Int, val maxEdge: Int) : LruCache<String, Bitmap>(maxBytes) {
    override fun sizeOf(key: String, value: Bitmap) = key.length * 2 + value.allocationByteCount

    fun decode(source: String): Bitmap? {
        get(source)?.let { return it }
        val bytes = try {
            Base64.decode(source.substringAfter(','), Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth !in 1..maxEdge || options.outHeight !in 1..maxEdge) return null
        options.inJustDecodeBounds = false
        if (maxOf(options.outWidth, options.outHeight) > 1280) options.inSampleSize = 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.also { put(source, it) }
    }
}

private val covers = ImageCache(12 * 1024 * 1024, 2048)
private val icons = ImageCache(4 * 1024 * 1024, 128)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val imageDispatcher = Dispatchers.Default.limitedParallelism(2)

@Composable
internal fun rememberWallpaperBitmap(dataUrl: String?) = rememberImage(dataUrl, covers)

@Composable
internal fun rememberAppIcon(icon: String?) = rememberImage(icon, icons)

@Composable
private fun rememberImage(source: String?, cache: ImageCache): ImageBitmap? {
    if (source.isNullOrEmpty()) return null
    var image by remember(source, cache) { mutableStateOf(cache.get(source)?.asImageBitmap()) }
    if (image == null) {
        LaunchedEffect(source, cache) {
            image = withContext(imageDispatcher) { cache.decode(source)?.asImageBitmap() }
        }
    }
    return image
}
