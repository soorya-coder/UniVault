package com.univault.app.data.parser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

data class NotebookData(
    val kernelName: String,
    val nbFormat: String,
    val cells: List<NotebookCell>
)

sealed class NotebookCell {
    abstract val index: Int
    abstract val source: String

    data class MarkdownCell(
        override val index: Int,
        override val source: String
    ) : NotebookCell()

    data class CodeCell(
        override val index: Int,
        override val source: String,
        val executionCount: Int?,
        val outputs: List<NotebookOutput>
    ) : NotebookCell()
}

sealed class NotebookOutput {
    data class TextOutput(val text: String, val isError: Boolean = false) : NotebookOutput()
    data class ImageOutput(val bitmap: Bitmap) : NotebookOutput()
}

object NotebookParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun parse(file: File): Result<NotebookData> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = file.readText(Charsets.UTF_8)
            val root = json.parseToJsonElement(raw).jsonObject
            val nbFormat = "${root["nbformat"]?.jsonPrimitive?.content ?: "4"}.${root["nbformat_minor"]?.jsonPrimitive?.content ?: "0"}"
            val kernelName = root["metadata"]?.jsonObject
                ?.get("kernelspec")?.jsonObject
                ?.get("display_name")?.jsonPrimitive?.content
                ?: root["metadata"]?.jsonObject?.get("language_info")?.jsonObject?.get("name")?.jsonPrimitive?.content
                ?: "Python"

            val cellsArray = root["cells"]?.jsonArray ?: JsonArray(emptyList())
            val cells = cellsArray.mapIndexedNotNull { idx, elem ->
                val obj = elem as? JsonObject ?: return@mapIndexedNotNull null
                val type = obj["cell_type"]?.jsonPrimitive?.content ?: "code"
                val src = joinLines(obj["source"])
                if (type == "markdown" || type == "raw") {
                    NotebookCell.MarkdownCell(idx, src)
                } else {
                    val execCount = (obj["execution_count"] as? JsonPrimitive)?.intOrNull
                    val outputs = obj["outputs"]?.jsonArray?.mapNotNull { outElem ->
                        parseOutput(outElem as? JsonObject ?: return@mapNotNull null)
                    } ?: emptyList()
                    NotebookCell.CodeCell(idx, src, execCount, outputs)
                }
            }
            NotebookData(kernelName, nbFormat, cells)
        }
    }

    private fun parseOutput(obj: JsonObject): NotebookOutput? {
        val type = obj["output_type"]?.jsonPrimitive?.content ?: return null
        return when (type) {
            "stream" -> {
                val text = joinLines(obj["text"])
                if (text.isNotEmpty()) NotebookOutput.TextOutput(text, isError = obj["name"]?.jsonPrimitive?.content == "stderr") else null
            }
            "error" -> {
                val ename = obj["ename"]?.jsonPrimitive?.content ?: "Error"
                val evalue = obj["evalue"]?.jsonPrimitive?.content ?: ""
                val tb = obj["traceback"]?.jsonArray?.joinToString("\n") {
                    it.jsonPrimitive.content.replace(Regex("\u001B\\[[;\\d]*m"), "")
                } ?: ""
                NotebookOutput.TextOutput("$ename: $evalue\n$tb".trim(), isError = true)
            }
            "execute_result", "display_data" -> {
                val data = obj["data"]?.jsonObject ?: return null
                val pngB64 = data["image/png"]?.let { joinLines(it) }
                val jpegB64 = data["image/jpeg"]?.let { joinLines(it) }
                val imgB64 = pngB64 ?: jpegB64
                if (!imgB64.isNullOrBlank()) {
                    val bmp = decodeBase64Bitmap(imgB64)
                    if (bmp != null) return NotebookOutput.ImageOutput(bmp)
                }
                val textPlain = data["text/plain"]?.let { joinLines(it) }
                if (!textPlain.isNullOrBlank()) NotebookOutput.TextOutput(textPlain) else null
            }
            else -> null
        }
    }

    private fun joinLines(element: JsonElement?): String {
        return when (element) {
            is JsonArray -> element.joinToString("") { it.jsonPrimitive.content }
            is JsonPrimitive -> element.content
            else -> ""
        }
    }

    private fun decodeBase64Bitmap(b64: String): Bitmap? {
        return runCatching {
            val clean = b64.replace("\\s".toRegex(), "")
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
}
