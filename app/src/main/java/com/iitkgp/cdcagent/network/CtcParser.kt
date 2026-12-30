package com.iitkgp.cdcagent.network

import org.jsoup.Jsoup
import java.util.Locale
import java.util.regex.Pattern

object CtcParser {
    private val rejectKeywords = listOf(
        "bond", "service contract", "contract period", "agreement", "yes", "no",
        "view in jd", "n/a", "none", "tbd", "tba", "not disclosed", "dual degree",
        "duration", "semester", "sem", "cutoff", "cut-off", "criteria", "cgpa",
        "eligibility", "working day", "notice period", "round", "phase"
    )

    private val salaryKeywordRegex = Regex(
        "\\b(?:lpa|lakhs?|lac|lacs|inr|usd|ctc|salary|package|stipend|per\\s*annum|p\\.a\\.)\\b",
        RegexOption.IGNORE_CASE
    )
    private val durationWordRegex = Regex("\\b(?:years?|yrs?|months?|semesters?|credits?)\\b", RegexOption.IGNORE_CASE)
    private val salaryOrMonthlyRegex = Regex(
        "\\b(?:lpa|lakhs?|inr|usd|stipend|pm|per\\s*month|per\\s*annum)\\b",
        RegexOption.IGNORE_CASE
    )
    private val monthlyRegex = Regex("(?:per\\s*month|/month|\\bpm\\b|p\\.m\\.|monthly|stipend)", RegexOption.IGNORE_CASE)
    private val lpaRegex = Pattern.compile(
        "([0-9]+(?:\\.[0-9]+)?(?:\\s*(?:-|to)\\s*[0-9]+(?:\\.[0-9]+)?)?)\\s*(?:lpa|lakhs?|lac|lacs)",
        Pattern.CASE_INSENSITIVE
    )
    private val numberRegex = Pattern.compile("([0-9]+(?:,[0-9]+)*(?:\\.[0-9]+)?)")
    private val prefixStripRegex = Regex(
        "^(?:cost\\s*to\\s*company|total\\s*ctc|\\bctc\\b|gross\\s*salary|gross|salary|stipend|package|remuneration)[\\s:=-]*",
        RegexOption.IGNORE_CASE
    )

    fun cleanCtcText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val rawLower = raw.lowercase(Locale.ROOT).trim()

        if (rejectKeywords.any { rawLower.contains(it) }) {
            val hasExplicitAmount = Regex("\\b(?:lpa|lakhs?|inr|usd|stipend)\\b|\\b(?:\\d{6,}|\\d+(?:\\.\\d+)?\\s*(?:lpa|lakhs?))\\b")
                .containsMatchIn(rawLower)
            if (!hasExplicitAmount) return ""
        }

        if (durationWordRegex.containsMatchIn(rawLower) && !salaryOrMonthlyRegex.containsMatchIn(rawLower)) {
            return ""
        }

        if (raw.none { it.isDigit() }) return ""

        val text = raw.trim().replace(prefixStripRegex, "").replace("\n", " ").trim()
        if (text.isEmpty()) return ""

        val currency = when {
            text.contains("usd", ignoreCase = true) || text.contains("$") -> "$"
            text.contains("eur", ignoreCase = true) || text.contains("€") -> "€"
            text.contains("gbp", ignoreCase = true) || text.contains("£") -> "£"
            else -> "₹"
        }

        val isMonthly = monthlyRegex.containsMatchIn("$text $raw")

        val lpaMatcher = lpaRegex.matcher(text)
        if (lpaMatcher.find()) {
            val v = lpaMatcher.group(1)?.trim() ?: ""
            return if (currency == "₹") "$currency $v LPA" else "$currency $v Lakhs"
        }

        val numMatcher = numberRegex.matcher(text)
        if (numMatcher.find()) {
            val cleanNum = (numMatcher.group(1) ?: "").replace(",", "")
            val value = cleanNum.toDoubleOrNull() ?: return ""
            if (isMonthly) {
                if (value >= 100000) {
                    val lakhs = value / 100000.0
                    val formatted = String.format(Locale.US, "%.1f", lakhs).trimEnd('0').trimEnd('.')
                    return "$currency $formatted L/m"
                } else if (value >= 1000) {
                    return "$currency ${String.format(Locale.US, "%,d", value.toLong())} /m"
                }
            } else {
                if (value >= 50000) {
                    if (currency == "$") {
                        return "$ ${String.format(Locale.US, "%,d", value.toLong())} /yr"
                    }
                    val lakhs = value / 100000.0
                    val formatted = String.format(Locale.US, "%.2f", lakhs).trimEnd('0').trimEnd('.')
                    return "₹ $formatted LPA"
                } else if (value in 1.0..150.0 && salaryKeywordRegex.containsMatchIn(raw)) {
                    val formatted = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
                    return "$currency $formatted LPA"
                }
            }
        }
        return ""
    }

    fun extractCtcFromJd(html: String?): String? {
        if (html.isNullOrBlank()) return null
        return try {
            val doc = Jsoup.parse(html)
            val candidates = mutableListOf<Pair<String, Int>>()

            for (table in doc.select("table")) {
                val rows = table.select("tr")
                if (rows.isEmpty()) continue

                for (rIdx in rows.indices) {
                    val headerCells = rows[rIdx].select("th, td")
                    val colMap = mutableMapOf<Int, Pair<String, Int>>()
                    headerCells.forEachIndexed { idx, cell ->
                        val txt = cell.text().lowercase(Locale.ROOT).trim()
                        if (txt.contains("bond") || txt.contains("service contract") ||
                            txt.contains("duration") || txt.contains("course") || txt.contains("department")
                        ) {
                            return@forEachIndexed
                        }
                        when {
                            txt.contains("cost to company per year") || txt.contains("total ctc") ||
                                txt.contains("ctc (in inr)") || txt.contains("ctc per year") ||
                                txt.contains("annual ctc") || txt.contains("ctc offered") ||
                                txt.contains("cost to company") -> colMap[idx] = "direct_ctc" to 50
                            Regex("\\bctc\\b").containsMatchIn(txt) || txt.contains("compensation") ->
                                colMap[idx] = "ctc" to 30
                            txt.contains("gross") || txt.contains("package") || txt.contains("remuneration") ||
                                txt.contains("stipend") || txt.contains("salary") || txt.contains("base salary") ->
                                colMap[idx] = "salary" to 20
                        }
                    }

                    if (colMap.isNotEmpty()) {
                        for (dIdx in rIdx + 1 until rows.size) {
                            val dataRow = rows[dIdx]
                            val rowText = dataRow.text().lowercase(Locale.ROOT)
                            if (rowText.contains("job description") || rowText.contains("selection process") ||
                                rowText.contains("eligibility") || rowText.contains("company :")
                            ) {
                                break
                            }
                            val cells = dataRow.select("td, th")
                            for ((cIdx, meta) in colMap) {
                                if (cIdx < cells.size) {
                                    val cleaned = cleanCtcText(cells[cIdx].text())
                                    if (cleaned.isNotEmpty()) {
                                        if (meta.first == "direct_ctc") return cleaned
                                        candidates.add(cleaned to meta.second)
                                    }
                                }
                            }
                        }
                        break
                    }
                }
            }
            candidates.maxByOrNull { it.second }?.first
        } catch (_: Exception) {
            null
        }
    }
}
