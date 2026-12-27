package com.univault.app.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.univault.app.domain.model.FileCategory
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.theme.UniVaultColors
import java.io.File
import java.util.Locale

/**
 * iOS Files-style inset grouped card container with subtle hairline border and rounded corners.
 */
@Composable
fun IosGroupedSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    headerAction: String? = null,
    onHeaderAction: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (header != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = header,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (headerAction != null && onHeaderAction != null) {
                    Text(
                        text = headerAction,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onHeaderAction() }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
        val isDark = androidx.compose.foundation.isSystemInDarkTheme()
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .border(
                    width = 0.8.dp,
                    brush = UniVaultColors.glassBorderBrush(isDark),
                    shape = RoundedCornerShape(18.dp)
                ),
            shape = RoundedCornerShape(18.dp),
            color = UniVaultColors.glassCardFill(isDark),
            tonalElevation = 0.dp
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun IosInsetDivider(leadingInset: Dp = 64.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = leadingInset),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

/**
 * Frosted glass search bar pill.
 */
@Composable
fun IosSearchTrigger(
    placeholder: String = "Search files, folders, media",
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .border(
                width = 0.8.dp,
                brush = UniVaultColors.glassBorderBrush(isDark),
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        color = UniVaultColors.glassCardFill(isDark)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * iOS Files-style location / category / folder list row with icon, count badge, and chevron.
 */
@Composable
fun IosChevronRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    trailingCount: String? = null,
    useSoftBackground: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (useSoftBackground) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            }
        } else {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(26.dp))
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailingCount != null) {
            Text(
                text = trailingCount,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Rich semantic file-type icon or real Coil thumbnail for images & videos.
 * Distinguishes PDF (red), Word (blue), Excel (green), Python (PY blue/gold),
 * Java (orange), Kotlin (violet), ZIP (amber), Notebooks, and Media thumbnails.
 */
@Composable
fun SmartFileIcon(
    fileName: String,
    mimeType: String,
    thumbnailUri: Any? = null,
    size: Dp = 42.dp
) {
    val context = LocalContext.current
    val ext = FileTypeResolver.extractExtension(fileName).lowercase(Locale.ROOT)
    val isImage = mimeType.startsWith("image/") || ext in FileTypeResolver.imageExtensions
    val isVideo = mimeType.startsWith("video/") || ext in FileTypeResolver.videoExtensions

    if ((isImage || isVideo) && thumbnailUri != null) {
        val modelData = when (thumbnailUri) {
            is String -> if (thumbnailUri.startsWith("/")) File(thumbnailUri) else Uri.parse(thumbnailUri)
            else -> thumbnailUri
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(modelData)
                    .size(160)
                    .crossfade(true)
                    .build(),
                contentDescription = fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (isVideo) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(13.dp))
                }
            }
        }
        return
    }

    val (bg, fg, label, icon) = when (ext) {
        "pdf" -> IconSpec(UniVaultColors.Pdf.copy(alpha = 0.14f), UniVaultColors.Pdf, "PDF", Icons.Rounded.PictureAsPdf)
        "doc", "docx", "rtf", "odt" -> IconSpec(UniVaultColors.Word.copy(alpha = 0.14f), UniVaultColors.Word, ext.uppercase(), Icons.Rounded.Description)
        "xls", "xlsx", "csv", "tsv", "ods" -> IconSpec(UniVaultColors.Excel.copy(alpha = 0.14f), UniVaultColors.Excel, ext.uppercase(), Icons.Rounded.TableChart)
        "ppt", "pptx", "odp" -> IconSpec(UniVaultColors.PowerPoint.copy(alpha = 0.14f), UniVaultColors.PowerPoint, ext.uppercase(), Icons.Rounded.Slideshow)
        "py" -> IconSpec(UniVaultColors.Python.copy(alpha = 0.15f), UniVaultColors.Python, "PY", null)
        "java" -> IconSpec(UniVaultColors.Java.copy(alpha = 0.15f), UniVaultColors.Java, "JAVA", null)
        "kt", "kts" -> IconSpec(UniVaultColors.Kotlin.copy(alpha = 0.15f), UniVaultColors.Kotlin, "KT", null)
        "js", "jsx", "mjs" -> IconSpec(UniVaultColors.JavaScript.copy(alpha = 0.24f), Color(0xFFB58900), "JS", null)
        "ts", "tsx" -> IconSpec(UniVaultColors.TypeScript.copy(alpha = 0.15f), UniVaultColors.TypeScript, "TS", null)
        "ipynb" -> IconSpec(UniVaultColors.Notebook.copy(alpha = 0.15f), UniVaultColors.Notebook, "NB", Icons.Rounded.Science)
        "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz" -> IconSpec(UniVaultColors.Archive.copy(alpha = 0.16f), UniVaultColors.Archive, "ZIP", Icons.Rounded.FolderZip)
        "mp3", "wav", "ogg", "m4a", "flac", "aac", "opus" -> IconSpec(UniVaultColors.Pink.copy(alpha = 0.14f), UniVaultColors.Pink, "AUD", Icons.Rounded.MusicNote)
        "json", "xml", "yaml", "yml", "html", "css", "sql", "c", "cpp", "h", "cs", "go", "rs", "sh", "php", "md" ->
            IconSpec(UniVaultColors.Indigo.copy(alpha = 0.14f), UniVaultColors.Indigo, ext.take(4).uppercase(), Icons.Rounded.Code)
        else -> {
            val cat = FileTypeResolver.resolveCategory(ext, mimeType)
            val c = categoryColor(cat)
            IconSpec(c.copy(alpha = 0.13f), c, ext.take(4).uppercase().ifEmpty { "FILE" }, categoryIcon(cat))
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null && ext !in setOf("py", "java", "kt", "kts", "js", "jsx", "mjs", "ts", "tsx")) {
            Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(size * 0.54f))
        } else {
            // Crisp typographic badge for developer languages (PY, JAVA, KT, JS, TS)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = if (label.length >= 4) 10.sp else 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp
                )
                if (ext == "py") {
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .width(16.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(UniVaultColors.PythonGold)
                    )
                }
            }
        }
    }
}

private data class IconSpec(
    val bg: Color,
    val fg: Color,
    val label: String,
    val icon: ImageVector?
)

/**
 * Clean iOS-style blue folder icon (or custom color tint) without bulky background square.
 */
@Composable
fun IosFolderGlyph(
    colorHex: String,
    iconKey: String = "folder",
    size: Dp = 40.dp
) {
    val color = parseHexColor(colorHex)
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (iconKey == "folder") Icons.Rounded.Folder else folderIconByKey(iconKey),
            contentDescription = "Folder",
            tint = color,
            modifier = Modifier.size(size * 0.86f)
        )
    }
}
