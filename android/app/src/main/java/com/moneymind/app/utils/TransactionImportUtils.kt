package com.moneymind.app.utils

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class ValidImportedTransaction(
    val rowNumber: Int,
    val title: String,
    val amount: Double,
    val type: String,
    val category: String,
    val date: String
)

data class InvalidImportedRow(
    val rowNumber: Int,
    val rawTitle: String,
    val rawAmount: String,
    val rawCategory: String,
    val rawDate: String,
    val reason: String
)

data class TransactionImportPreview(
    val fileName: String,
    val validRows: List<ValidImportedTransaction>,
    val invalidRows: List<InvalidImportedRow>
)

object TransactionImportUtils {

    val SUPPORTED_CATEGORIES = listOf(
        "Food & Dining",
        "Housing",
        "Bills & Utilities",
        "Transportation",
        "Education",
        "Healthcare",
        "Entertainment",
        "Shopping",
        "Salary",
        "Allowance",
        "Scholarship",
        "Freelance",
        "Investment",
        "Bonus"
    )

    private val CATEGORY_ALIASES = mapOf(
        "food" to "Food & Dining",
        "food & dining" to "Food & Dining",
        "dining" to "Food & Dining",
        "housing" to "Housing",
        "rent" to "Housing",
        "bills" to "Bills & Utilities",
        "bills & utilities" to "Bills & Utilities",
        "utilities" to "Bills & Utilities",
        "transport" to "Transportation",
        "transportation" to "Transportation",
        "education" to "Education",
        "educational" to "Education",
        "tuition" to "Education",
        "health" to "Healthcare",
        "healthcare" to "Healthcare",
        "medical" to "Healthcare",
        "entertainment" to "Entertainment",
        "shopping" to "Shopping",
        "salary" to "Salary",
        "income" to "Salary",
        "allowance" to "Allowance",
        "scholarship" to "Scholarship",
        "freelance" to "Freelance",
        "investment" to "Investment",
        "bonus" to "Bonus"
    )

    private val DATE_INPUT_FORMATS = listOf(
        "yyyy-MM-dd",
        "yyyy/MM/dd",
        "dd/MM/yyyy",
        "dd-MM-yyyy",
        "MM/dd/yyyy",
        "MM-dd-yyyy"
    )

    const val SAMPLE_CSV_FILENAME = "MoneyMind_Transactions_Template.csv"

    val SAMPLE_CSV_CONTENT = """
        Title,Amount,Category,Date
        Lunch,15.50,Food & Dining,2026-12-01
        Petrol,40.00,Transportation,2026-12-02
        Internet Bill,89.00,Bills & Utilities,2026-12-03
        Monthly Salary,3500.00,Salary,2026-12-04
    """.trimIndent() + "\n"

    fun saveSampleCsvTemplate(context: Context): Result<String> {
        return try {
            val bytes = SAMPLE_CSV_CONTENT.toByteArray(StandardCharsets.UTF_8)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, SAMPLE_CSV_FILENAME)
                    put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MoneyMind")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return Result.failure(IllegalStateException("Unable to create sample CSV in Downloads."))
                try {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: return Result.failure(IllegalStateException("Unable to write sample CSV."))
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    Result.success("Downloads/MoneyMind/$SAMPLE_CSV_FILENAME")
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    Result.failure(e)
                }
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir,
                    "MoneyMind"
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, SAMPLE_CSV_FILENAME)
                FileOutputStream(file).use { it.write(bytes) }
                Result.success(file.absolutePath)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "transactions.csv"
    }

    fun parseFromUri(context: Context, uri: Uri): Result<TransactionImportPreview> {
        val fileName = getDisplayName(context, uri)
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                parseStream(fileName, stream)
            } ?: Result.failure(IllegalStateException("Unable to open selected file."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseStream(fileName: String, inputStream: InputStream): Result<TransactionImportPreview> {
        return try {
            val lower = fileName.lowercase(Locale.ROOT)
            val rows: List<List<String>> = when {
                lower.endsWith(".csv") -> {
                    val text = inputStream.readBytes().toString(StandardCharsets.UTF_8)
                    parseCsvRows(text)
                }
                lower.endsWith(".xlsx") -> {
                    parseXlsxRows(inputStream.readBytes())
                }
                lower.endsWith(".xls") -> {
                    return Result.failure(
                        IllegalArgumentException(
                            "Legacy .xls format is not supported. Please save the file as .xlsx or .csv."
                        )
                    )
                }
                else -> {
                    // Fallback: inspect ZIP magic bytes (PK) for .xlsx, otherwise try CSV
                    val bytes = inputStream.readBytes()
                    if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                        parseXlsxRows(bytes)
                    } else {
                        parseCsvRows(bytes.toString(StandardCharsets.UTF_8))
                    }
                }
            }

            Result.success(validateRows(fileName, rows))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun validateRows(fileName: String, rawRows: List<List<String>>): TransactionImportPreview {
        if (rawRows.isEmpty()) {
            return TransactionImportPreview(fileName, emptyList(), emptyList())
        }

        // Locate header row (or default to standard column order 0..3)
        var startIndex = 0
        var titleIdx = 0
        var amountIdx = 1
        var categoryIdx = 2
        var dateIdx = 3
        var typeIdx = -1

        val firstNonEmptyIdx = rawRows.indexOfFirst { row -> row.any { it.isNotBlank() } }
        if (firstNonEmptyIdx >= 0) {
            val headerCandidate = rawRows[firstNonEmptyIdx].map { it.trim().lowercase(Locale.ROOT) }
            val hasHeaderKeywords = headerCandidate.any {
                it in setOf("title", "description", "amount", "category", "date")
            }
            if (hasHeaderKeywords) {
                titleIdx = headerCandidate.indexOfFirst { it == "title" || it == "description" }.let { if (it >= 0) it else 0 }
                amountIdx = headerCandidate.indexOfFirst { it == "amount" || it == "value" }.let { if (it >= 0) it else 1 }
                categoryIdx = headerCandidate.indexOfFirst { it == "category" }.let { if (it >= 0) it else 2 }
                dateIdx = headerCandidate.indexOfFirst { it == "date" || it == "transaction date" }.let { if (it >= 0) it else 3 }
                typeIdx = headerCandidate.indexOfFirst { it == "type" }
                startIndex = firstNonEmptyIdx + 1
            } else {
                startIndex = firstNonEmptyIdx
            }
        }

        val validRows = mutableListOf<ValidImportedTransaction>()
        val invalidRows = mutableListOf<InvalidImportedRow>()

        for (i in startIndex until rawRows.size) {
            val row = rawRows[i]
            if (row.all { it.isBlank() }) continue // Ignore empty rows

            val rowNum = i + 1
            val rawTitle = row.getOrNull(titleIdx)?.trim() ?: ""
            val rawAmount = row.getOrNull(amountIdx)?.trim() ?: ""
            val rawCategory = row.getOrNull(categoryIdx)?.trim() ?: ""
            val rawDate = row.getOrNull(dateIdx)?.trim() ?: ""
            val rawType = if (typeIdx >= 0) row.getOrNull(typeIdx)?.trim()?.lowercase(Locale.ROOT) ?: "" else ""

            val errors = mutableListOf<String>()

            if (rawTitle.isBlank()) {
                errors.add("Title is required")
            }

            val parsedAmount = parsePositiveAmount(rawAmount)
            if (parsedAmount == null) {
                errors.add("Amount must be a positive number")
            }

            val matchedCategory = normalizeCategory(rawCategory)
            if (matchedCategory == null) {
                errors.add("Invalid category '${rawCategory.ifBlank { "(empty)" }}'")
            }

            val normalizedDate = normalizeDate(rawDate)
            if (normalizedDate == null) {
                errors.add("Invalid date '${rawDate.ifBlank { "(empty)" }}'")
            }

            if (errors.isEmpty() && parsedAmount != null && matchedCategory != null && normalizedDate != null) {
                val txType = when (rawType) {
                    "income", "expense" -> rawType
                    else -> if (matchedCategory == "Salary") "income" else "expense"
                }
                validRows.add(
                    ValidImportedTransaction(
                        rowNumber = rowNum,
                        title = rawTitle,
                        amount = parsedAmount,
                        type = txType,
                        category = matchedCategory,
                        date = normalizedDate
                    )
                )
            } else {
                invalidRows.add(
                    InvalidImportedRow(
                        rowNumber = rowNum,
                        rawTitle = rawTitle,
                        rawAmount = rawAmount,
                        rawCategory = rawCategory,
                        rawDate = rawDate,
                        reason = errors.joinToString("; ")
                    )
                )
            }
        }

        return TransactionImportPreview(
            fileName = fileName,
            validRows = validRows,
            invalidRows = invalidRows
        )
    }

    internal fun normalizeCategory(raw: String): String? {
        val cleaned = raw.trim().lowercase(Locale.ROOT)
        if (cleaned.isEmpty()) return null
        return CATEGORY_ALIASES[cleaned]
            ?: SUPPORTED_CATEGORIES.firstOrNull { it.equals(cleaned, ignoreCase = true) }
    }

    internal fun parsePositiveAmount(raw: String): Double? {
        val cleaned = raw.trim()
            .replace(",", "")
            .replace(Regex("^(RM|USD|SGD|EUR|GBP|AUD|JPY|CNY|THB|IDR|INR|KRW|\\$|€|£|¥|₹|฿)\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
        val value = cleaned.toDoubleOrNull() ?: return null
        return if (value.isFinite() && value > 0.0) value else null
    }

    internal fun normalizeDate(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        // Handle Excel numeric date serial (e.g., 46357 -> 2026-12-01)
        val asNumber = trimmed.toDoubleOrNull()
        if (asNumber != null && asNumber >= 20000.0 && asNumber <= 80000.0) {
            val wholeDays = asNumber.toInt()
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
                clear()
                set(1899, Calendar.DECEMBER, 30)
                add(Calendar.DAY_OF_YEAR, wholeDays)
            }
            val outFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return outFmt.format(cal.time)
        }

        val outFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        for (pattern in DATE_INPUT_FORMATS) {
            try {
                val parser = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                }
                val parsed = parser.parse(trimmed) ?: continue
                return outFmt.format(parsed)
            } catch (_: Exception) {
                // Try next format
            }
        }
        return null
    }

    internal fun parseCsvRows(csvText: String): List<List<String>> {
        val cleanText = csvText.removePrefix("\uFEFF")
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val currentField = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < cleanText.length) {
            val ch = cleanText[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < cleanText.length && cleanText[i + 1] == '"') {
                            currentField.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        currentField.append(ch)
                    }
                }
                ch == '"' -> {
                    inQuotes = true
                }
                ch == ',' -> {
                    currentRow.add(currentField.toString())
                    currentField.setLength(0)
                }
                ch == '\r' -> {
                    // Ignore CR; LF will finish the row
                }
                ch == '\n' -> {
                    currentRow.add(currentField.toString())
                    currentField.setLength(0)
                    rows.add(currentRow)
                    currentRow = mutableListOf()
                }
                else -> {
                    currentField.append(ch)
                }
            }
            i++
        }

        if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentField.toString())
            rows.add(currentRow)
        }
        return rows
    }

    internal fun parseXlsxRows(bytes: ByteArray): List<List<String>> {
        var sharedStringsXml: ByteArray? = null
        var firstSheetXml: ByteArray? = null
        var sheet1Xml: ByteArray? = null

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.lowercase(Locale.ROOT)
                if (!entry.isDirectory) {
                    when {
                        name == "xl/sharedstrings.xml" -> sharedStringsXml = readEntryBytes(zis)
                        name == "xl/worksheets/sheet1.xml" -> sheet1Xml = readEntryBytes(zis)
                        name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") && firstSheetXml == null -> {
                            firstSheetXml = readEntryBytes(zis)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val targetSheet = sheet1Xml ?: firstSheetXml
            ?: throw IllegalArgumentException("No worksheet found inside Excel (.xlsx) file.")

        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(it) } ?: emptyList()
        return parseWorksheetXml(targetSheet, sharedStrings)
    }

    private fun readEntryBytes(zis: ZipInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var n: Int
        while (zis.read(buf).also { n = it } != -1) {
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))

        val siNodes = doc.getElementsByTagName("si")
        for (i in 0 until siNodes.length) {
            val siElem = siNodes.item(i) as? Element ?: continue
            val tNodes = siElem.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) {
                sb.append(tNodes.item(j).textContent ?: "")
            }
            result.add(sb.toString())
        }
        return result
    }

    private fun parseWorksheetXml(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))

        val rowNodes = doc.getElementsByTagName("row")
        for (i in 0 until rowNodes.length) {
            val rowElem = rowNodes.item(i) as? Element ?: continue
            val row = mutableListOf<String>()
            var fallbackColIdx = 0

            val childNodes = rowElem.childNodes
            for (j in 0 until childNodes.length) {
                val cellNode = childNodes.item(j)
                if (cellNode.nodeType != Node.ELEMENT_NODE || cellNode.nodeName != "c") continue
                val cellElem = cellNode as Element

                val cellRef = cellElem.getAttribute("r")
                val colIdx = if (!cellRef.isNullOrBlank()) {
                    columnIndexFromRef(cellRef)
                } else {
                    fallbackColIdx
                }
                fallbackColIdx = colIdx + 1

                while (row.size <= colIdx) row.add("")

                val cellType = cellElem.getAttribute("t") ?: ""
                val rawValue = when (cellType) {
                    "inlineStr" -> {
                        val tList = cellElem.getElementsByTagName("t")
                        val sb = StringBuilder()
                        for (k in 0 until tList.length) {
                            sb.append(tList.item(k).textContent ?: "")
                        }
                        sb.toString()
                    }
                    else -> {
                        val vList = cellElem.getElementsByTagName("v")
                        if (vList.length > 0) vList.item(0).textContent ?: "" else ""
                    }
                }

                val resolved = when (cellType) {
                    "s" -> rawValue.trim().toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: ""
                    else -> rawValue
                }
                row[colIdx] = resolved.trim()
            }
            rows.add(row)
        }
        return rows
    }

    private fun columnIndexFromRef(cellRef: String): Int {
        var col = 0
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }
}
