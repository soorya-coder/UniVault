package com.univault.app.domain.util

import android.webkit.MimeTypeMap
import com.univault.app.domain.model.FileCategory
import com.univault.app.domain.model.ViewerType
import java.util.Locale

object FileTypeResolver {

    val codeExtensions = setOf(
        "java", "kt", "kts", "py", "js", "mjs", "cjs", "jsx", "ts", "tsx",
        "html", "htm", "css", "scss", "sass", "less", "xml", "json", "yaml",
        "yml", "sql", "c", "cpp", "cc", "cxx", "h", "hpp", "cs", "php",
        "go", "rs", "sh", "bash", "zsh", "bat", "cmd", "ps1", "md", "markdown",
        "txt", "properties", "gradle", "toml", "ini", "cfg", "conf", "env",
        "log", "swift", "dart", "rb", "r", "scala", "lua", "dockerfile", "makefile"
    )

    val documentExtensions = setOf("doc", "docx", "rtf", "odt", "txt", "md", "markdown")
    val pdfExtensions = setOf("pdf")
    val spreadsheetExtensions = setOf("xls", "xlsx", "csv", "tsv", "ods")
    val presentationExtensions = setOf("ppt", "pptx", "odp")
    val notebookExtensions = setOf("ipynb")
    val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "heif")
    val videoExtensions = setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "wmv", "3gp", "m4v")
    val audioExtensions = setOf("mp3", "wav", "ogg", "m4a", "flac", "aac", "wma", "opus")
    val archiveExtensions = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz")

    fun extractExtension(fileName: String): String {
        val clean = fileName.trim()
        val lastDot = clean.lastIndexOf('.')
        return if (lastDot > 0 && lastDot < clean.length - 1) {
            clean.substring(lastDot + 1).lowercase(Locale.ROOT)
        } else {
            val lower = clean.lowercase(Locale.ROOT)
            when (lower) {
                "dockerfile" -> "dockerfile"
                "makefile" -> "makefile"
                else -> ""
            }
        }
    }

    fun resolveCategory(extension: String, mimeType: String? = null): FileCategory {
        val ext = extension.lowercase(Locale.ROOT)
        return when {
            ext in pdfExtensions -> FileCategory.PDFS
            ext in notebookExtensions -> FileCategory.NOTEBOOKS
            ext in spreadsheetExtensions -> FileCategory.SPREADSHEETS
            ext in presentationExtensions -> FileCategory.PRESENTATIONS
            ext in archiveExtensions -> FileCategory.ARCHIVES
            ext in imageExtensions -> FileCategory.IMAGES
            ext in videoExtensions -> FileCategory.VIDEOS
            ext in audioExtensions -> FileCategory.AUDIO
            ext == "doc" || ext == "docx" || ext == "rtf" || ext == "odt" -> FileCategory.DOCUMENTS
            ext in codeExtensions && ext != "txt" && ext != "md" && ext != "markdown" -> FileCategory.CODE
            ext == "txt" || ext == "md" || ext == "markdown" -> FileCategory.DOCUMENTS
            mimeType?.startsWith("image/") == true -> FileCategory.IMAGES
            mimeType?.startsWith("video/") == true -> FileCategory.VIDEOS
            mimeType?.startsWith("audio/") == true -> FileCategory.AUDIO
            mimeType == "application/pdf" -> FileCategory.PDFS
            mimeType in archiveMimeTypes -> FileCategory.ARCHIVES
            mimeType?.startsWith("text/") == true -> FileCategory.DOCUMENTS
            else -> FileCategory.OTHER
        }
    }

    val archiveMimeTypes = setOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/x-rar-compressed",
        "application/vnd.rar",
        "application/x-7z-compressed",
        "application/x-tar",
        "application/gzip",
        "application/x-gzip",
        "application/x-bzip2",
        "application/x-xz"
    )

    fun resolveViewerType(extension: String, mimeType: String? = null): ViewerType {
        val ext = extension.lowercase(Locale.ROOT)
        return when {
            ext == "pdf" || mimeType == "application/pdf" -> ViewerType.PDF
            ext == "ipynb" -> ViewerType.NOTEBOOK
            ext == "json" || mimeType == "application/json" -> ViewerType.JSON
            ext == "xml" || mimeType == "application/xml" || mimeType == "text/xml" -> ViewerType.XML
            ext == "log" -> ViewerType.LOG
            ext == "csv" || ext == "tsv" -> ViewerType.CSV
            ext == "docx" || ext == "doc" -> ViewerType.DOCX
            ext == "xlsx" || ext == "xls" -> ViewerType.XLSX
            ext == "pptx" || ext == "ppt" -> ViewerType.PPTX
            ext == "rtf" -> ViewerType.RTF
            ext in archiveExtensions || mimeType in archiveMimeTypes -> ViewerType.ARCHIVE
            ext in imageExtensions || mimeType?.startsWith("image/") == true -> ViewerType.IMAGE
            ext in videoExtensions || ext in audioExtensions ||
                mimeType?.startsWith("video/") == true || mimeType?.startsWith("audio/") == true -> ViewerType.MEDIA_INFO
            ext in codeExtensions ||
                mimeType?.startsWith("text/") == true ||
                mimeType in setOf(
                    "application/javascript",
                    "application/x-javascript",
                    "application/ecmascript",
                    "application/typescript",
                    "application/x-python-code",
                    "application/x-sh",
                    "application/x-yaml",
                    "application/sql"
                ) -> ViewerType.CODE_TEXT
            else -> ViewerType.UNSUPPORTED
        }
    }

    fun resolveMimeType(fileName: String, fallback: String? = null): String {
        val ext = extractExtension(fileName)
        if (ext.isNotEmpty()) {
            val mapped = when (ext) {
                "kt", "kts" -> "text/x-kotlin"
                "py" -> "text/x-python"
                "js", "mjs", "cjs" -> "text/javascript"
                "ts", "tsx" -> "text/typescript"
                "md", "markdown" -> "text/markdown"
                "yaml", "yml" -> "text/yaml"
                "ipynb" -> "application/x-ipynb+json"
                "json" -> "application/json"
                "sql" -> "application/sql"
                "csv" -> "text/csv"
                "log" -> "text/plain"
                "7z" -> "application/x-7z-compressed"
                "rar" -> "application/vnd.rar"
                "tar" -> "application/x-tar"
                "gz", "tgz" -> "application/gzip"
                "gradle", "properties", "toml", "ini", "sh", "bat", "rs", "go", "cs", "php", "c", "cpp", "h", "hpp" -> "text/plain"
                else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            }
            if (!mapped.isNullOrBlank()) return mapped
        }
        return if (!fallback.isNullOrBlank() && fallback != "*/*") fallback else "application/octet-stream"
    }

    fun formatSize(bytes: Long): String {
        if (bytes < 0) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < mb -> String.format(Locale.US, "%.1f KB", bytes / kb)
            bytes < gb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            else -> String.format(Locale.US, "%.2f GB", bytes / gb)
        }
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_")
            .replace("..", "_")
            .trim()
            .trimStart('.')
        return if (cleaned.isEmpty()) "unnamed_file" else cleaned.take(180)
    }

    fun isEditableText(extension: String): Boolean {
        val ext = extension.lowercase(Locale.ROOT)
        return ext in codeExtensions || ext == "csv" || ext == "tsv"
    }
}
