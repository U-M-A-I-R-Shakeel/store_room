package com.umair.storeroom.report

import com.umair.storeroom.data.ReportRow
import com.umair.storeroom.data.SessionInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTest {
    private val session = SessionInfo("s1", startedAt = 1_766_534_400_000, finishedAt = null, countedBy = "Mrs Khan", lines = 4)

    private fun row(code: String, expected: Int, counted: Int?, name: String = code, category: String = "Art") =
        ReportRow(code, name, category, "pcs", expected, counted)

    private val report = Report(
        session,
        listOf(
            row("A", expected = 10, counted = 10),
            row("B", expected = 10, counted = 7),
            row("C", expected = 10, counted = 2),
            row("D", expected = 5, counted = 9),
            row("E", expected = 5, counted = 6),
            row("F", expected = 3, counted = null),
        ),
    )

    @Test
    fun `each line knows its difference and status`() {
        val byCode = report.lines.associateBy { it.code }
        assertEquals(-3, byCode.getValue("B").difference)
        assertEquals(LineStatus.SHORT, byCode.getValue("B").status)
        assertEquals(4, byCode.getValue("D").difference)
        assertEquals(LineStatus.OVER, byCode.getValue("D").status)
        assertEquals(LineStatus.MATCH, byCode.getValue("A").status)
        assertEquals(null, byCode.getValue("F").difference)
        assertEquals(LineStatus.NOT_COUNTED, byCode.getValue("F").status)
    }

    @Test
    fun `problems come first, biggest difference first`() {
        assertEquals(listOf("C", "B", "D", "E", "F", "A"), report.lines.map { it.code })
    }

    @Test
    fun `the summary counts items short and over`() {
        val s = report.summary
        assertEquals(ReportSummary(6, 5, 2, 2, 1, 1, report.lines.take(2)), s)
        assertEquals(listOf("C", "B"), s.worstShort.map { it.code })
    }

    @Test
    fun `filters show one status at a time`() {
        assertEquals(listOf("C", "B"), report.lines(LineStatus.SHORT).map { it.code })
        assertEquals(listOf("F"), report.lines(LineStatus.NOT_COUNTED).map { it.code })
        assertEquals(6, report.lines(null).size)
    }

    @Test
    fun `difference text uses a real minus sign and a plus`() {
        val byCode = report.lines.associateBy { it.code }
        assertEquals("−8", com.umair.storeroom.ui.differenceText(byCode.getValue("C")))
        assertEquals("+4", com.umair.storeroom.ui.differenceText(byCode.getValue("D")))
        assertEquals("0", com.umair.storeroom.ui.differenceText(byCode.getValue("A")))
        assertEquals("—", com.umair.storeroom.ui.differenceText(byCode.getValue("F")))
    }

    @Test
    fun `the CSV has a header and one row per item`() {
        val csv = CsvReport.write(report)
        assertTrue("starts with a byte order mark for Excel", csv.startsWith("\uFEFF"))
        val lines = csv.removePrefix("\uFEFF").split("\r\n").filter { it.isNotEmpty() }
        assertEquals(CsvReport.HEADER.joinToString(","), lines.first())
        assertEquals(7, lines.size)
        assertEquals("2025-12-24T00:00:00Z,Mrs Khan,C,C,Art,pcs,10,2,-8,short", lines[1])
        assertEquals("2025-12-24T00:00:00Z,Mrs Khan,F,F,Art,pcs,3,,,not counted", lines[5])
    }

    @Test
    fun `CSV fields with commas, quotes or formulas are made safe`() {
        val tricky = Report(
            session.copy(countedBy = "=HYPERLINK(\"x\")"),
            listOf(row("X", 1, 1, name = "Paint, \"red\" 5 L"), row("Y", 1, 0, name = "+cmd", category = "@risk")),
        )
        val csv = CsvReport.write(tricky)
        assertTrue(csv, csv.contains("\"Paint, \"\"red\"\" 5 L\""))
        assertTrue(csv, csv.contains(",'+cmd,'@risk,"))
        assertTrue(csv, csv.contains("\"'=HYPERLINK(\"\"x\"\")\""))
        assertTrue("negative numbers are left as numbers", csv.contains(",1,0,-1,short"))
    }

    @Test
    fun `the file name says when and who`() {
        assertTrue(CsvReport.fileName(session).matches(Regex("stock-count-2025-12-2[34]-mrs-khan\\.csv")))
        assertTrue(CsvReport.fileName(session.copy(countedBy = "!!!")).endsWith("-count.csv"))
    }
}
