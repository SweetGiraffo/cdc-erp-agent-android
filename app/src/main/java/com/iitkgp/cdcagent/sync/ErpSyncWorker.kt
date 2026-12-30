package com.iitkgp.cdcagent.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.iitkgp.cdcagent.CdcApp
import com.iitkgp.cdcagent.network.GmailOtpClient
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class ErpSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? CdcApp ?: return Result.success()
        val profile = app.sessionStore.getProfile() ?: return Result.success()
        if (profile.ssoToken.isBlank() && !profile.hasAutoOtp) return Result.success()

        return try {
            app.erpClient.restoreSessionFromStore()
            var alive = profile.ssoToken.isNotBlank() && app.erpClient.pingKeepAlive()

            // If ERP session expired in background and Gmail Auto-OTP is saved, silently reconnect
            if (!alive && profile.hasAutoOtp && profile.erpPassword.isNotBlank()) {
                alive = trySilentAutoLogin(app, profile.rollNumber, profile.erpPassword, profile.gmailAddress, profile.gmailAppPassword, profile.securityAnswers)
            }
            if (!alive) return Result.success()

            // 1. Sync companies and enrich CTC for brand-new drives before notifying
            val companies = app.erpClient.fetchCompanies(profile.rollNumber)
            val newCompanies = app.localDb.upsertCompanies(companies)
            if (newCompanies.isNotEmpty()) {
                val enrichedCompanies = newCompanies.take(5).map { drive ->
                    if (drive.ctc == "View in JD" || drive.ctc.none { it.isDigit() }) {
                        try {
                            val (_, ctc) = app.erpClient.fetchJdHtml(profile.rollNumber, drive)
                            if (!ctc.isNullOrBlank()) {
                                app.localDb.updateCompanyCtc(drive.comId, drive.jnfId, drive.year, ctc)
                                drive.copy(ctc = ctc)
                            } else {
                                drive
                            }
                        } catch (_: Exception) {
                            drive
                        }
                    } else {
                        drive
                    }
                }
                val finalNewList = enrichedCompanies + newCompanies.drop(5)
                NotificationHelper.notifyNewCompanies(applicationContext, finalNewList)
            }

            // 2. Sync notices and fetch full body HTML for every brand-new notice before notifying
            val notices = app.erpClient.fetchNotices(profile.rollNumber, profile.studentName)
            val newNotices = app.localDb.upsertNotices(notices)
            if (newNotices.isNotEmpty()) {
                val enrichedNotices = newNotices.take(5).map { notice ->
                    if (notice.bodyHtml.isBlank()) {
                        try {
                            val body = app.erpClient.fetchNoticeContent(notice)
                            app.localDb.updateNoticeBody(notice.uid, body)
                            notice.copy(bodyHtml = body)
                        } catch (_: Exception) {
                            notice
                        }
                    } else {
                        notice
                    }
                }
                NotificationHelper.notifyNewNotices(applicationContext, enrichedNotices)
            }

            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM HH:mm"))
            app.sessionStore.updateLastSync(stamp)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private suspend fun trySilentAutoLogin(
        app: CdcApp,
        roll: String,
        password: String,
        gmail: String,
        appPwd: String,
        answers: Map<String, String>
    ): Boolean {
        return try {
            val knownUids = GmailOtpClient.snapshotExistingOtpUids(gmail, appPwd)
            val challenge = app.erpClient.requestOtp(roll, password, answers)
            val (otp, otpUid) = GmailOtpClient.waitForNewOtp(gmail, appPwd, knownUids)
            app.erpClient.verifyOtp(challenge, otp)
            GmailOtpClient.deleteOtpEmail(gmail, appPwd, otpUid)
            true
        } catch (_: Exception) {
            false
        }
    }
}
