package lemon.mtl.ui.components

import lemon.mtl.domain.literalText
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lemon.mtl.model.FontCatalog
import lemon.mtl.model.FontLibrary
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/** Decoded previews, keyed by font id; the images are ~800x96 and small. */
private val previews = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

/**
 * The dataset's preview of a library face, fetched and decoded once. It is the
 * face's own name drawn in that face, so the list can show a font without
 * downloading the font itself.
 */
@Composable
fun rememberFontPreview(id: String): ImageBitmap? {
    if (!FontLibrary.isLibrary(id)) return null
    val context = LocalContext.current
    var bitmap by remember(id) { mutableStateOf(previews.get(id)) }
    LaunchedEffect(id) {
        if (bitmap != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            val file = FontLibrary.preview(context, id) ?: return@withContext null
            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
        }
        if (loaded != null) {
            previews.put(id, loaded)
            bitmap = loaded
        }
    }
    return bitmap
}

/**
 * A font's name in its own letters.
 *
 * A library face shows its preview — already rendered in the face by the
 * dataset — on a light chip, because those images are transparent with
 * near-black ink and would vanish on a dark theme. A downloaded face or an
 * imported file is drawn as text in the face itself.
 */
@Composable
fun FontName(
    id: String,
    modifier: Modifier = Modifier,
    height: Dp = 22.dp,
    style: TextStyle = LemonType.body,
    color: Color = LocalLemon.current.foreground,
) {
    val preview = rememberFontPreview(id)
    if (preview != null) {
        Box(
            modifier
                .clip(RoundedCornerShape(4.dp))
                .background(PreviewPaper)
                .padding(horizontal = 5.dp, vertical = 2.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Image(
                bitmap = preview,
                contentDescription = FontCatalog.label(id),
                modifier = Modifier.height(height),
                contentScale = ContentScale.Fit,
            )
        }
        return
    }
    Text(
        literalText(FontCatalog.label(id)),
        style = style,
        fontFamily = rememberFontFamily(id),
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** The chip the transparent previews sit on, the same in both themes. */
private val PreviewPaper = Color(0xFFF7F4EE)
