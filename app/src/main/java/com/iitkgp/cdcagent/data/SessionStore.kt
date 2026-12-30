package com.iitkgp.cdcagent.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

class SessionStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("cdc_erp_agent_prefs", Context.MODE_PRIVATE)

    fun saveProfile(profile: UserProfile) {
        val answersJson = JSONObject()
        profile.securityAnswers.forEach { (k, v) -> answersJson.put(k, v) }
        prefs.edit()
            .putString(KEY_ROLL, profile.rollNumber.trim().uppercase())
            .putString(KEY_NAME, profile.studentName)
            .putString(KEY_PASSWORD, profile.erpPassword)
            .putString(KEY_GMAIL, profile.gmailAddress.trim())
            .putString(KEY_GMAIL_APP_PWD, profile.gmailAppPassword.replace(" ", "").trim())
            .putString(KEY_ANSWERS, answersJson.toString())
            .putString(KEY_SSO_TOKEN, profile.ssoToken)
            .putString(KEY_COOKIES, profile.sessionCookiesJson)
            .putString(KEY_LAST_SYNC, profile.lastSyncTime)
            .apply()
    }

    fun getProfile(): UserProfile? {
        val roll = prefs.getString(KEY_ROLL, null)?.trim()?.uppercase() ?: return null
        if (roll.isEmpty()) return null
        val answersStr = prefs.getString(KEY_ANSWERS, "{}") ?: "{}"
        val answers = mutableMapOf<String, String>()
        try {
            val obj = JSONObject(answersStr)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                answers[k] = obj.optString(k, "")
            }
        } catch (_: Exception) {
        }
        return UserProfile(
            rollNumber = roll,
            studentName = prefs.getString(KEY_NAME, "") ?: "",
            erpPassword = prefs.getString(KEY_PASSWORD, "") ?: "",
            gmailAddress = prefs.getString(KEY_GMAIL, "") ?: "",
            gmailAppPassword = prefs.getString(KEY_GMAIL_APP_PWD, "") ?: "",
            securityAnswers = answers,
            ssoToken = prefs.getString(KEY_SSO_TOKEN, "") ?: "",
            sessionCookiesJson = prefs.getString(KEY_COOKIES, "") ?: "",
            lastSyncTime = prefs.getString(KEY_LAST_SYNC, "") ?: ""
        )
    }

    fun updateSession(ssoToken: String, cookiesJson: String) {
        prefs.edit()
            .putString(KEY_SSO_TOKEN, ssoToken)
            .putString(KEY_COOKIES, cookiesJson)
            .apply()
    }

    fun clearSessionOnly() {
        prefs.edit()
            .putString(KEY_SSO_TOKEN, "")
            .putString(KEY_COOKIES, "")
            .apply()
    }

    fun updateLastSync(timestamp: String) {
        prefs.edit().putString(KEY_LAST_SYNC, timestamp).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_ROLL = "roll_number"
        private const val KEY_NAME = "student_name"
        private const val KEY_PASSWORD = "erp_password"
        private const val KEY_GMAIL = "gmail_address"
        private const val KEY_GMAIL_APP_PWD = "gmail_app_password"
        private const val KEY_ANSWERS = "security_answers"
        private const val KEY_SSO_TOKEN = "sso_token"
        private const val KEY_COOKIES = "session_cookies"
        private const val KEY_LAST_SYNC = "last_sync_time"
    }
}
