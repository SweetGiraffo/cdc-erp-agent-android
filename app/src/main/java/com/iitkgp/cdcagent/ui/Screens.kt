package com.iitkgp.cdcagent.ui

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.iitkgp.cdcagent.data.AppTab
import com.iitkgp.cdcagent.data.CdcNotice
import com.iitkgp.cdcagent.data.CompanyDrive
import com.iitkgp.cdcagent.ui.theme.HealthyGreen
import com.iitkgp.cdcagent.ui.theme.HealthyGreenBg
import com.iitkgp.cdcagent.ui.theme.MutedText
import com.iitkgp.cdcagent.ui.theme.OneUiDivider
import com.iitkgp.cdcagent.ui.theme.OneUiNavBar
import com.iitkgp.cdcagent.ui.theme.OneUiSurface
import com.iitkgp.cdcagent.ui.theme.OneUiSurfaceElevated
import com.iitkgp.cdcagent.ui.theme.PitchBlack
import com.iitkgp.cdcagent.ui.theme.RedAccent
import com.iitkgp.cdcagent.ui.theme.RedSoftBg
import com.iitkgp.cdcagent.ui.theme.RedSoftText
import com.iitkgp.cdcagent.ui.theme.SubtleText

@Composable
fun CdcAgentAppScreen(vm: MainViewModel) {
    val state by vm.state.collectAsState()

    Scaffold(
        containerColor = PitchBlack,
        bottomBar = { OneUiBottomBar(state, onSelect = vm::selectTab) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(PitchBlack)
        ) {
            OneUiHeader(
                state = state,
                onLaunchErp = { vm.launchErpInBrowser() },
                onSync = { vm.refreshAll(false) },
                onLogin = { vm.openLoginDialog() }
            )

            if (state.errorMessage.isNotBlank()) {
                OneUiToastBanner(
                    text = state.errorMessage,
                    isError = true,
                    onDismiss = vm::clearBanner
                )
            } else if (state.statusMessage.isNotBlank()) {
                OneUiToastBanner(
                    text = state.statusMessage,
                    isError = false,
                    onDismiss = vm::clearBanner
                )
            }

            when (state.activeTab) {
                AppTab.DRIVES -> DrivesScreen(state = state, forceOpenOnly = false, vm = vm)
                AppTab.NOTICES -> NoticesScreen(state = state, vm = vm)
                AppTab.CVS -> CvsScreen(state = state, vm = vm)
                AppTab.ACCOUNT -> AccountScreen(state = state, vm = vm)
            }
        }
    }

    if (state.showLoginDialog) {
        LoginDialog(state = state, vm = vm)
    }

    if (state.activeJdDrive != null) {
        HtmlReaderDialog(
            title = "${state.activeJdDrive!!.name} — JD",
            html = state.activeJdHtml,
            isLoading = state.isLoadingJd,
            onDismiss = vm::closeJd
        )
    }

    if (state.activeNotice != null) {
        val notice = state.activeNotice!!
        HtmlReaderDialog(
            title = notice.subject.ifBlank { "Notice" },
            html = state.activeNoticeHtml,
            isLoading = state.isLoadingNotice,
            onDismiss = vm::closeNotice,
            extraActionLabel = if (notice.hasAttachment) "PDF" else null,
            onExtraAction = if (notice.hasAttachment) ({ vm.openNoticePdf(notice) }) else null
        )
    }

    if (state.applyTargetDrive != null) {
        ApplyCvDialog(
            drive = state.applyTargetDrive!!,
            isApplying = state.isApplying,
            onApply = vm::applyWithCv,
            onDismiss = vm::closeApplyDialog
        )
    }

    if (state.showPdfViewer) {
        InAppPdfViewerDialog(
            title = state.activePdfTitle,
            pdfFile = state.activePdfFile,
            isLoading = state.isLoadingPdf,
            errorMessage = state.activePdfError,
            onDownload = vm::saveActivePdfToDownloads,
            onOpenExternal = vm::openActivePdfExternally,
            onDismiss = vm::closePdfViewer
        )
    }
}

@Composable
private fun OneUiHeader(state: UiState, onLaunchErp: () -> Unit, onSync: () -> Unit, onLogin: () -> Unit) {
    val pageTitle = when (state.activeTab) {
        AppTab.DRIVES -> "Drives"
        AppTab.NOTICES -> "Notices"
        AppTab.CVS -> "Resumes"
        AppTab.ACCOUNT -> "Account"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pageTitle,
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.5).sp
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (state.isConnected) HealthyGreen else SubtleText)
                    )
                    Spacer(Modifier.width(6.dp))
                    val sub = state.profile?.let {
                        val sync = if (it.lastSyncTime.isNotBlank()) "  •  Synced ${it.lastSyncTime}" else ""
                        "${it.rollNumber}$sync"
                    } ?: "Not signed in"
                    Text(
                        text = sub,
                        color = MutedText,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    color = OneUiSurface,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(onClick = onLaunchErp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(AppIcons.OpenInBrowser, contentDescription = "Launch ERP", tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                }

                Surface(
                    color = OneUiSurface,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(enabled = !state.isSyncingCompanies && !state.isSyncingNotices, onClick = onSync)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (state.isSyncingCompanies || state.isSyncingNotices) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = RedAccent)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Sync", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                if (!state.isConnected) {
                    Button(
                        onClick = onLogin,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = RedAccent, contentColor = Color.White)
                    ) {
                        Text("Sign in", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun OneUiToastBanner(text: String, isError: Boolean, onDismiss: () -> Unit) {
    Surface(
        color = if (isError) RedSoftBg else OneUiSurfaceElevated,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                color = if (isError) RedSoftText else Color.White,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = MutedText, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun OneUiBottomBar(state: UiState, onSelect: (AppTab) -> Unit) {
    Surface(color = OneUiNavBar) {
        NavigationBar(containerColor = OneUiNavBar, tonalElevation = 0.dp) {
            val items = listOf(
                Triple(AppTab.DRIVES, "Drives", AppIcons.Work),
                Triple(AppTab.NOTICES, "Notices", Icons.Default.Notifications),
                Triple(AppTab.CVS, "CVs", AppIcons.Pdf),
                Triple(AppTab.ACCOUNT, "Account", Icons.Default.AccountCircle)
            )
            items.forEach { (tab, label, icon) ->
                NavigationBarItem(
                    selected = state.activeTab == tab,
                    onClick = { onSelect(tab) },
                    icon = { Icon(icon, contentDescription = label, modifier = Modifier.size(21.dp)) },
                    label = { Text(label, fontSize = 11.sp, fontWeight = if (state.activeTab == tab) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = RedSoftText,
                        selectedTextColor = Color.White,
                        unselectedIconColor = SubtleText,
                        unselectedTextColor = SubtleText,
                        indicatorColor = RedSoftBg
                    )
                )
            }
        }
    }
}

@Composable
private fun OneUiSearchBar(value: String, onValueChange: (String) -> Unit, placeholder: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, fontSize = 14.sp, color = SubtleText) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = MutedText, modifier = Modifier.size(20.dp)) },
        singleLine = true,
        shape = RoundedCornerShape(50),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = OneUiSurface,
            unfocusedContainerColor = OneUiSurface,
            focusedBorderColor = RedAccent.copy(alpha = 0.6f),
            unfocusedBorderColor = Color.Transparent,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    )
}

@Composable
private fun DrivesScreen(state: UiState, forceOpenOnly: Boolean, vm: MainViewModel) {
    val q = state.driveSearch.trim().lowercase()
    val filtered = remember(state.companies, q, state.driveFilter, forceOpenOnly) {
        state.companies.filter { c ->
            if (forceOpenOnly && !c.isOpenForApply) return@filter false
            if (!forceOpenOnly && state.driveFilter == "open" && !c.isOpenForApply) return@filter false
            if (!forceOpenOnly && state.driveFilter == "applied" && !c.isApplied) return@filter false
            if (q.isNotBlank()) {
                c.name.lowercase().contains(q) || c.role.lowercase().contains(q) || c.ctc.lowercase().contains(q)
            } else true
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OneUiSearchBar(state.driveSearch, vm::setDriveSearch, "Search company, role, or package")

        if (!forceOpenOnly) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OneUiFilterChip("All ${state.companies.size}", state.driveFilter == "all") { vm.setDriveFilter("all") }
                OneUiFilterChip("Open ${state.openCount}", state.driveFilter == "open") { vm.setDriveFilter("open") }
                OneUiFilterChip("Applied ${state.appliedCount}", state.driveFilter == "applied") { vm.setDriveFilter("applied") }
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (state.companies.isEmpty()) "Sign in and tap Sync to load drives" else "No matching drives",
                    color = SubtleText,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.key }, contentType = { "drive" }) { drive ->
                    OneUiDriveCard(
                        drive = drive,
                        onOpenJd = { vm.openJd(drive) },
                        onApply = { vm.openApplyDialog(drive) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OneUiDriveCard(drive: CompanyDrive, onOpenJd: () -> Unit, onApply: () -> Unit) {
    val deadlinePassed = drive.isDeadlinePassed()
    val canApply = !drive.isApplied && !deadlinePassed
    Surface(
        color = OneUiSurface,
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = drive.name,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        lineHeight = 22.sp
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = drive.role,
                        color = MutedText,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                Surface(
                    color = if (canApply) RedSoftBg else OneUiSurfaceElevated,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = when {
                            drive.isApplied -> "Applied"
                            deadlinePassed -> "Closed"
                            else -> "Open"
                        },
                        color = if (canApply) RedSoftText else MutedText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hasRealCtc = drive.ctc.isNotBlank() && drive.ctc != "View in JD" && drive.ctc.any { it.isDigit() }
                Surface(
                    color = if (hasRealCtc) RedSoftBg else OneUiSurfaceElevated,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.clickable(onClick = onOpenJd)
                ) {
                    Text(
                        text = if (hasRealCtc) drive.ctc else "Check CTC in JD",
                        color = if (hasRealCtc) RedSoftText else MutedText,
                        fontFamily = if (hasRealCtc) FontFamily.Monospace else FontFamily.Default,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                if (drive.endDate.isNotBlank()) {
                    Text(
                        text = "Due ${drive.endDate}",
                        color = SubtleText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onOpenJd,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = OneUiSurfaceElevated, contentColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Icon(AppIcons.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("View JD", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }

                if (canApply) {
                    Button(
                        onClick = onApply,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = RedAccent, contentColor = Color.White),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Apply", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticesScreen(state: UiState, vm: MainViewModel) {
    val q = state.noticeSearch.trim().lowercase()
    val filtered = remember(state.notices, q, state.noticeTypeFilter, state.shortlistOnly, state.noticeSortDesc) {
        val list = state.notices.filter { n ->
            if (state.noticeTypeFilter != "ALL" && !n.type.equals(state.noticeTypeFilter, ignoreCase = true)) return@filter false
            if (state.shortlistOnly && !n.isShortlisted) return@filter false
            if (q.isNotBlank()) n.subject.lowercase().contains(q) || n.company.lowercase().contains(q) else true
        }
        val sorted = if (state.noticeSortDesc) {
            list.sortedWith(compareByDescending<CdcNotice> { it.sortKey() }.thenByDescending { it.numericId })
        } else {
            list.sortedWith(compareBy<CdcNotice> { it.sortKey() }.thenBy { it.numericId })
        }
        sorted.take(100)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OneUiSearchBar(state.noticeSearch, vm::setNoticeSearch, "Search notices or companies")

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OneUiFilterChip("All", state.noticeTypeFilter == "ALL") { vm.setNoticeTypeFilter("ALL") }
            OneUiFilterChip("Placement", state.noticeTypeFilter == "PLACEMENT") { vm.setNoticeTypeFilter("PLACEMENT") }
            OneUiFilterChip("Internship", state.noticeTypeFilter == "INTERNSHIP") { vm.setNoticeTypeFilter("INTERNSHIP") }
            OneUiFilterChip("Shortlists", state.shortlistOnly) { vm.toggleShortlistOnly() }
            OneUiFilterChip(if (state.noticeSortDesc) "Newest" else "Oldest", false) { vm.toggleNoticeSortOrder() }
            OneUiFilterChip(if (state.isSyncingNotices) "Syncing..." else "Sync ERP", false) { vm.syncNoticesOnly() }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (state.notices.isEmpty()) "Tap Sync ERP to load top 100 notices" else "No matching notices",
                    color = SubtleText,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.uid }, contentType = { "notice" }) { notice ->
                    OneUiNoticeCard(
                        notice = notice,
                        onRead = { vm.openNotice(notice) },
                        onPdf = { vm.openNoticePdf(notice) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OneUiNoticeCard(notice: CdcNotice, onRead: () -> Unit, onPdf: () -> Unit) {
    Surface(
        color = OneUiSurface,
        shape = RoundedCornerShape(26.dp),
        border = if (notice.isShortlisted) BorderStroke(1.5.dp, RedAccent) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onRead)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    Surface(color = OneUiSurfaceElevated, shape = RoundedCornerShape(50)) {
                        Text(
                            notice.type.ifBlank { "Notice" }.lowercase().replaceFirstChar { it.uppercase() },
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (notice.company.isNotBlank()) {
                        Surface(color = OneUiSurfaceElevated, shape = RoundedCornerShape(50)) {
                            Text(
                                notice.company,
                                color = MutedText,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    notice.timeStr,
                    color = RedSoftText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
            }

            if (notice.isShortlisted) {
                Spacer(Modifier.height(10.dp))
                Surface(color = RedAccent, shape = RoundedCornerShape(50)) {
                    Text(
                        "Shortlist Hit",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = notice.subject.ifBlank { "Announcement" },
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp
            )

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Read announcement",
                    color = RedSoftText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                if (notice.hasAttachment) {
                    Button(
                        onClick = onPdf,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = RedAccent, contentColor = Color.White),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(AppIcons.Pdf, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("PDF", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun CvsScreen(state: UiState, vm: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Download any of your 3 official CDC resumes directly from IIT KGP ERP.",
            color = MutedText,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Surface(color = OneUiSurface, shape = RoundedCornerShape(26.dp), modifier = Modifier.fillMaxWidth()) {
            Column {
                listOf(1, 2, 3).forEachIndexed { idx, num ->
                    OneUiSettingsRow(
                        icon = AppIcons.Pdf,
                        iconTint = RedSoftText,
                        title = "Curriculum Vitae $num",
                        subtitle = if (num == 1) "Default resume profile" else "Resume profile $num",
                        enabled = state.isConnected,
                        onClick = { vm.openCvPdf(num) }
                    )
                    if (idx < 2) {
                        HorizontalDivider(color = OneUiDivider, modifier = Modifier.padding(start = 62.dp, end = 18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountScreen(state: UiState, vm: MainViewModel) {
    val profile = state.profile
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Profile card
        Surface(color = OneUiSurface, shape = RoundedCornerShape(26.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = profile?.studentName?.ifBlank { profile.rollNumber } ?: "Not signed in",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${profile?.rollNumber ?: "No roll number"}  •  ${if (state.isConnected) "Connected" else "Disconnected"}",
                    color = if (state.isConnected) HealthyGreen else MutedText,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = if (state.isBatteryUnrestricted) HealthyGreenBg else RedSoftBg,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = if (state.isBatteryUnrestricted) "Battery: Unrestricted" else "Battery: Optimized (may sleep)",
                        color = if (state.isBatteryUnrestricted) HealthyGreen else RedSoftText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Standalone native mode. Background sync runs every 15 min via WorkManager and notifies you for new notices (with body) and new drives (with package).",
                    color = SubtleText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }

        if (profile?.hasAutoOtp == true && !state.isConnected) {
            Button(
                onClick = { vm.quickAutoReconnect() },
                enabled = !state.isAuthBusy,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = RedAccent, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(
                    if (state.isAuthBusy) "Auto-logging in..." else "1-Click Auto-Login (Gmail OTP)",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }

        // Grouped One UI settings block
        Surface(color = OneUiSurface, shape = RoundedCornerShape(26.dp), modifier = Modifier.fillMaxWidth()) {
            Column {
                if (!state.isBatteryUnrestricted) {
                    OneUiSettingsRow(
                        icon = AppIcons.Battery,
                        iconTint = RedSoftText,
                        title = "Allow unrestricted battery",
                        subtitle = "Prevents Samsung from sleeping 15-min alerts",
                        onClick = { vm.requestUnrestrictedBattery() }
                    )
                    HorizontalDivider(color = OneUiDivider, modifier = Modifier.padding(start = 62.dp, end = 18.dp))
                }
                OneUiSettingsRow(
                    icon = AppIcons.Security,
                    iconTint = Color.White,
                    title = if (state.isConnected) "Credentials & auto-OTP" else "Sign in to ERP",
                    subtitle = if (profile?.hasAutoOtp == true) profile.gmailAddress else "Set up Gmail App Password",
                    onClick = { vm.openLoginDialog() }
                )
                HorizontalDivider(color = OneUiDivider, modifier = Modifier.padding(start = 62.dp, end = 18.dp))
                OneUiSettingsRow(
                    icon = AppIcons.OpenInBrowser,
                    iconTint = Color.White,
                    title = "Launch ERP portal",
                    subtitle = "Opens erp.iitkgp.ac.in in browser",
                    onClick = { vm.launchErpInBrowser() }
                )
                HorizontalDivider(color = OneUiDivider, modifier = Modifier.padding(start = 62.dp, end = 18.dp))
                OneUiSettingsRow(
                    icon = AppIcons.Logout,
                    iconTint = MutedText,
                    title = "Log out session",
                    subtitle = "Keeps saved credentials for 1-click reconnect",
                    onClick = { vm.disconnectSessionKeepCreds() }
                )
                HorizontalDivider(color = OneUiDivider, modifier = Modifier.padding(start = 62.dp, end = 18.dp))
                OneUiSettingsRow(
                    icon = AppIcons.Delete,
                    iconTint = RedSoftText,
                    title = "Clear all saved data",
                    subtitle = "Removes local credentials, drives, and notices",
                    onClick = { vm.wipeAllLocalData() }
                )
            }
        }
    }
}

@Composable
private fun OneUiSettingsRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(color = OneUiSurfaceElevated, shape = CircleShape, modifier = Modifier.size(34.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = if (enabled) iconTint else SubtleText, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = if (enabled) Color.White else SubtleText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = MutedText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = SubtleText, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun OneUiFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) RedAccent else OneUiSurface,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else MutedText,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun LoginDialog(state: UiState, vm: MainViewModel) {
    val existing = state.profile
    var roll by remember { mutableStateOf(existing?.rollNumber ?: "") }
    var name by remember { mutableStateOf(existing?.studentName ?: "") }
    var password by remember { mutableStateOf(existing?.erpPassword ?: "") }
    var gmail by remember { mutableStateOf(existing?.gmailAddress ?: "") }
    var gmailAppPwd by remember { mutableStateOf(existing?.gmailAppPassword ?: "") }
    var otp by remember { mutableStateOf("") }
    val answers = remember {
        mutableStateMapOf<String, String>().apply {
            existing?.securityAnswers?.forEach { (k, v) -> put(k, v) }
        }
    }

    val questionsToDisplay = remember(state.discoveredQuestions, existing?.securityAnswers) {
        val set = LinkedHashSet<String>()
        state.discoveredQuestions.forEach { set.add(it) }
        existing?.securityAnswers?.keys?.forEach { set.add(it) }
        set.toList()
    }

    Dialog(
        onDismissRequest = { if (!state.isAuthBusy) vm.closeLoginDialog() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = OneUiSurface,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (state.otpChallenge == null) "Sign in to ERP" else "Verify OTP",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 20.sp
                    )
                    IconButton(onClick = vm::closeLoginDialog, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = MutedText)
                    }
                }

                if (state.errorMessage.isNotBlank()) {
                    Text(state.errorMessage, color = RedSoftText, fontSize = 12.sp)
                } else if (state.statusMessage.isNotBlank()) {
                    Text(state.statusMessage, color = HealthyGreen, fontSize = 12.sp)
                }

                if (state.otpChallenge == null) {
                    DarkField(value = roll, onValueChange = { roll = it.uppercase() }, label = "Roll Number (e.g. 25CS10001)")
                    DarkField(value = name, onValueChange = { name = it }, label = "Full Name (for shortlist hits)")
                    DarkField(value = password, onValueChange = { password = it }, label = "ERP Password", isPassword = true)

                    Spacer(Modifier.height(2.dp))
                    Text(
                        "One-Time Gmail Auto-OTP",
                        color = RedSoftText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                    DarkField(value = gmail, onValueChange = { gmail = it }, label = "Gmail Address (registered on ERP)")
                    DarkField(value = gmailAppPwd, onValueChange = { gmailAppPwd = it }, label = "Google App Password (16 chars)", isPassword = true)

                    OutlinedButton(
                        onClick = { vm.discoverQuestions(roll) },
                        enabled = !state.isAuthBusy && roll.isNotBlank(),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, OneUiDivider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (state.isAuthBusy) "Fetching..." else "Fetch security questions",
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp
                        )
                    }

                    questionsToDisplay.forEach { q ->
                        DarkField(value = answers[q] ?: "", onValueChange = { answers[q] = it }, label = q)
                    }

                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { vm.autoLoginWithGmail(roll, name, password, gmail, gmailAppPwd, answers.toMap()) },
                        enabled = !state.isAuthBusy && roll.isNotBlank() && password.isNotBlank() && gmail.isNotBlank() && gmailAppPwd.isNotBlank(),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = RedAccent, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(if (state.isAuthBusy) "Signing in..." else "Auto-Login with Gmail OTP", fontWeight = FontWeight.SemiBold)
                    }

                    TextButton(
                        onClick = { vm.requestOtp(roll, name, password, gmail, gmailAppPwd, answers.toMap()) },
                        enabled = !state.isAuthBusy && roll.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Use manual OTP instead", color = MutedText, fontSize = 13.sp)
                    }
                } else {
                    Text("ERP asked: ${state.otpChallenge!!.question}", color = MutedText, fontSize = 12.sp)
                    DarkField(value = otp, onValueChange = { otp = it }, label = "6-digit Email OTP")
                    Button(
                        onClick = { vm.verifyOtp(otp) },
                        enabled = !state.isAuthBusy && otp.isNotBlank(),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = RedAccent, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(if (state.isAuthBusy) "Verifying..." else "Verify & Connect", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkField(value: String, onValueChange: (String) -> Unit, label: String, isPassword: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp, color = MutedText) },
        singleLine = true,
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = PitchBlack,
            unfocusedContainerColor = PitchBlack,
            focusedBorderColor = RedAccent,
            unfocusedBorderColor = OneUiDivider,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlReaderDialog(
    title: String,
    html: String,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    extraActionLabel: String? = null,
    onExtraAction: (() -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = PitchBlack,
            shape = RoundedCornerShape(26.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(OneUiSurface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        title,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (extraActionLabel != null && onExtraAction != null) {
                        TextButton(onClick = onExtraAction) {
                            Text(extraActionLabel, color = RedSoftText, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
                HorizontalDivider(color = OneUiDivider)
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = RedAccent)
                    }
                } else {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setBackgroundColor(android.graphics.Color.BLACK)
                                settings.javaScriptEnabled = false
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                            }
                        },
                        update = { webView ->
                            webView.loadDataWithBaseURL(
                                "https://erp.iitkgp.ac.in/",
                                html,
                                "text/html",
                                "UTF-8",
                                null
                            )
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun ApplyCvDialog(
    drive: CompanyDrive,
    isApplying: Boolean,
    onApply: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = { if (!isApplying) onDismiss() }) {
        Surface(color = OneUiSurface, shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Select CV", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text("${drive.name} — ${drive.role}", color = MutedText, fontSize = 13.sp)
                if (isApplying) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = RedAccent)
                    }
                } else {
                    listOf(1, 2, 3).forEach { cv ->
                        Button(
                            onClick = { onApply(cv) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = RedAccent, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Apply with CV $cv", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel", color = MutedText)
                    }
                }
            }
        }
    }
}
