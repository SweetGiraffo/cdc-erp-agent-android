package com.iitkgp.cdcagent.ui

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iitkgp.cdcagent.CdcApp
import com.iitkgp.cdcagent.data.AppTab
import com.iitkgp.cdcagent.data.CdcNotice
import com.iitkgp.cdcagent.data.CompanyDrive
import com.iitkgp.cdcagent.data.OtpChallenge
import com.iitkgp.cdcagent.data.UserProfile
import com.iitkgp.cdcagent.network.ErpClient
import com.iitkgp.cdcagent.network.GmailOtpClient
import com.iitkgp.cdcagent.sync.NotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class UiState(
    val profile: UserProfile? = null,
    val isConnected: Boolean = false,
    val activeTab: AppTab = AppTab.DRIVES,
    val companies: List<CompanyDrive> = emptyList(),
    val notices: List<CdcNotice> = emptyList(),
    val isSyncingCompanies: Boolean = false,
    val isSyncingNotices: Boolean = false,
    val isEnrichingCtc: Boolean = false,
    val driveSearch: String = "",
    val driveFilter: String = "all", // all, open, applied
    val noticeSearch: String = "",
    val noticeTypeFilter: String = "ALL", // ALL, PLACEMENT, INTERNSHIP
    val shortlistOnly: Boolean = false,
    val noticeSortDesc: Boolean = true,
    val statusMessage: String = "",
    val errorMessage: String = "",
    // Auth modal state
    val isAuthBusy: Boolean = false,
    val discoveredQuestions: List<String> = emptyList(),
    val otpChallenge: OtpChallenge? = null,
    val showLoginDialog: Boolean = false,
    // Modals
    val activeJdDrive: CompanyDrive? = null,
    val activeJdHtml: String = "",
    val isLoadingJd: Boolean = false,
    val activeNotice: CdcNotice? = null,
    val activeNoticeHtml: String = "",
    val isLoadingNotice: Boolean = false,
    val applyTargetDrive: CompanyDrive? = null,
    val isApplying: Boolean = false,
    val isBatteryUnrestricted: Boolean = false,
    // In-app PDF viewer state
    val activePdfTitle: String = "",
    val activePdfFile: File? = null,
    val activePdfFileName: String = "",
    val isLoadingPdf: Boolean = false,
    val activePdfError: String = "",
    val showPdfViewer: Boolean = false
) {
    val openCount: Int get() = companies.count { it.isOpenForApply }
    val appliedCount: Int get() = companies.count { it.isApplied }
    val shortlistCount: Int get() = notices.count { it.isShortlisted }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as CdcApp
    private val store = app.sessionStore
    private val db = app.localDb
    private val erp = app.erpClient

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        val profile = store.getProfile()
        _state.update {
            it.copy(
                profile = profile,
                isConnected = profile?.ssoToken?.isNotBlank() == true,
                showLoginDialog = profile == null || profile.ssoToken.isBlank(),
                isBatteryUnrestricted = checkBatteryUnrestricted()
            )
        }
        // Load SQLite cache off the main thread for instant, jank-free startup
        viewModelScope.launch {
            val (cachedCompanies, cachedNotices) = withContext(Dispatchers.IO) {
                db.getCompanies() to db.getNotices()
            }
            _state.update {
                it.copy(companies = cachedCompanies, notices = cachedNotices)
            }
            if (profile != null && profile.ssoToken.isNotBlank()) {
                refreshAll(silent = true)
            }
        }
    }

    fun checkBatteryUnrestricted(): Boolean {
        val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(app.packageName)
    }

    fun refreshBatteryStatus() {
        _state.update { it.copy(isBatteryUnrestricted = checkBatteryUnrestricted()) }
    }

    fun requestUnrestrictedBattery() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${app.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(fallback)
        }
    }

    fun selectTab(tab: AppTab) {
        _state.update { it.copy(activeTab = tab) }
    }

    fun setDriveSearch(q: String) {
        _state.update { it.copy(driveSearch = q) }
    }

    fun setDriveFilter(filter: String) {
        _state.update { it.copy(driveFilter = filter) }
    }

    fun setNoticeSearch(q: String) {
        _state.update { it.copy(noticeSearch = q) }
    }

    fun setNoticeTypeFilter(type: String) {
        _state.update { it.copy(noticeTypeFilter = type) }
    }

    fun toggleShortlistOnly() {
        _state.update { it.copy(shortlistOnly = !it.shortlistOnly) }
    }

    fun toggleNoticeSortOrder() {
        _state.update { it.copy(noticeSortDesc = !it.noticeSortDesc) }
    }

    fun openLoginDialog() {
        _state.update { it.copy(showLoginDialog = true, errorMessage = "", statusMessage = "") }
    }

    fun closeLoginDialog() {
        _state.update { it.copy(showLoginDialog = false, otpChallenge = null) }
    }

    fun clearBanner() {
        _state.update { it.copy(errorMessage = "", statusMessage = "") }
    }

    fun discoverQuestions(rollNumber: String) {
        viewModelScope.launch {
            _state.update { it.copy(isAuthBusy = true, errorMessage = "", statusMessage = "Fetching security questions from ERP...") }
            try {
                val qs = erp.discoverSecurityQuestions(rollNumber)
                _state.update {
                    it.copy(
                        isAuthBusy = false,
                        discoveredQuestions = qs,
                        statusMessage = "Found ${qs.size} security question(s). Enter answers and request OTP."
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(isAuthBusy = false, errorMessage = e.message ?: "Failed to fetch questions") }
            }
        }
    }

    fun requestOtp(
        rollNumber: String,
        studentName: String,
        password: String,
        gmailAddress: String,
        gmailAppPassword: String,
        answersMap: Map<String, String>
    ) {
        viewModelScope.launch {
            _state.update { it.copy(isAuthBusy = true, errorMessage = "", statusMessage = "Connecting to ERP and requesting OTP...") }
            try {
                val challenge = erp.requestOtp(rollNumber, password, answersMap)
                val existing = store.getProfile()
                store.saveProfile(
                    UserProfile(
                        rollNumber = challenge.rollNumber,
                        studentName = studentName.ifBlank { existing?.studentName ?: challenge.rollNumber },
                        erpPassword = password,
                        gmailAddress = gmailAddress.trim().ifBlank { existing?.gmailAddress ?: "" },
                        gmailAppPassword = gmailAppPassword.replace(" ", "").trim().ifBlank { existing?.gmailAppPassword ?: "" },
                        securityAnswers = answersMap.ifEmpty { existing?.securityAnswers ?: emptyMap() },
                        ssoToken = existing?.ssoToken ?: "",
                        sessionCookiesJson = existing?.sessionCookiesJson ?: "",
                        lastSyncTime = existing?.lastSyncTime ?: ""
                    )
                )
                _state.update {
                    it.copy(
                        isAuthBusy = false,
                        otpChallenge = challenge,
                        profile = store.getProfile(),
                        statusMessage = "OTP sent to your registered Gmail for question: '${challenge.question}'"
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(isAuthBusy = false, errorMessage = e.message ?: "OTP request failed") }
            }
        }
    }

    fun autoLoginWithGmail(
        rollNumber: String,
        studentName: String,
        password: String,
        gmailAddress: String,
        gmailAppPassword: String,
        answersMap: Map<String, String>
    ) {
        val cleanGmail = gmailAddress.trim()
        val cleanAppPwd = gmailAppPassword.replace(" ", "").trim()
        if (cleanGmail.isBlank() || cleanAppPwd.isBlank()) {
            _state.update { it.copy(errorMessage = "Enter your Gmail address and 16-char Google App Password for auto-login.") }
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isAuthBusy = true,
                    errorMessage = "",
                    statusMessage = "Saving credentials & snapshotting Gmail inbox..."
                )
            }
            try {
                val existing = store.getProfile()
                store.saveProfile(
                    UserProfile(
                        rollNumber = rollNumber.trim().uppercase(),
                        studentName = studentName.ifBlank { existing?.studentName ?: rollNumber.trim().uppercase() },
                        erpPassword = password.trim(),
                        gmailAddress = cleanGmail,
                        gmailAppPassword = cleanAppPwd,
                        securityAnswers = answersMap.ifEmpty { existing?.securityAnswers ?: emptyMap() },
                        ssoToken = existing?.ssoToken ?: "",
                        sessionCookiesJson = existing?.sessionCookiesJson ?: "",
                        lastSyncTime = existing?.lastSyncTime ?: ""
                    )
                )
                val knownUids = try {
                    GmailOtpClient.snapshotExistingOtpUids(cleanGmail, cleanAppPwd)
                } catch (e: Exception) {
                    throw e
                }

                _state.update { it.copy(statusMessage = "Requesting fresh OTP from IIT KGP ERP...") }
                val challenge = erp.requestOtp(rollNumber, password, answersMap)

                _state.update {
                    it.copy(
                        otpChallenge = challenge,
                        statusMessage = "Waiting for OTP email in $cleanGmail..."
                    )
                }
                val (otp, otpUid) = GmailOtpClient.waitForNewOtp(cleanGmail, cleanAppPwd, knownUids)

                _state.update { it.copy(statusMessage = "OTP captured automatically. Verifying with ERP...") }
                erp.verifyOtp(challenge, otp)

                // Clean up used OTP email in background
                viewModelScope.launch {
                    GmailOtpClient.deleteOtpEmail(cleanGmail, cleanAppPwd, otpUid)
                }

                _state.update {
                    it.copy(
                        isAuthBusy = false,
                        isConnected = true,
                        profile = store.getProfile(),
                        otpChallenge = null,
                        showLoginDialog = false,
                        statusMessage = "Auto-login successful! Connected to IIT KGP ERP."
                    )
                }
                refreshAll(silent = false)
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isAuthBusy = false,
                        errorMessage = e.message ?: "Auto-login failed"
                    )
                }
            }
        }
    }

    fun quickAutoReconnect() {
        val p = store.getProfile() ?: run {
            openLoginDialog()
            return
        }
        if (!p.hasAutoOtp || p.erpPassword.isBlank()) {
            openLoginDialog()
            return
        }
        autoLoginWithGmail(
            rollNumber = p.rollNumber,
            studentName = p.studentName,
            password = p.erpPassword,
            gmailAddress = p.gmailAddress,
            gmailAppPassword = p.gmailAppPassword,
            answersMap = p.securityAnswers
        )
    }

    fun verifyOtp(otp: String) {
        val challenge = _state.value.otpChallenge ?: return
        viewModelScope.launch {
            _state.update { it.copy(isAuthBusy = true, errorMessage = "", statusMessage = "Verifying OTP with ERP...") }
            try {
                erp.verifyOtp(challenge, otp)
                val updated = store.getProfile()
                _state.update {
                    it.copy(
                        isAuthBusy = false,
                        isConnected = true,
                        profile = updated,
                        otpChallenge = null,
                        showLoginDialog = false,
                        statusMessage = "Connected to IIT KGP ERP."
                    )
                }
                refreshAll(silent = false)
            } catch (e: Exception) {
                _state.update { it.copy(isAuthBusy = false, errorMessage = e.message ?: "OTP verification failed") }
            }
        }
    }

    fun refreshAll(silent: Boolean = false) {
        val profile = store.getProfile() ?: return
        if (profile.ssoToken.isBlank()) {
            _state.update { it.copy(isConnected = false, showLoginDialog = true) }
            return
        }
        viewModelScope.launch {
            if (!silent) {
                _state.update { it.copy(isSyncingCompanies = true, isSyncingNotices = true, errorMessage = "") }
            } else {
                _state.update { it.copy(isSyncingCompanies = true, isSyncingNotices = true) }
            }
            var anyError = ""
            try {
                val companies = erp.fetchCompanies(profile.rollNumber)
                val newCompanies = withContext(Dispatchers.IO) { db.upsertCompanies(companies) }
                if (newCompanies.isNotEmpty()) {
                    // Fetch CTC from JD for new companies before notifying so package shows in notification
                    val enriched = newCompanies.take(5).map { drive ->
                        if (drive.ctc == "View in JD" || drive.ctc.none { it.isDigit() }) {
                            try {
                                val (_, ctc) = erp.fetchJdHtml(profile.rollNumber, drive)
                                if (!ctc.isNullOrBlank()) {
                                    withContext(Dispatchers.IO) {
                                        db.updateCompanyCtc(drive.comId, drive.jnfId, drive.year, ctc)
                                    }
                                    drive.copy(ctc = ctc)
                                } else drive
                            } catch (_: Exception) { drive }
                        } else drive
                    }
                    NotificationHelper.notifyNewCompanies(app, enriched + newCompanies.drop(5))
                }
                val merged = withContext(Dispatchers.IO) { db.getCompanies() }
                _state.update { it.copy(companies = merged, isConnected = true) }
                enrichMissingCtcsAsync(profile.rollNumber, merged)
            } catch (e: Exception) {
                anyError = e.message ?: "Company sync failed"
                if (anyError.contains("expired", ignoreCase = true)) {
                    _state.update { it.copy(isConnected = false) }
                }
            } finally {
                _state.update { it.copy(isSyncingCompanies = false) }
            }

            try {
                val notices = erp.fetchNotices(profile.rollNumber, profile.studentName)
                val newNotices = withContext(Dispatchers.IO) { db.upsertNotices(notices) }
                if (newNotices.isNotEmpty()) {
                    NotificationHelper.notifyNewNotices(app, newNotices)
                }
                val freshNotices = withContext(Dispatchers.IO) { db.getNotices() }
                _state.update { it.copy(notices = freshNotices, isConnected = true) }
            } catch (e: Exception) {
                if (anyError.isBlank()) anyError = e.message ?: "Notice sync failed"
            } finally {
                _state.update { it.copy(isSyncingNotices = false) }
            }

            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM HH:mm"))
            store.updateLastSync(stamp)
            _state.update {
                it.copy(
                    profile = store.getProfile(),
                    errorMessage = if (silent) "" else anyError,
                    statusMessage = if (anyError.isBlank() && !silent) "Synced live from ERP ($stamp)." else ""
                )
            }
        }
    }

    fun syncNoticesOnly() {
        val profile = store.getProfile() ?: return
        viewModelScope.launch {
            _state.update { it.copy(isSyncingNotices = true, errorMessage = "", statusMessage = "") }
            try {
                val notices = erp.fetchNotices(profile.rollNumber, profile.studentName)
                val (newNotices, fresh) = withContext(Dispatchers.IO) {
                    val added = db.upsertNotices(notices)
                    added to db.getNotices()
                }
                if (newNotices.isNotEmpty()) {
                    NotificationHelper.notifyNewNotices(app, newNotices)
                }
                val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM HH:mm"))
                store.updateLastSync(stamp)
                _state.update {
                    it.copy(
                        notices = fresh,
                        profile = store.getProfile(),
                        isSyncingNotices = false,
                        statusMessage = "Synced ${fresh.size} latest notices (${newNotices.size} new)."
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isSyncingNotices = false,
                        errorMessage = e.message ?: "Notice sync failed"
                    )
                }
            }
        }
    }

    private fun enrichMissingCtcsAsync(roll: String, list: List<CompanyDrive>) {
        if (_state.value.isEnrichingCtc) return
        val missing = list.filter { it.ctc == "View in JD" || it.ctc.none { ch -> ch.isDigit() } }.take(40)
        if (missing.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(isEnrichingCtc = true) }
            try {
                for (drive in missing) {
                    try {
                        val (_, ctc) = erp.fetchJdHtml(roll, drive)
                        if (!ctc.isNullOrBlank()) {
                            withContext(Dispatchers.IO) {
                                db.updateCompanyCtc(drive.comId, drive.jnfId, drive.year, ctc)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
                val updatedCompanies = withContext(Dispatchers.IO) { db.getCompanies() }
                _state.update { it.copy(companies = updatedCompanies) }
            } finally {
                _state.update { it.copy(isEnrichingCtc = false) }
            }
        }
    }

    fun openJd(drive: CompanyDrive) {
        val profile = store.getProfile() ?: return
        _state.update { it.copy(activeJdDrive = drive, activeJdHtml = "", isLoadingJd = true, errorMessage = "") }
        viewModelScope.launch {
            try {
                val (html, ctc) = erp.fetchJdHtml(profile.rollNumber, drive)
                val updated = if (!ctc.isNullOrBlank()) {
                    withContext(Dispatchers.IO) {
                        db.updateCompanyCtc(drive.comId, drive.jnfId, drive.year, ctc)
                        db.getCompanies()
                    }
                } else null
                _state.update {
                    it.copy(
                        activeJdHtml = darkifyHtml(html),
                        isLoadingJd = false,
                        companies = updated ?: it.companies
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoadingJd = false,
                        activeJdHtml = darkifyHtml("<p style='color:#f87171;padding:16px'>${e.message ?: "Failed to load JD."}</p>")
                    )
                }
            }
        }
    }

    fun closeJd() {
        _state.update { it.copy(activeJdDrive = null, activeJdHtml = "", isLoadingJd = false) }
    }

    fun openNotice(notice: CdcNotice) {
        _state.update {
            it.copy(
                activeNotice = notice,
                activeNoticeHtml = "",
                isLoadingNotice = true
            )
        }
        viewModelScope.launch {
            try {
                val cachedBody = withContext(Dispatchers.IO) { db.getNoticeBody(notice.uid) }
                val body = if (cachedBody.isNotBlank()) {
                    cachedBody
                } else {
                    val fetched = erp.fetchNoticeContent(notice)
                    withContext(Dispatchers.IO) { db.updateNoticeBody(notice.uid, fetched) }
                    fetched
                }
                _state.update {
                    it.copy(
                        activeNoticeHtml = darkifyHtml(body),
                        isLoadingNotice = false
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoadingNotice = false,
                        activeNoticeHtml = darkifyHtml("<p style='color:#f87171;padding:16px'>${e.message ?: "Failed to load announcement."}</p>")
                    )
                }
            }
        }
    }

    fun closeNotice() {
        _state.update { it.copy(activeNotice = null, activeNoticeHtml = "", isLoadingNotice = false) }
    }

    fun openApplyDialog(drive: CompanyDrive) {
        _state.update { it.copy(applyTargetDrive = drive) }
    }

    fun closeApplyDialog() {
        _state.update { it.copy(applyTargetDrive = null) }
    }

    fun applyWithCv(cvNum: Int) {
        val drive = _state.value.applyTargetDrive ?: return
        val profile = store.getProfile() ?: return
        viewModelScope.launch {
            _state.update { it.copy(isApplying = true, errorMessage = "") }
            try {
                val msg = erp.applyToCompany(profile.rollNumber, drive, cvNum)
                val updated = withContext(Dispatchers.IO) {
                    db.markCompanyApplied(drive.comId, drive.jnfId, drive.year)
                    db.getCompanies()
                }
                _state.update {
                    it.copy(
                        isApplying = false,
                        applyTargetDrive = null,
                        companies = updated,
                        statusMessage = msg
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isApplying = false,
                        applyTargetDrive = null,
                        errorMessage = e.message ?: "Application failed"
                    )
                }
            }
        }
    }

    fun openCvPdf(cvNum: Int) {
        val profile = store.getProfile() ?: return
        val fileName = "CV_${cvNum}_${profile.rollNumber}.pdf"
        val cacheDir = File(app.filesDir, "cached_pdfs").apply { mkdirs() }
        val cachedFile = File(cacheDir, fileName)

        // Show viewer immediately; if cached locally, opens instantly without re-downloading
        if (cachedFile.exists() && cachedFile.length() > 100) {
            _state.update {
                it.copy(
                    showPdfViewer = true,
                    activePdfTitle = "Curriculum Vitae $cvNum",
                    activePdfFileName = fileName,
                    activePdfFile = cachedFile,
                    isLoadingPdf = false,
                    activePdfError = ""
                )
            }
            return
        }

        _state.update {
            it.copy(
                showPdfViewer = true,
                activePdfTitle = "Curriculum Vitae $cvNum",
                activePdfFileName = fileName,
                activePdfFile = null,
                isLoadingPdf = true,
                activePdfError = ""
            )
        }
        viewModelScope.launch {
            try {
                val bytes = erp.downloadCvPdf(profile.rollNumber, cvNum)
                withContext(Dispatchers.IO) { cachedFile.writeBytes(bytes) }
                _state.update {
                    it.copy(activePdfFile = cachedFile, isLoadingPdf = false, activePdfError = "")
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoadingPdf = false,
                        activePdfError = e.message ?: "Failed to load CV $cvNum"
                    )
                }
            }
        }
    }

    fun openNoticePdf(notice: CdcNotice) {
        val fileName = "Notice_${notice.uid}.pdf"
        val cacheDir = File(app.filesDir, "cached_pdfs").apply { mkdirs() }
        val cachedFile = File(cacheDir, fileName)
        val title = notice.subject.ifBlank { "Notice PDF" }

        if (cachedFile.exists() && cachedFile.length() > 100) {
            _state.update {
                it.copy(
                    showPdfViewer = true,
                    activePdfTitle = title,
                    activePdfFileName = fileName,
                    activePdfFile = cachedFile,
                    isLoadingPdf = false,
                    activePdfError = ""
                )
            }
            return
        }

        _state.update {
            it.copy(
                showPdfViewer = true,
                activePdfTitle = title,
                activePdfFileName = fileName,
                activePdfFile = null,
                isLoadingPdf = true,
                activePdfError = ""
            )
        }
        viewModelScope.launch {
            try {
                val bytes = erp.downloadBytes(notice.attachmentUrl)
                withContext(Dispatchers.IO) { cachedFile.writeBytes(bytes) }
                _state.update {
                    it.copy(activePdfFile = cachedFile, isLoadingPdf = false, activePdfError = "")
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoadingPdf = false,
                        activePdfError = e.message ?: "Failed to load notice PDF"
                    )
                }
            }
        }
    }

    fun closePdfViewer() {
        _state.update {
            it.copy(
                showPdfViewer = false,
                activePdfFile = null,
                activePdfTitle = "",
                activePdfFileName = "",
                activePdfError = "",
                isLoadingPdf = false
            )
        }
    }

    fun saveActivePdfToDownloads() {
        val file = _state.value.activePdfFile ?: return
        val fileName = _state.value.activePdfFileName.ifBlank { "CDC_Document.pdf" }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val bytes = file.readBytes()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        }
                        val resolver = app.contentResolver
                        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                            ?: throw Exception("Could not create file in Downloads.")
                        resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    } else {
                        @Suppress("DEPRECATION")
                        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        File(downloads, fileName).writeBytes(bytes)
                    }
                }
                Toast.makeText(app, "Saved $fileName to Downloads", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(app, e.message ?: "Failed to save PDF", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun openActivePdfExternally() {
        val file = _state.value.activePdfFile ?: return
        viewModelScope.launch {
            openPdfBytes(file.readBytes(), _state.value.activePdfFileName.ifBlank { "document.pdf" })
        }
    }

    fun launchErpInBrowser() {
        val url = if (erp.ssoToken.isNotBlank()) {
            "${ErpClient.HOMEPAGE_URL}?ssoToken=${erp.ssoToken}"
        } else {
            ErpClient.HOMEPAGE_URL
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        app.startActivity(intent)
    }

    fun disconnectSessionKeepCreds() {
        store.clearSessionOnly()
        _state.update {
            it.copy(
                profile = store.getProfile(),
                isConnected = false,
                showLoginDialog = true,
                statusMessage = "Session cleared. Saved credentials retained for quick sign-in."
            )
        }
    }

    fun wipeAllLocalData() {
        store.clearAll()
        viewModelScope.launch(Dispatchers.IO) {
            db.clearCompaniesAndNotices()
            File(app.filesDir, "cached_pdfs").deleteRecursively()
            File(app.cacheDir, "pdfs").deleteRecursively()
        }
        _state.update {
            UiState(showLoginDialog = true, statusMessage = "All local data removed.")
        }
    }

    private suspend fun openPdfBytes(bytes: ByteArray, fileName: String) {
        withContext(Dispatchers.IO) {
            val dir = File(app.cacheDir, "pdfs").apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                try {
                    app.startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(app, "No PDF viewer app installed.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun darkifyHtml(raw: String): String {
        val darkCss = """
            <style>
              * { background-color: #000000 !important; color: #e5e5e5 !important; border-color: #262626 !important; }
              body { font-family: monospace; font-size: 13px; padding: 12px; margin: 0; background: #000000 !important; }
              a { color: #f87171 !important; }
              table { width: 100% !important; border-collapse: collapse !important; margin: 8px 0 !important; }
              th, td { border: 1px solid #262626 !important; padding: 6px !important; text-align: left !important; }
              th { background: #141418 !important; color: #ffffff !important; }
              input[type=button], button { display: none !important; }
            </style>
        """.trimIndent()
        return if (raw.contains("<head", ignoreCase = true)) {
            raw.replaceFirst(Regex("<head[^>]*>", RegexOption.IGNORE_CASE), "$0$darkCss")
        } else {
            "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'>$darkCss</head><body>$raw</body></html>"
        }
    }
}
