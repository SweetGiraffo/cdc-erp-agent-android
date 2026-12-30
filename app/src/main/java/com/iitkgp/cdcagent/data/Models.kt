package com.iitkgp.cdcagent.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class UserProfile(
    val rollNumber: String,
    val studentName: String = "",
    val erpPassword: String = "",
    val gmailAddress: String = "",
    val gmailAppPassword: String = "",
    val securityAnswers: Map<String, String> = emptyMap(),
    val ssoToken: String = "",
    val sessionCookiesJson: String = "",
    val lastSyncTime: String = ""
) {
    val hasAutoOtp: Boolean get() = gmailAddress.isNotBlank() && gmailAppPassword.replace(" ", "").length >= 12
}

data class CompanyDrive(
    val comId: String,
    val jnfId: String,
    val year: String,
    val name: String,
    val role: String,
    val ctc: String = "View in JD",
    val applicationStatus: String = "N",
    val startDate: String = "",
    val endDate: String = "",
    val interviewDate: String = "",
    val jdUrl: String = "",
    val detailsUrl: String = "",
    val pptUrl: String = ""
) {
    val isApplied: Boolean get() = applicationStatus.equals("Y", ignoreCase = true)
    val key: String get() = "${comId}_${jnfId}_${year}"

    /**
     * Dynamically evaluated against the latest synced endDate in IST (Asia/Kolkata).
     * Never persisted as a flag, so if a company extends or updates its deadline on ERP,
     * the next sync automatically re-enables the Apply button.
     */
    fun isDeadlinePassed(nowIst: LocalDateTime = LocalDateTime.now(IST_ZONE)): Boolean {
        val raw = endDate.trim()
        if (raw.isEmpty() || raw.equals("N/A", ignoreCase = true) || raw == "-") return false
        val parsed = parseDeadline(raw) ?: return false
        return nowIst.isAfter(parsed)
    }

    val isOpenForApply: Boolean get() = !isApplied && !isDeadlinePassed()

    companion object {
        private val IST_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")
        private val DATE_TIME_FORMATS = listOf(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
        )
        private val DATE_ONLY_FORMATS = listOf(
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy")
        )

        fun parseDeadline(raw: String): LocalDateTime? {
            for (fmt in DATE_TIME_FORMATS) {
                try {
                    return LocalDateTime.parse(raw, fmt)
                } catch (_: Exception) {
                }
            }
            for (fmt in DATE_ONLY_FORMATS) {
                try {
                    return LocalDate.parse(raw, fmt).atTime(23, 59, 59)
                } catch (_: Exception) {
                }
            }
            return null
        }
    }
}

data class CdcNotice(
    val uid: String,
    val id: String,
    val year: String,
    val type: String,
    val subject: String,
    val company: String,
    val timeStr: String,
    val bodyHtml: String = "",
    val attachmentUrl: String = "",
    val hasAttachment: Boolean = true,
    val isShortlisted: Boolean = false,
    val shortlistDetails: String = ""
) {
    fun sortKey(): String {
        if (timeStr.length >= 15) {
            // DD-MM-YYYY HH:MM -> YYYYMMDDHH:MM
            return timeStr.substring(6, 10) +
                timeStr.substring(3, 5) +
                timeStr.substring(0, 2) +
                timeStr.substring(11, 16)
        }
        return "000000000000"
    }

    val numericId: Int get() = id.toIntOrNull() ?: 0
}

data class OtpChallenge(
    val rollNumber: String,
    val question: String,
    val answerUsed: String,
    val sessionToken: String,
    val password: String
)

enum class AppTab(val label: String) {
    DRIVES("DRIVES"),
    NOTICES("NOTICES"),
    CVS("CVs"),
    ACCOUNT("ACCOUNT")
}
