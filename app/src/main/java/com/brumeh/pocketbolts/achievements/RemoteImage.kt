package com.brumeh.pocketbolts.achievements

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

/** A game icon or badge from RetroAchievements' media server, kept on disk after the first load. */
@Composable
fun RemoteImage(url: String, modifier: Modifier) {
    val dir = File(LocalContext.current.cacheDir, "ra-images")
    val image by produceState<ImageBitmap?>(null, url) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(dir, url.substringAfter("://").replace('/', '_'))
                if (!file.exists()) {
                    dir.mkdirs()
                    URL(url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                }
                BitmapFactory.decodeFile(file.path)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val shaped = modifier.clip(MaterialTheme.shapes.small)
    image?.let { Image(it, contentDescription = null, modifier = shaped) }
        ?: Box(shaped.background(MaterialTheme.colorScheme.surfaceVariant))
}
