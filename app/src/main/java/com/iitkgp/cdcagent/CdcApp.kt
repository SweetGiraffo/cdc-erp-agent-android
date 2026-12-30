package com.iitkgp.cdcagent

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.iitkgp.cdcagent.data.LocalDatabase
import com.iitkgp.cdcagent.data.SessionStore
import com.iitkgp.cdcagent.network.ErpClient
import com.iitkgp.cdcagent.sync.ErpSyncWorker
import java.util.concurrent.TimeUnit

class CdcApp : Application() {
    lateinit var sessionStore: SessionStore
        private set
    lateinit var localDb: LocalDatabase
        private set
    lateinit var erpClient: ErpClient
        private set

    override fun onCreate() {
        super.onCreate()
        sessionStore = SessionStore(this)
        localDb = LocalDatabase(this)
        erpClient = ErpClient(sessionStore)
        createNotificationChannel()
        scheduleBackgroundSync()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_SHORTLIST,
                    "CDC Shortlist Hits",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "High-priority alerts when a notice mentions your roll number or name."
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_NOTICES,
                    "New CDC Notices",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts with full notice content preview whenever a new notice is posted."
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_COMPANIES,
                    "New CDC Company Drives",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts whenever a new company opens for placement or internship."
                }
            )
        }
    }

    private fun scheduleBackgroundSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        // Android minimum periodic interval is 15 minutes
        val work = PeriodicWorkRequestBuilder<ErpSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "erp_background_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            work
        )
    }

    companion object {
        const val CHANNEL_SHORTLIST = "cdc_shortlist_alerts"
        const val CHANNEL_NOTICES = "cdc_notice_alerts"
        const val CHANNEL_COMPANIES = "cdc_company_alerts"
    }
}
