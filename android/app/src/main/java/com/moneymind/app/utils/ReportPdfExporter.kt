package com.moneymind.app.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.moneymind.app.data.model.FinancialReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportPdfExporter {

    data class ExportResult(
        val fileName: String,
        val displayLocation: String,
        val contentUri: Uri? = null,
        val pdfBytes: ByteArray? = null
    )

    suspend fun exportAndSaveReport(
        context: Context,
        report: FinancialReport
    ): Result<ExportResult> = withContext(Dispatchers.IO) {
        val pdf = PdfDocument()
        try {
            val pageWidth = 595
            val pageHeight = 842
            val margin = 40f
            val contentWidth = pageWidth - margin * 2

            var pageNumber = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas: Canvas = page.canvas
            var y = 0f

            // Paints
            val headerBgPaint = Paint().apply { color = Color.parseColor("#0B1120") }
            val accentPaint = Paint().apply { color = Color.parseColor("#14B8A6") }
            val cardBgPaint = Paint().apply { color = Color.parseColor("#F1F5F9") }
            val dividerPaint = Paint().apply {
                color = Color.parseColor("#CBD5E1")
                strokeWidth = 1f
            }

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subHeaderPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#94A3B8")
                textSize = 11f
            }
            val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#475569")
                textSize = 11.5f
            }
            val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 11.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 11.5f
            }
            val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 9.5f
            }

            fun ensureSpace(neededHeight: Float) {
                if (y + neededHeight > pageHeight - 50f) {
                    canvas.drawText("MoneyMind Financial Report • Page $pageNumber", margin, pageHeight - 24f, footerPaint)
                    pdf.finishPage(page)
                    pageNumber += 1
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                    canvas = page.canvas
                    y = margin
                }
            }

            // Header Banner
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), 112f, headerBgPaint)
            canvas.drawRect(0f, 108f, pageWidth.toFloat(), 112f, accentPaint)
            canvas.drawText("MoneyMind Executive Financial Report", margin, 44f, titlePaint)
            canvas.drawText(
                "Prepared for: ${report.userName}   |   Period: ${report.period}",
                margin,
                68f,
                subHeaderPaint
            )
            canvas.drawText(
                "Report ID: ${report.reportId}   |   Generated: ${report.generatedAt}",
                margin,
                88f,
                subHeaderPaint
            )
            y = 138f

            // Executive Summary Card
            val summary = report.executiveSummary
            canvas.drawText("Executive Summary", margin, y, sectionPaint)
            y += 10f

            val savingsRateText = if (summary.savingsBehaviourStatus == "Available") {
                String.format(Locale.US, "%.1f%%", summary.savingsRatePercent)
            } else {
                "Unavailable"
            }
            val summaryRows = listOf(
                "Total Income" to formatMoney(summary.totalIncome),
                "Total Expenses" to formatMoney(summary.totalExpenses),
                "Remaining Balance" to formatMoney(summary.netSavings),
                "Actual Savings (This Month)" to formatMoney(summary.actualMonthlySavings),
                "Total Accumulated Savings" to formatMoney(summary.totalAccumulatedSavings),
                "Actual Savings Rate" to savingsRateText,
                "Financial Health Score" to "${summary.healthScore}/100 (${summary.healthRating})",
                "Forecasted Month-End Spend" to formatMoney(summary.forecastedMonthEndSpend),
                "Transactions Recorded" to report.transactionCount.toString()
            )
            val cardHeight = summaryRows.size * 22f + 20f
            canvas.drawRoundRect(margin, y, pageWidth - margin, y + cardHeight, 10f, 10f, cardBgPaint)

            var rowY = y + 22f
            for ((label, value) in summaryRows) {
                canvas.drawText(label, margin + 14f, rowY, labelPaint)
                canvas.drawText(value, pageWidth - margin - 14f, rowY, valuePaint)
                rowY += 22f
            }
            y += cardHeight + 22f

            // Top Spending Categories
            if (report.topSpendingCategories.isNotEmpty()) {
                ensureSpace(50f)
                canvas.drawText("Spending by Category", margin, y, sectionPaint)
                y += 14f
                canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
                y += 16f

                for (cat in report.topSpendingCategories) {
                    ensureSpace(24f)
                    canvas.drawText(cat.category, margin, y, bodyPaint)
                    canvas.drawText(
                        "${formatMoney(cat.amount)} (${String.format(Locale.US, "%.1f%%", cat.percentage)})",
                        pageWidth - margin,
                        y,
                        valuePaint
                    )
                    y += 20f
                }
                y += 10f
            }

            // Budget Compliance
            if (report.budgetCompliance.isNotEmpty()) {
                ensureSpace(50f)
                canvas.drawText("Budget Compliance", margin, y, sectionPaint)
                y += 14f
                canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
                y += 16f

                for (b in report.budgetCompliance) {
                    ensureSpace(24f)
                    canvas.drawText("${b.category} (${b.status})", margin, y, bodyPaint)
                    canvas.drawText(
                        "${formatMoney(b.spent)} / ${formatMoney(b.budgeted)}",
                        pageWidth - margin,
                        y,
                        valuePaint
                    )
                    y += 20f
                }
                y += 10f
            }

            // AI Verdict & Advice
            ensureSpace(80f)
            canvas.drawText("AI Verdict & Advice", margin, y, sectionPaint)
            y += 12f
            val verdictLayout = StaticLayout.Builder
                .obtain(report.aiVerdict, 0, report.aiVerdict.length, bodyPaint, contentWidth.toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f, 1f)
                .build()

            ensureSpace(verdictLayout.height + 24f)
            canvas.save()
            canvas.translate(margin, y)
            verdictLayout.draw(canvas)
            canvas.restore()

            canvas.drawText("MoneyMind Financial Report • Page $pageNumber", margin, pageHeight - 24f, footerPaint)
            pdf.finishPage(page)

            // Save automatically to Downloads/MoneyMind
            val safeId = report.reportId.replace(Regex("[^A-Za-z0-9_-]"), "")
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "MoneyMind_${safeId}_$stamp.pdf"

            val baos = ByteArrayOutputStream()
            pdf.writeTo(baos)
            val pdfBytes = baos.toByteArray()

            val (savedLocation, savedUri) = savePdfToStorage(context, pdfBytes, fileName)
            Result.success(
                ExportResult(
                    fileName = fileName,
                    displayLocation = savedLocation,
                    contentUri = savedUri,
                    pdfBytes = pdfBytes
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            pdf.close()
        }
    }

    private fun savePdfToStorage(context: Context, pdfBytes: ByteArray, fileName: String): Pair<String, Uri?> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MoneyMind")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Unable to create PDF file in Downloads.")

            try {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(pdfBytes)
                } ?: throw IllegalStateException("Unable to open output stream for PDF.")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return "Downloads/MoneyMind/$fileName" to uri
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            val docsDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir,
                "MoneyMindReports"
            )
            if (!docsDir.exists()) docsDir.mkdirs()
            val outFile = File(docsDir, fileName)
            FileOutputStream(outFile).use { out ->
                out.write(pdfBytes)
            }
            return outFile.absolutePath to null
        }
    }

    private fun formatMoney(amount: Double): String =
        CurrencyManager.format(amount)
}
