
package com.workineh.zippeek.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.workineh.zippeek.core.zip.ZipItem
import java.text.DateFormat
import java.util.Date

private val DefaultHeader = Brush.linearGradient(
    listOf(
        Color(0xFF6D3BFF),
        Color(0xFF9B5CFF),
        Color(0xFF18B7E8)
    )
)

private val HeaderBrush = staticCompositionLocalOf { DefaultHeader }

private fun header(colors: List<Color>): Brush {
    return Brush.linearGradient(colors)
}

@Composable
fun ZipPeekTheme(
    mode: String,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()

    val (scheme, banner) = when (mode) {
        "ocean_blue" -> lightColorScheme(
            primary = Color(0xFF087EA4),
            secondary = Color(0xFF00A6A6),
            tertiary = Color(0xFF4C9AFF),
            background = Color(0xFFEAF7FB),
            surface = Color.White
        ) to header(
            listOf(
                Color(0xFF087EA4),
                Color(0xFF00A6A6),
                Color(0xFF4C9AFF)
            )
        )

        "forest_green" -> lightColorScheme(
            primary = Color(0xFF287A45),
            secondary = Color(0xFF62A96B),
            tertiary = Color(0xFFB1C96B),
            background = Color(0xFFF0F7F0),
            surface = Color.White
        ) to header(
            listOf(
                Color(0xFF287A45),
                Color(0xFF62A96B),
                Color(0xFFB1C96B)
            )
        )

        "sunset_orange" -> lightColorScheme(
            primary = Color(0xFFD65A24),
            secondary = Color(0xFFFF9A3D),
            tertiary = Color(0xFFE85D75),
            background = Color(0xFFFFF5ED),
            surface = Color.White
        ) to header(
            listOf(
                Color(0xFFD65A24),
                Color(0xFFFF9A3D),
                Color(0xFFE85D75)
            )
        )

        "royal_purple" -> lightColorScheme(
            primary = Color(0xFF6D3BFF),
            secondary = Color(0xFF18B7E8),
            tertiary = Color(0xFF9B5CFF),
            background = Color(0xFFF6F3FF),
            surface = Color.White
        ) to header(
            listOf(
                Color(0xFF6D3BFF),
                Color(0xFF9B5CFF),
                Color(0xFF18B7E8)
            )
        )

        "rose_pink" -> lightColorScheme(
            primary = Color(0xFFC42D72),
            secondary = Color(0xFFE86A9A),
            tertiary = Color(0xFFFFA6C8),
            background = Color(0xFFFFF1F6),
            surface = Color.White
        ) to header(
            listOf(
                Color(0xFFC42D72),
                Color(0xFFE86A9A),
                Color(0xFFFFA6C8)
            )
        )

        "midnight_dark" -> darkColorScheme(
            primary = Color(0xFF9FA8FF),
            secondary = Color(0xFF80DEEA),
            tertiary = Color(0xFFD0BCFF),
            background = Color(0xFF101426),
            surface = Color(0xFF1B2035)
        ) to header(
            listOf(
                Color(0xFF171B35),
                Color(0xFF303B70),
                Color(0xFF55408F)
            )
        )

        "classic_light" -> lightColorScheme(
            primary = Color(0xFF2457A7),
            secondary = Color(0xFF607D8B),
            tertiary = Color(0xFF78909C),
            background = Color(0xFFF5F7FA),
            surface = Color.White
        ) to header(
            listOf(
                Color(0xFF2457A7),
                Color(0xFF607D8B),
                Color(0xFF78909C)
            )
        )

        "dark" -> darkColorScheme(
            primary = Color(0xFFA98BFF),
            secondary = Color(0xFF4DD2F5),
            tertiary = Color(0xFFC3A8FF),
            background = Color(0xFF130D24),
            surface = Color(0xFF1E1636)
        ) to DefaultHeader

        "light" -> lightColorScheme(
            primary = Color(0xFF6D3BFF),
            secondary = Color(0xFF18B7E8),
            tertiary = Color(0xFF9B5CFF),
            background = Color(0xFFF6F3FF),
            surface = Color.White
        ) to DefaultHeader

        else -> {
            if (systemDark) {
                darkColorScheme(
                    primary = Color(0xFFA98BFF),
                    secondary = Color(0xFF4DD2F5),
                    tertiary = Color(0xFFC3A8FF),
                    background = Color(0xFF130D24),
                    surface = Color(0xFF1E1636)
                ) to DefaultHeader
            } else {
                lightColorScheme(
                    primary = Color(0xFF6D3BFF),
                    secondary = Color(0xFF18B7E8),
                    tertiary = Color(0xFF9B5CFF),
                    background = Color(0xFFF6F3FF),
                    surface = Color.White
                ) to DefaultHeader
            }
        }
    }

    CompositionLocalProvider(
        HeaderBrush provides banner
    ) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}

fun fmtSize(n: Long): String = when {
    n < 1024 -> "$n B"
    n < 1048576 -> "%.1f KB".format(n / 1024.0)
    n < 1073741824 -> "%.1f MB".format(n / 1048576.0)
    else -> "%.2f GB".format(n / 1073741824.0)
}

fun fmtDate(ms: Long): String =
    if (ms <= 0) "" else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

@Composable
fun GradientHeader(
    title: String,
    sub: String? = null,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    val brush = HeaderBrush.current

    Column(
        Modifier
            .fillMaxWidth()
            .clip(
                RoundedCornerShape(
                    bottomStart = 28.dp,
                    bottomEnd = 28.dp
                )
            )
            .background(brush)
            .statusBarsPadding()
            .padding(20.dp)
    ) {
        Text(
            title,
            color = Color.White,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        if (sub != null) {
            Text(
                sub,
                color = Color.White.copy(alpha = 0.85f)
            )
        }

        content()
    }
}

@Composable
fun TypeIcon(item: ZipItem) {
    val (icon, color) = when {
        item.isDir ->
            Icons.Default.Folder to Color(0xFFF5A524)

        item.ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp") ->
            Icons.Default.Image to Color(0xFFE8467C)

        item.ext == "pdf" ->
            Icons.Default.PictureAsPdf to Color(0xFFE5322D)

        item.ext in setOf("mp3", "wav", "ogg", "m4a", "flac", "aac") ->
            Icons.Default.AudioFile to Color(0xFF9B5CFF)

        item.ext in setOf("mp4", "webm", "mkv", "3gp", "mov") ->
            Icons.Default.VideoFile to Color(0xFFFF7A3C)

        item.ext in setOf("csv", "tsv", "xlsx") ->
            Icons.Default.TableChart to Color(0xFF2FB37A)

        item.ext in setOf(
            "kt", "java", "py", "js", "ts", "html", "css",
            "json", "xml", "c", "cpp", "go", "rs", "sh"
        ) ->
            Icons.Default.Code to Color(0xFF18B7E8)

        item.ext in setOf(
            "zip", "rar", "7z", "tar", "gz", "tgz",
            "bz2", "tbz2", "xz", "txz", "iso"
        ) ->
            Icons.Default.FolderZip to Color(0xFFD9993B)

        item.ext in setOf("txt", "md", "docx", "doc", "log") ->
            Icons.Default.Description to Color(0xFF2B6CFF)

        else ->
            Icons.Default.InsertDriveFile to Color(0xFF8A8AA0)
    }

    Box(
        Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(color),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = Color.White)
    }
}
