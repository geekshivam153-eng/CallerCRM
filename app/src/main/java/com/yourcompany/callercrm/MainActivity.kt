package com.yourcompany.callercrm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yourcompany.callercrm.ui.navigation.CallerNavHost
import com.yourcompany.callercrm.ui.theme.CallerCRMTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as CallerCrmApplication).container
        setContent {
            CallerCRMTheme {
                CallerNavHost(appContainer = appContainer)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val appContainer = (application as CallerCrmApplication).container
        appContainer.sessionManager.restoreFromStorage()
    }
}
