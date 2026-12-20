package com.amr.companion

import android.app.LocaleManager
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.amr.companion.data.ThemeMode
import com.amr.companion.ui.CompanionRoot
import com.amr.companion.ui.CompanionTheme
import com.amr.companion.ui.OnboardingScreen

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onStart() {
        super.onStart()
        (application as CompanionApp).voice.onForeground(true)
    }

    /** Leaving the screen closes the voice-chat microphone (Listening mode is a separate, visible service). */
    override fun onStop() {
        (application as CompanionApp).voice.onForeground(false)
        super.onStop()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Notifications.EXTRA_OPEN)?.let { vm.pendingRoute.value = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) intent?.getStringExtra(Notifications.EXTRA_OPEN)?.let { vm.pendingRoute.value = it }
        enableEdgeToEdge()
        setContent {
            val s by vm.settings.collectAsState()
            val settings = s
            CompanionTheme(settings?.theme ?: ThemeMode.SYSTEM) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
                        if (settings != null) {
                            // First launch: apply the saved app language (Arabic by default) once.
                            LaunchedEffect(Unit) {
                                val lm = getSystemService(LocaleManager::class.java)
                                if (lm.applicationLocales.isEmpty) lm.applicationLocales = LocaleList.forLanguageTags(settings.language.tag)
                            }
                            if (!settings.onboardingDone) OnboardingScreen(vm, settings) else CompanionRoot(vm, settings)
                        }
                    }
                }
            }
        }
    }
}
