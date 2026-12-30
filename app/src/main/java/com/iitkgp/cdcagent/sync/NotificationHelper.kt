package com.iitkgp.cdcagent.sync

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.iitkgp.cdcagent.CdcApp
import com.iitkgp.cdcagent.MainActivity
import com.iitkgp.cdcagent.data.CdcNotice
import com.iitkgp.cdcagent.data.CompanyDrive
import org.jsoup.Jsoup

object NotificationHelper {

    fun notifyNewNotices(context: Context, newNotices: List<CdcNotice>) {
        if (newNotices.isEmpty()) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Show up to 5 individual expanded notifications so user sees contents without spam
        newNotices.take(5).forEachIndexed { idx, notice ->
            val channelId = if (notice.isShortlisted) CdcApp.CHANNEL_SHORTLIST else CdcApp.CHANNEL_NOTICES
            val titlePrefix = if (notice.isShortlisted) "SHORTLIST HIT: " else "NEW NOTICE: "
            val companyPart = if (notice.company.isNotBlank()) "${notice.company} — " else ""
            val title = "$titlePrefix$companyPart${notice.subject.ifBlank { notice.type }}"

            val plainBody = if (notice.bodyHtml.isNotBlank()) {
                Jsoup.parse(notice.bodyHtml).text().replace(Regex("\\s+"), " ").trim()
            } else {
                listOf(notice.type, notice.company, notice.subject, notice.timeStr)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
            }

            val preview = plainBody.take(500).ifBlank { "Tap to read notice announcement." }
            val shortText = preview.take(110)

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_TAB, "NOTICES")
            }
            val pi = PendingIntent.getActivity(
                context,
                2000 + notice.numericId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentTitle(title)
                .setContentText(shortText)
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText("$preview\n\nPosted: ${notice.timeStr}")
                        .setSummaryText(notice.type.ifBlank { "CDC NOTICE" })
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()

            nm.notify(2000 + idx + (notice.numericId % 500), notification)
        }
    }

    fun notifyNewCompanies(context: Context, newCompanies: List<CompanyDrive>) {
        if (newCompanies.isEmpty()) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "OPEN")
        }
        val pi = PendingIntent.getActivity(
            context,
            3000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (newCompanies.size <= 3) {
            newCompanies.forEachIndexed { idx, co ->
                val ctcPart = if (co.ctc.isNotBlank() && co.ctc != "View in JD") " | ${co.ctc}" else ""
                val duePart = if (co.endDate.isNotBlank()) "\nDeadline: ${co.endDate}" else ""
                val notification = NotificationCompat.Builder(context, CdcApp.CHANNEL_COMPANIES)
                    .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                    .setContentTitle("NEW DRIVE: ${co.name}")
                    .setContentText("${co.role}$ctcPart")
                    .setStyle(
                        NotificationCompat.BigTextStyle()
                            .bigText("Role: ${co.role}$ctcPart$duePart")
                            .setSummaryText("CDC PLACEMENT")
                    )
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build()
                nm.notify(3100 + idx + (co.comId.hashCode() and 0x1FF), notification)
            }
        } else {
            val lines = newCompanies.take(6).joinToString("\n") { "• ${it.name} — ${it.role}" }
            val more = if (newCompanies.size > 6) "\n+${newCompanies.size - 6} more" else ""
            val notification = NotificationCompat.Builder(context, CdcApp.CHANNEL_COMPANIES)
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setContentTitle("${newCompanies.size} NEW CDC DRIVES OPEN")
                .setContentText(newCompanies.take(2).joinToString(", ") { it.name })
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText("$lines$more")
                        .setSummaryText("CDC PLACEMENT")
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(3001, notification)
        }
    }

    const val EXTRA_OPEN_TAB = "extra_open_tab"
}
