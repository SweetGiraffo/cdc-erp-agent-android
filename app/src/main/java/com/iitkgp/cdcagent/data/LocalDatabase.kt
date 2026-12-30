package com.iitkgp.cdcagent.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class LocalDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS companies (
                com_id TEXT NOT NULL,
                jnf_id TEXT NOT NULL,
                year TEXT NOT NULL,
                name TEXT,
                role TEXT,
                ctc TEXT DEFAULT 'View in JD',
                application_status TEXT DEFAULT 'N',
                start_date TEXT,
                end_date TEXT,
                interview_date TEXT,
                jd_url TEXT,
                details_url TEXT,
                ppt_url TEXT,
                updated_at INTEGER DEFAULT 0,
                PRIMARY KEY (com_id, jnf_id, year)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS notices (
                uid TEXT PRIMARY KEY,
                id_ TEXT,
                year TEXT,
                type TEXT,
                subject TEXT,
                company TEXT,
                time_str TEXT,
                body_html TEXT,
                attachment_url TEXT,
                has_attachment INTEGER DEFAULT 1,
                is_shortlisted INTEGER DEFAULT 0,
                shortlist_details TEXT,
                sort_key TEXT,
                updated_at INTEGER DEFAULT 0
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future migrations
    }

    fun upsertCompanies(items: List<CompanyDrive>): List<CompanyDrive> {
        if (items.isEmpty()) return emptyList()
        val db = writableDatabase
        val existingKeys = mutableSetOf<String>()
        val existingCtc = mutableMapOf<String, String>()
        db.rawQuery("SELECT com_id, jnf_id, year, ctc FROM companies", null).use { c ->
            while (c.moveToNext()) {
                val comId = c.getString(0) ?: ""
                val jnfId = c.getString(1) ?: ""
                val year = c.getString(2) ?: ""
                existingKeys.add("${comId}_${jnfId}_${year}")
                val ctc = c.getString(3) ?: ""
                if (ctc.isNotBlank() && ctc != "View in JD" && ctc.any { it.isDigit() }) {
                    existingCtc["${comId}_${jnfId}"] = ctc
                }
            }
        }
        val wasEmpty = existingKeys.isEmpty()
        val newlyAdded = mutableListOf<CompanyDrive>()
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            for (co in items) {
                val keepCtc = if (co.ctc != "View in JD" && co.ctc.any { it.isDigit() }) {
                    co.ctc
                } else {
                    existingCtc["${co.comId}_${co.jnfId}"] ?: co.ctc
                }
                if (!wasEmpty && !existingKeys.contains(co.key)) {
                    newlyAdded.add(co.copy(ctc = keepCtc))
                }
                val values = ContentValues().apply {
                    put("com_id", co.comId)
                    put("jnf_id", co.jnfId)
                    put("year", co.year)
                    put("name", co.name)
                    put("role", co.role)
                    put("ctc", keepCtc)
                    put("application_status", co.applicationStatus)
                    put("start_date", co.startDate)
                    put("end_date", co.endDate)
                    put("interview_date", co.interviewDate)
                    put("jd_url", co.jdUrl)
                    put("details_url", co.detailsUrl)
                    put("ppt_url", co.pptUrl)
                    put("updated_at", now)
                }
                db.insertWithOnConflict("companies", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return newlyAdded
    }

    fun updateCompanyCtc(comId: String, jnfId: String, year: String, ctc: String) {
        val values = ContentValues().apply { put("ctc", ctc) }
        writableDatabase.update(
            "companies",
            values,
            "com_id=? AND jnf_id=? AND year=?",
            arrayOf(comId, jnfId, year)
        )
    }

    fun markCompanyApplied(comId: String, jnfId: String, year: String) {
        val values = ContentValues().apply { put("application_status", "Y") }
        writableDatabase.update(
            "companies",
            values,
            "com_id=? AND jnf_id=? AND year=?",
            arrayOf(comId, jnfId, year)
        )
    }

    fun getCompanies(): List<CompanyDrive> {
        val result = mutableListOf<CompanyDrive>()
        readableDatabase.rawQuery(
            "SELECT com_id, jnf_id, year, name, role, ctc, application_status, start_date, end_date, interview_date, jd_url, details_url, ppt_url FROM companies ORDER BY application_status ASC, end_date DESC, name ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    CompanyDrive(
                        comId = c.getString(0) ?: "",
                        jnfId = c.getString(1) ?: "",
                        year = c.getString(2) ?: "",
                        name = c.getString(3) ?: "",
                        role = c.getString(4) ?: "",
                        ctc = c.getString(5) ?: "View in JD",
                        applicationStatus = c.getString(6) ?: "N",
                        startDate = c.getString(7) ?: "",
                        endDate = c.getString(8) ?: "",
                        interviewDate = c.getString(9) ?: "",
                        jdUrl = c.getString(10) ?: "",
                        detailsUrl = c.getString(11) ?: "",
                        pptUrl = c.getString(12) ?: ""
                    )
                )
            }
        }
        return result
    }

    fun upsertNotices(items: List<CdcNotice>): List<CdcNotice> {
        if (items.isEmpty()) return emptyList()
        val db = writableDatabase
        val existingUids = mutableSetOf<String>()
        val existingBodies = mutableMapOf<String, String>()
        db.rawQuery("SELECT uid, body_html FROM notices", null).use { c ->
            while (c.moveToNext()) {
                val uid = c.getString(0) ?: ""
                existingUids.add(uid)
                val body = c.getString(1) ?: ""
                if (body.isNotBlank()) existingBodies[uid] = body
            }
        }
        val wasEmpty = existingUids.isEmpty()
        val newlyAdded = mutableListOf<CdcNotice>()
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            for (n in items) {
                val bodyToStore = if (n.bodyHtml.isNotBlank()) n.bodyHtml else (existingBodies[n.uid] ?: "")
                if (!wasEmpty && !existingUids.contains(n.uid)) {
                    newlyAdded.add(n.copy(bodyHtml = bodyToStore))
                }
                val values = ContentValues().apply {
                    put("uid", n.uid)
                    put("id_", n.id)
                    put("year", n.year)
                    put("type", n.type)
                    put("subject", n.subject)
                    put("company", n.company)
                    put("time_str", n.timeStr)
                    put("body_html", bodyToStore)
                    put("attachment_url", n.attachmentUrl)
                    put("has_attachment", if (n.hasAttachment) 1 else 0)
                    put("is_shortlisted", if (n.isShortlisted) 1 else 0)
                    put("shortlist_details", n.shortlistDetails)
                    put("sort_key", n.sortKey())
                    put("updated_at", now)
                }
                db.insertWithOnConflict("notices", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            // Strictly keep top 100 latest notifications
            db.execSQL(
                """
                DELETE FROM notices WHERE uid NOT IN (
                    SELECT uid FROM notices
                    ORDER BY sort_key DESC, CAST(id_ AS INTEGER) DESC
                    LIMIT 100
                )
                """.trimIndent()
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return newlyAdded
    }

    fun updateNoticeBody(uid: String, bodyHtml: String) {
        val values = ContentValues().apply { put("body_html", bodyHtml) }
        writableDatabase.update("notices", values, "uid=?", arrayOf(uid))
    }

    fun getNoticeBody(uid: String): String {
        readableDatabase.rawQuery(
            "SELECT body_html FROM notices WHERE uid=? LIMIT 1",
            arrayOf(uid)
        ).use { c ->
            return if (c.moveToFirst()) c.getString(0) ?: "" else ""
        }
    }

    fun getNotices(): List<CdcNotice> {
        val result = mutableListOf<CdcNotice>()
        // Omit heavy body_html blobs from list queries for silky-smooth scrolling and low memory
        readableDatabase.rawQuery(
            """
            SELECT uid, id_, year, type, subject, company, time_str, attachment_url, has_attachment, is_shortlisted, shortlist_details
            FROM notices
            ORDER BY sort_key DESC, CAST(id_ AS INTEGER) DESC
            LIMIT 100
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    CdcNotice(
                        uid = c.getString(0) ?: "",
                        id = c.getString(1) ?: "",
                        year = c.getString(2) ?: "",
                        type = c.getString(3) ?: "",
                        subject = c.getString(4) ?: "",
                        company = c.getString(5) ?: "",
                        timeStr = c.getString(6) ?: "",
                        bodyHtml = "",
                        attachmentUrl = c.getString(7) ?: "",
                        hasAttachment = c.getInt(8) != 0,
                        isShortlisted = c.getInt(9) != 0,
                        shortlistDetails = c.getString(10) ?: ""
                    )
                )
            }
        }
        return result
    }

    fun clearCompaniesAndNotices() {
        writableDatabase.delete("companies", null, null)
        writableDatabase.delete("notices", null, null)
    }

    companion object {
        private const val DB_NAME = "cdc_erp_agent.db"
        private const val DB_VERSION = 1
    }
}
