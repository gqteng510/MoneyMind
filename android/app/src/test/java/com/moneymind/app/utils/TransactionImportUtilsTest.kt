package com.moneymind.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TransactionImportUtilsTest {

    @Test
    fun parseCsv_validAndInvalidRows_separatesCorrectlyAndIgnoresEmptyRows() {
        val csv = """
            Title,Amount,Category,Date
            Lunch,15.50,Food,2026-12-01
            Petrol,40.00,Transport,2026-12-02
            ,,,
            "Internet, Home",89.00,Bills,2026-12-03
            Monthly Salary,3500.00,Salary,2026-12-04
            ,25.00,Shopping,2026-12-05
            Coffee,-5.00,Food & Dining,2026-12-05
            Mystery,12.00,UnknownCategory,2026-12-05
            Dinner,30.00,Food & Dining,2026-13-45
        """.trimIndent()

        val result = TransactionImportUtils.parseStream(
            "sample.csv",
            ByteArrayInputStream(csv.toByteArray(StandardCharsets.UTF_8))
        )

        assertTrue(result.isSuccess)
        val preview = result.getOrThrow()
        assertEquals(4, preview.validRows.size)
        assertEquals(4, preview.invalidRows.size)

        assertEquals("Lunch", preview.validRows[0].title)
        assertEquals(15.50, preview.validRows[0].amount, 0.001)
        assertEquals("Food & Dining", preview.validRows[0].category)
        assertEquals("expense", preview.validRows[0].type)
        assertEquals("2026-12-01", preview.validRows[0].date)

        assertEquals("Transportation", preview.validRows[1].category)
        assertEquals("Internet, Home", preview.validRows[2].title)
        assertEquals("Bills & Utilities", preview.validRows[2].category)
        assertEquals("income", preview.validRows[3].type)
    }

    @Test
    fun parseXlsx_readsSharedStringsAndExcelDateSerials() {
        val xlsxBytes = buildMinimalXlsx(
            sharedStrings = listOf(
                "Title", "Amount", "Category", "Date",
                "Lunch", "Food",
                "Petrol", "Transport"
            ),
            rowsXml = """
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="B1" t="s"><v>1</v></c>
                  <c r="C1" t="s"><v>2</v></c>
                  <c r="D1" t="s"><v>3</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="s"><v>4</v></c>
                  <c r="B2"><v>15.50</v></c>
                  <c r="C2" t="s"><v>5</v></c>
                  <c r="D2"><v>46357</v></c>
                </row>
                <row r="3">
                  <c r="A3" t="s"><v>6</v></c>
                  <c r="B3"><v>40.00</v></c>
                  <c r="C3" t="s"><v>7</v></c>
                  <c r="D3" t="inlineStr"><is><t>2026-12-02</t></is></c>
                </row>
            """.trimIndent()
        )

        val result = TransactionImportUtils.parseStream(
            "transactions.xlsx",
            ByteArrayInputStream(xlsxBytes)
        )

        assertTrue(result.isSuccess)
        val preview = result.getOrThrow()
        assertEquals(2, preview.validRows.size)
        assertEquals(0, preview.invalidRows.size)
        assertEquals("Lunch", preview.validRows[0].title)
        assertEquals(15.50, preview.validRows[0].amount, 0.001)
        assertEquals("Food & Dining", preview.validRows[0].category)
        assertEquals("2026-12-01", preview.validRows[0].date)
        assertEquals("Petrol", preview.validRows[1].title)
        assertEquals("Transportation", preview.validRows[1].category)
        assertEquals("2026-12-02", preview.validRows[1].date)
    }

    @Test
    fun parseLegacyXls_returnsClearUnsupportedError() {
        val result = TransactionImportUtils.parseStream(
            "legacy.xls",
            ByteArrayInputStream(byteArrayOf(0x01, 0x02))
        )
        assertTrue(result.isFailure)
    }

    private fun buildMinimalXlsx(sharedStrings: List<String>, rowsXml: String): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val ssXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8"?>""")
                append("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
                sharedStrings.forEach { s ->
                    append("<si><t>").append(s).append("</t></si>")
                }
                append("</sst>")
            }
            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zos.write(ssXml.toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()

            val sheetXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8"?>""")
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
                append("<sheetData>")
                append(rowsXml)
                append("</sheetData>")
                append("</worksheet>")
            }
            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(sheetXml.toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }
}
