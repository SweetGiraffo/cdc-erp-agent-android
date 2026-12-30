package com.iitkgp.cdcagent

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import com.iitkgp.cdcagent.data.AppTab
import com.iitkgp.cdcagent.sync.NotificationHelper
import com.iitkgp.cdcagent.ui.CdcAgentAppScreen
import com.iitkgp.cdcagent.ui.MainViewModel
import com.iitkgp.cdcagent.ui.theme.CdcErpTheme
import com.iitkgp.cdcagent.ui.theme.PitchBlack

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        handleTabIntent(intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB))
        setContent {
            CdcErpTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = PitchBlack) {
                    CdcAgentAppScreen(viewModel)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshBatteryStatus()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleTabIntent(intent.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB))
    }

    private fun handleTabIntent(tabName: String?) {
        when (tabName) {
            "NOTICES" -> viewModel.selectTab(AppTab.NOTICES)
            "OPEN", "DRIVES" -> {
                viewModel.selectTab(AppTab.DRIVES)
                viewModel.setDriveFilter("open")
            }
        }
    }
}
