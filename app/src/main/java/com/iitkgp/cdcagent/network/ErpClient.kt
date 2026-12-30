package com.iitkgp.cdcagent.network

import com.iitkgp.cdcagent.data.CdcNotice
import com.iitkgp.cdcagent.data.CompanyDrive
import com.iitkgp.cdcagent.data.OtpChallenge
import com.iitkgp.cdcagent.data.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

class ErpClient(private val sessionStore: SessionStore) {

    private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()

    private val cookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val host = url.host
            val list = cookieStore.getOrPut(host) { mutableListOf() }
            synchronized(list) {
                for (newCookie in cookies) {
                    list.removeAll { it.name == newCookie.name && it.path == newCookie.path }
                    list.add(newCookie)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val result = mutableListOf<Cookie>()
            cookieStore.forEach { (host, cookies) ->
                if (url.host == host || url.host.endsWith(".$host")) {
                    synchronized(cookies) {
                        result.addAll(cookies)
                    }
                }
            }
            return result
        }
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request().newBuilder()
                .header("User-Agent", USER_AGENT)
                .header("Referer", HOMEPAGE_URL)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .build()
            chain.proceed(req)
        }
        .build()

    @Volatile
    var ssoToken: String = ""
        private set

    init {
        restoreSessionFromStore()
    }

    fun restoreSessionFromStore() {
        val profile = sessionStore.getProfile() ?: return
        ssoToken = profile.ssoToken
        if (profile.sessionCookiesJson.isNotBlank()) {
            try {
                val arr = JSONArray(profile.sessionCookiesJson)
                val erpUrl = BASE_URL.toHttpUrl()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val name = obj.optString("name")
                    val value = obj.optString("value")
                    val domain = obj.optString("domain", "erp.iitkgp.ac.in")
                    if (name.isNotBlank()) {
                        val cookie = Cookie.Builder()
                            .name(name)
                            .value(value)
                            .domain(domain.removePrefix("."))
                            .path(obj.optString("path", "/"))
                            .build()
                        cookieJar.saveFromResponse(erpUrl, listOf(cookie))
                    }
                }
            } catch (_: Exception) {
            }
        }
        if (ssoToken.isNotBlank()) {
            setSsoCookie(ssoToken)
        }
    }

    private fun setSsoCookie(token: String) {
        val cookie = Cookie.Builder()
            .name("ssoToken")
            .value(token)
            .domain("erp.iitkgp.ac.in")
            .path("/")
            .build()
        cookieJar.saveFromResponse(BASE_URL.toHttpUrl(), listOf(cookie))
    }

    private fun serializeCookies(): String {
        val arr = JSONArray()
        cookieStore.forEach { (host, cookies) ->
            synchronized(cookies) {
                for (c in cookies) {
                    val obj = JSONObject()
                    obj.put("name", c.name)
                    obj.put("value", c.value)
                    obj.put("domain", host)
                    obj.put("path", c.path)
                    arr.put(obj)
                }
            }
        }
        return arr.toString()
    }

    suspend fun clearActiveSessions(rollNumber: String) = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("user_code", rollNumber.trim().uppercase())
            .build()
        val req = Request.Builder().url(CLEAR_ALL_SESSIONS_URL).post(body).build()
        try {
            client.newCall(req).execute().close()
        } catch (_: Exception) {
        }
    }

    suspend fun discoverSecurityQuestions(rollNumber: String, maxAttempts: Int = 20): List<String> =
        withContext(Dispatchers.IO) {
            val roll = rollNumber.trim().uppercase()
            if (roll.isEmpty()) throw IOException("Roll number is required.")
            val questions = mutableListOf<String>()
            repeat(maxAttempts) {
                val body = FormBody.Builder().add("user_id", roll).build()
                val req = Request.Builder().url(SECRET_QUESTION_URL).post(body).build()
                client.newCall(req).execute().use { resp ->
                    val q = resp.body?.string()?.trim() ?: ""
                    if (q.equals("FALSE", ignoreCase = true)) {
                        throw IOException("Invalid roll number '$roll' (ERP returned FALSE).")
                    }
                    if (q.isNotBlank() && !questions.contains(q)) {
                        questions.add(q)
                    }
                }
                if (questions.size >= 3) return@withContext questions
                Thread.sleep(120)
            }
            if (questions.isEmpty()) {
                throw IOException("Could not fetch security questions from ERP.")
            }
            questions
        }

    fun resolveAnswerForQuestion(question: String, savedAnswers: Map<String, String>): String {
        val qClean = question.trim().lowercase()
        savedAnswers.entries.firstOrNull {
            it.key.trim().lowercase() == qClean && it.value.isNotBlank()
        }?.let { return it.value.trim() }

        savedAnswers.entries.firstOrNull {
            val k = it.key.trim().lowercase()
            (k.contains(qClean) || qClean.contains(k)) && it.value.isNotBlank()
        }?.let { return it.value.trim() }

        return savedAnswers.values.firstOrNull { it.isNotBlank() }?.trim() ?: ""
    }

    suspend fun requestOtp(
        rollNumber: String,
        password: String,
        savedAnswers: Map<String, String>,
        fallbackAnswer: String = ""
    ): OtpChallenge = withContext(Dispatchers.IO) {
        val roll = rollNumber.trim().uppercase()
        cookieStore.clear()
        clearActiveSessions(roll)

        // Step 1: Capture sessionToken
        val homeReq = Request.Builder().url(HOMEPAGE_URL).get().build()
        var sessionToken = ""
        client.newCall(homeReq).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            val html = resp.body?.string() ?: ""
            val matcher = Pattern.compile("[?&]sessionToken=([^&]+)").matcher(finalUrl)
            if (matcher.find()) {
                sessionToken = matcher.group(1) ?: ""
            } else {
                val doc = Jsoup.parse(html)
                sessionToken = doc.getElementById("sessionToken")?.attr("value") ?: ""
            }
        }

        // Step 2: Fetch rotating security question
        val qBody = FormBody.Builder().add("user_id", roll).build()
        val qReq = Request.Builder().url(SECRET_QUESTION_URL).post(qBody).build()
        val question = client.newCall(qReq).execute().use { resp ->
            resp.body?.string()?.trim() ?: ""
        }
        if (question.isBlank() || question.equals("FALSE", ignoreCase = true)) {
            throw IOException("Invalid roll number or ERP returned FALSE for '$roll'.")
        }

        val answer = resolveAnswerForQuestion(question, savedAnswers)
            .ifBlank { fallbackAnswer.trim() }
        if (answer.isBlank()) {
            throw IOException("No security answer configured for question: '$question'")
        }

        // Step 3: Request email OTP
        val otpBody = FormBody.Builder()
            .add("user_id", roll)
            .add("password", password.trim())
            .add("answer", answer)
            .add("typeee", "SI")
            .add("sessionToken", sessionToken)
            .add("requestedUrl", HOMEPAGE_URL)
            .build()
        val otpReq = Request.Builder().url(OTP_URL).post(otpBody).build()
        val otpRespText = client.newCall(otpReq).execute().use { it.body?.string() ?: "" }
        val msg = try {
            JSONObject(otpRespText).optString("msg", otpRespText)
        } catch (_: Exception) {
            otpRespText
        }
        val msgUpper = msg.uppercase()
        if (msgUpper.contains("MISMATCH") || msgUpper.contains("INVALID") || msgUpper.contains("WRONG")) {
            throw IOException("ERP error requesting OTP: $msg")
        }

        OtpChallenge(
            rollNumber = roll,
            question = question,
            answerUsed = answer,
            sessionToken = sessionToken,
            password = password.trim()
        )
    }

    suspend fun verifyOtp(challenge: OtpChallenge, otp: String): String = withContext(Dispatchers.IO) {
        val otpClean = otp.trim()
        if (otpClean.isEmpty()) throw IOException("OTP cannot be empty.")

        val body = FormBody.Builder()
            .add("user_id", challenge.rollNumber)
            .add("password", challenge.password)
            .add("answer", challenge.answerUsed)
            .add("typeee", "SI")
            .add("sessionToken", challenge.sessionToken)
            .add("requestedUrl", HOMEPAGE_URL)
            .add("email_otp", otpClean)
            .build()

        var token = ""
        var lastError = ""
        for (attempt in 0 until 2) {
            val req = Request.Builder().url(LOGIN_URL).post(body).build()
            client.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                val html = resp.body?.string() ?: ""
                val lower = html.lowercase()

                if (lower.contains("otp mismatch") || lower.contains("email otp mismatch") ||
                    lower.contains("error:email otp")
                ) {
                    throw IOException("Invalid or expired OTP. Request a fresh OTP and try again.")
                }

                // Check final URL and prior redirect responses for ssoToken
                val urlMatcher = Pattern.compile("[?&]ssoToken=([^&]+)").matcher(finalUrl)
                if (urlMatcher.find()) {
                    token = urlMatcher.group(1) ?: ""
                }
                if (token.isBlank()) {
                    var prior = resp.priorResponse
                    while (prior != null && token.isBlank()) {
                        val loc = prior.header("Location") ?: ""
                        val m = Pattern.compile("[?&]ssoToken=([^&]+)").matcher(loc)
                        if (m.find()) {
                            token = m.group(1) ?: ""
                        }
                        prior = prior.priorResponse
                    }
                }
                if (token.isBlank()) {
                    token = cookieJar.loadForRequest(BASE_URL.toHttpUrl())
                        .firstOrNull { it.name == "ssoToken" }?.value ?: ""
                }
                if (token.isNotBlank()) return@use

                if (attempt == 0) {
                    clearActiveSessions(challenge.rollNumber)
                    Thread.sleep(600)
                } else {
                    val doc = Jsoup.parse(html)
                    val errText = doc.getElementById("errorMsg")?.text()?.trim()
                        ?: doc.select("font[color=red]").text().trim()
                    lastError = when {
                        lower.contains("password") && lower.contains("mismatch") ->
                            "Password mismatch returned by ERP."
                        errText.isNotBlank() -> "ERP rejected login: $errText"
                        else -> "ERP rejected login. OTP may be invalid, expired, or already used."
                    }
                }
            }
            if (token.isNotBlank()) break
        }

        if (token.isBlank()) {
            throw IOException(lastError.ifBlank { "Login failed: no SSO token received from ERP." })
        }

        ssoToken = token
        setSsoCookie(token)
        sessionStore.updateSession(token, serializeCookies())
        token
    }

    private fun initTpStudent() {
        if (ssoToken.isBlank()) return
        setSsoCookie(ssoToken)
        val body = FormBody.Builder()
            .add("ssoToken", ssoToken)
            .add("menu_id", "11")
            .add("module_id", "26")
            .build()
        val req = Request.Builder().url(TPSTUDENT_URL).post(body).build()
        try {
            client.newCall(req).execute().close()
        } catch (_: Exception) {
        }
    }

    suspend fun pingKeepAlive(): Boolean = withContext(Dispatchers.IO) {
        if (ssoToken.isBlank()) return@withContext false
        setSsoCookie(ssoToken)
        return@withContext try {
            val req = Request.Builder().url(WELCOMEPAGE_URL).get().build()
            client.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url.toString().lowercase()
                val text = resp.body?.string()?.lowercase() ?: ""
                val alive = resp.isSuccessful &&
                    !finalUrl.contains("logout") &&
                    !finalUrl.contains("ssoadministration") &&
                    !text.contains("checking idle time")
                if (alive) {
                    initTpStudent()
                    sessionStore.updateSession(ssoToken, serializeCookies())
                }
                alive
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun fetchCompanies(rollNumber: String): List<CompanyDrive> = withContext(Dispatchers.IO) {
        if (ssoToken.isBlank()) throw IOException("Not logged in to ERP.")
        initTpStudent()

        val ts = System.currentTimeMillis()
        val url = "$BASE_URL/TrainingPlacementSSO/ERPMonitoring.htm?action=fetchData&jqqueryid=37&_search=false&nd=$ts&rows=500&page=1&sidx=&sord=asc&totalrows=500"
        val req = Request.Builder().url(url).get().build()
        val xml = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("ERP returned HTTP ${resp.code}")
            resp.body?.string() ?: ""
        }

        val lower = xml.lowercase()
        if (!xml.contains("<row") && (lower.contains("logout") || lower.contains("checking idle time") || lower.contains("session"))) {
            throw IOException("ERP session expired. Please sign in again.")
        }

        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val rows = doc.select("row")
        val tpPattern = Pattern.compile("""TPJNFView\s*\(\s*["']([^"']+)["']\s*,\s*["']([^"']+)["']\s*,\s*["']([^"']+)["']\s*\)""")
        val companies = mutableListOf<CompanyDrive>()
        val roll = rollNumber.trim().uppercase()

        for (row in rows) {
            val cells = row.select("cell")
            if (cells.size < 12) continue

            val rawName = cells[0].text()
            val companyName = if (rawName.contains("<") && rawName.contains(">")) {
                Jsoup.parse(rawName).text().trim()
            } else {
                rawName.trim()
            }

            val rawRole = cells[3].text()
            var role = rawRole.trim()
            var jnfId = ""
            var comId = ""
            var year = ""

            val roleDoc = Jsoup.parse(rawRole)
            val anchor = roleDoc.selectFirst("a")
            if (anchor != null) {
                role = anchor.text().trim()
                val m = tpPattern.matcher(anchor.attr("onclick"))
                if (m.find()) {
                    jnfId = m.group(1) ?: ""
                    comId = m.group(2) ?: ""
                    year = m.group(3) ?: ""
                }
            } else {
                val m = tpPattern.matcher(rawRole)
                if (m.find()) {
                    jnfId = m.group(1) ?: ""
                    comId = m.group(2) ?: ""
                    year = m.group(3) ?: ""
                }
            }

            val status = cells[8].text().trim().uppercase().ifBlank { "N" }
            val startDate = cells[9].text().trim()
            val endDate = cells[10].text().trim()
            val interviewDate = cells[11].text().trim()

            companies.add(
                CompanyDrive(
                    comId = comId,
                    jnfId = jnfId,
                    year = year,
                    name = companyName,
                    role = role,
                    ctc = "View in JD",
                    applicationStatus = status,
                    startDate = startDate,
                    endDate = endDate,
                    interviewDate = interviewDate,
                    jdUrl = "$BASE_URL/TrainingPlacementSSO/TPJNFView.jsp?jnf_id=$jnfId&com_id=$comId&yop=$year&user_type=SU&rollno=$roll",
                    detailsUrl = "$BASE_URL/TrainingPlacementSSO/TPComView.jsp?yop=$year&com_id=$comId&user_type=SU",
                    pptUrl = "$BASE_URL/TrainingPlacementSSO/AdmFilePDF.htm?type=PPT&year=$year&com_id=$comId"
                )
            )
        }
        sessionStore.updateSession(ssoToken, serializeCookies())
        companies
    }

    suspend fun fetchJdHtml(rollNumber: String, drive: CompanyDrive): Pair<String, String?> =
        withContext(Dispatchers.IO) {
            if (ssoToken.isBlank()) throw IOException("Not logged in to ERP.")
            initTpStudent()
            val roll = rollNumber.trim().uppercase()
            val year = drive.year.ifBlank { "2026-2027" }
            val url = "$BASE_URL/TrainingPlacementSSO/TPJNFView.jsp?jnf_id=${drive.jnfId}&com_id=${drive.comId}&yop=$year&user_type=SU&rollno=$roll"
            val req = Request.Builder().url(url).get().build()
            val html = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("ERP returned HTTP ${resp.code}")
                resp.body?.string() ?: ""
            }
            val lower = html.take(400).lowercase()
            if (lower.contains("checking idle time") || lower.contains("logoutmsg")) {
                throw IOException("ERP session expired. Please sign in again.")
            }
            val ctc = CtcParser.extractCtcFromJd(html)
            html to ctc
        }

    suspend fun fetchNotices(rollNumber: String, studentName: String): List<CdcNotice> =
        withContext(Dispatchers.IO) {
            if (ssoToken.isBlank()) throw IOException("Not logged in to ERP.")
            initTpStudent()
            try {
                client.newCall(Request.Builder().url(NOTICEBOARD_URL).get().build()).execute().close()
            } catch (_: Exception) {
            }

            val ts = System.currentTimeMillis()
            val url = "$BASE_URL/TrainingPlacementSSO/ERPMonitoring.htm?action=fetchData&jqqueryid=54&_search=false&nd=$ts&rows=300&page=1&sidx=&sord=desc&totalrows=300"
            val req = Request.Builder().url(url).get().build()
            val xml = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("ERP returned HTTP ${resp.code}")
                resp.body?.string() ?: ""
            }
            val lower = xml.lowercase()
            if (!xml.contains("<row") && (lower.contains("logout") || lower.contains("checking idle time"))) {
                throw IOException("ERP session expired. Please sign in again.")
            }

            val doc = Jsoup.parse(xml, "", Parser.xmlParser())
            val rows = doc.select("row")
            val userRollLower = rollNumber.trim().lowercase()
            val userNameLower = studentName.trim().lowercase()
            val parsed = mutableListOf<CdcNotice>()

            for ((idx, row) in rows.withIndex()) {
                val cells = row.select("cell")
                if (cells.size < 4) continue
                val id = cells[0].text().trim()
                val type = cells.getOrNull(1)?.text()?.trim() ?: ""
                val subject = cells.getOrNull(2)?.text()?.trim() ?: ""
                val company = cells.getOrNull(3)?.text()?.trim() ?: ""
                val timeStr = cells.getOrNull(6)?.text()?.trim() ?: ""
                var year = "2026-2027"
                val c7 = cells.getOrNull(7)?.text() ?: ""
                if (c7.contains("\"")) {
                    year = c7.split("\"").getOrNull(1)?.trim() ?: year
                }
                val uid = "${id}_${year}"
                val attachmentUrl = "$BASE_URL/TrainingPlacementSSO/AdmFilePDF.htm?type=NOTICE&year=$year&id=$id"

                var bodyHtml = ""
                if (idx < 10) {
                    bodyHtml = try {
                        fetchNoticeContentInternal(year, id)
                    } catch (_: Exception) {
                        ""
                    }
                }
                val bodyLower = bodyHtml.lowercase()
                val isShortlisted = bodyLower.isNotBlank() && (
                    (userRollLower.isNotBlank() && bodyLower.contains(userRollLower)) ||
                        (userNameLower.length > 3 && bodyLower.contains(userNameLower))
                    )
                parsed.add(
                    CdcNotice(
                        uid = uid,
                        id = id,
                        year = year,
                        type = type,
                        subject = subject,
                        company = company,
                        timeStr = timeStr,
                        bodyHtml = bodyHtml,
                        attachmentUrl = attachmentUrl,
                        hasAttachment = true,
                        isShortlisted = isShortlisted,
                        shortlistDetails = if (isShortlisted) "Mentioned in notice" else ""
                    )
                )
            }

            parsed.sortWith(compareByDescending<CdcNotice> { it.sortKey() }.thenByDescending { it.numericId })
            sessionStore.updateSession(ssoToken, serializeCookies())
            parsed.take(100)
        }

    private fun fetchNoticeContentInternal(year: String, id: String): String {
        val url = "$BASE_URL/TrainingPlacementSSO/ShowContent.jsp?year=$year&id=$id"
        val req = Request.Builder().url(url).get().build()
        return client.newCall(req).execute().use { resp ->
            val html = resp.body?.string() ?: ""
            val doc = Jsoup.parse(html)
            doc.getElementById("printableArea")?.outerHtml() ?: html
        }
    }

    suspend fun fetchNoticeContent(notice: CdcNotice): String = withContext(Dispatchers.IO) {
        if (ssoToken.isBlank()) throw IOException("Not logged in to ERP.")
        initTpStudent()
        fetchNoticeContentInternal(notice.year, notice.id)
    }

    suspend fun applyToCompany(rollNumber: String, drive: CompanyDrive, cvNum: Int): String =
        withContext(Dispatchers.IO) {
            if (ssoToken.isBlank()) throw IOException("Not logged in to ERP.")
            if (cvNum !in 1..3) throw IOException("CV must be 1, 2, or 3.")

            if (drive.isDeadlinePassed()) {
                throw IOException("Application deadline closed on ${drive.endDate}.")
            }

            initTpStudent()
            val roll = rollNumber.trim().uppercase()
            val url = "$BASE_URL/TrainingPlacementSSO/TPJNFViewAction.jsp?mode=ApplyCV$cvNum&rollno=$roll&year=${drive.year}&com_id=${drive.comId}&jnf_id=${drive.jnfId}"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string()?.lowercase() ?: ""
                if (text.contains("checking idle time") || text.contains("logoutmsg")) {
                    throw IOException("ERP session expired. Please sign in again.")
                }
                if (text.contains("some system error occurred")) {
                    throw IOException("ERP rejected application (deadline closed or ineligible).")
                }
            }
            "Applied to ${drive.name} with CV $cvNum."
        }

    suspend fun downloadBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        if (ssoToken.isBlank()) throw IOException("Not logged in to ERP.")
        initTpStudent()
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Download failed (HTTP ${resp.code})")
            val bytes = resp.body?.bytes() ?: ByteArray(0)
            if (bytes.size < 100) throw IOException("ERP returned an empty or invalid PDF.")
            bytes
        }
    }

    suspend fun downloadCvPdf(rollNumber: String, cvNum: Int): ByteArray {
        val roll = rollNumber.trim().uppercase()
        val url = "$BASE_URL/TrainingPlacementSSO/AdmFilePDF.htm?type=CV&rollno=$roll&id=$cvNum"
        return downloadBytes(url)
    }

    fun getSsoCookieHeader(): String = "ssoToken=$ssoToken"

    companion object {
        const val BASE_URL = "https://erp.iitkgp.ac.in"
        const val HOMEPAGE_URL = "$BASE_URL/IIT_ERP3/"
        const val WELCOMEPAGE_URL = "$BASE_URL/IIT_ERP3/welcome.jsp"
        const val LOGIN_URL = "$BASE_URL/SSOAdministration/auth.htm"
        const val CLEAR_ALL_SESSIONS_URL = "$BASE_URL/SSOAdministration/clearAllSessions.htm"
        const val SECRET_QUESTION_URL = "$BASE_URL/SSOAdministration/getSecurityQues.htm"
        const val OTP_URL = "$BASE_URL/SSOAdministration/getEmilOTP.htm"
        const val TPSTUDENT_URL = "$BASE_URL/TrainingPlacementSSO/TPStudent.jsp"
        const val NOTICEBOARD_URL = "$BASE_URL/TrainingPlacementSSO/Notice.jsp"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }
}
