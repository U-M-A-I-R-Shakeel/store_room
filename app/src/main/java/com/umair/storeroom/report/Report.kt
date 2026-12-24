package com.umair.storeroom.report

import com.umair.storeroom.data.ReportRow
import com.umair.storeroom.data.SessionInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** In the order the report lists them: problems first. */
enum class LineStatus { SHORT, OVER, NOT_COUNTED, MATCH }

/** One item in the report, with its difference worked out. */
data class ReportLine(
    val code: String,
    val name: String,
    val category: String,
    val unit: String,
    val expected: Int,
    val counted: Int?,
) {
    /** counted − expected: negative means short. Null if not counted. */
    val difference: Int? get() = counted?.minus(expected)

    val status: LineStatus
        get() = when {
            counted == null -> LineStatus.NOT_COUNTED
            counted < expected -> LineStatus.SHORT
            counted > expected -> LineStatus.OVER
            else -> LineStatus.MATCH
        }
}

data class ReportSummary(
    val items: Int,
    val counted: Int,
    val short: Int,
    val over: Int,
    val match: Int,
    val notCounted: Int,
    /** The items furthest below expected, worst first (at most three). */
    val worstShort: List<ReportLine>,
)

/**
 * A count report: every item with expected, counted and difference.
 * Problems come first, so the head of admin sees them without scrolling:
 * short, then over (each biggest difference first), then not counted, then matching.
 */
class Report(val session: SessionInfo, rows: List<ReportRow>) {
    val lines: List<ReportLine> = rows
        .map { ReportLine(it.code, it.name, it.category, it.unit, it.expected, it.counted) }
        .sortedWith(
            compareBy<ReportLine>({ it.status.ordinal }, { -abs(it.difference ?: 0) }, { it.category }, { it.name }),
        )

    private val byStatus = lines.groupBy { it.status }

    fun lines(status: LineStatus?): List<ReportLine> =
        if (status == null) lines else byStatus[status].orEmpty()

    val summary = ReportSummary(
        items = lines.size,
        counted = lines.count { it.counted != null },
        short = byStatus[LineStatus.SHORT].orEmpty().size,
        over = byStatus[LineStatus.OVER].orEmpty().size,
        match = byStatus[LineStatus.MATCH].orEmpty().size,
        notCounted = byStatus[LineStatus.NOT_COUNTED].orEmpty().size,
        worstShort = byStatus[LineStatus.SHORT].orEmpty().take(3),
    )
}

/**
 * Writes a report as CSV (RFC 4180) for a spreadsheet.
 *
 * - Starts with a UTF-8 byte order mark so Excel reads names correctly.
 * - Quotes any field with a comma, quote or line break.
 * - Text that starts with = + - @ is prefixed with ' so a spreadsheet
 *   never runs it as a formula (CSV injection). Numbers are left alone.
 */
object CsvReport {
    val HEADER = listOf(
        "count_started", "counted_by", "item_code", "item_name", "category", "unit",
        "expected", "counted", "difference", "status",
    )

    fun write(report: Report): String {
        val started = isoTime(report.session.startedAt)
        val out = StringBuilder("\uFEFF")
        out.appendRow(HEADER)
        for (line in report.lines) {
            out.appendRow(
                listOf(
                    started,
                    text(report.session.countedBy),
                    text(line.code),
                    text(line.name),
                    text(line.category),
                    text(line.unit),
                    line.expected.toString(),
                    line.counted?.toString().orEmpty(),
                    line.difference?.toString().orEmpty(),
                    line.status.name.lowercase().replace('_', ' '),
                ),
            )
        }
        return out.toString()
    }

    /** e.g. stock-count-2026-12-24-mrs-khan.csv */
    fun fileName(session: SessionInfo): String {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(session.startedAt))
        val who = session.countedBy.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "count" }
        return "stock-count-$day-$who.csv"
    }

    private fun text(value: String) = if (value.firstOrNull() in setOf('=', '+', '-', '@')) "'$value" else value

    private fun StringBuilder.appendRow(fields: List<String>) {
        fields.joinTo(this, ",") { field ->
            if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
                "\"" + field.replace("\"", "\"\"") + "\""
            } else {
                field
            }
        }
        append("\r\n")
    }

    private fun isoTime(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(millis))
}
