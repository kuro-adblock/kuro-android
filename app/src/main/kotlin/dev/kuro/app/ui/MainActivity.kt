package dev.kuro.app.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import dev.kuro.app.data.SettingsStore
import dev.kuro.app.rules.RulesLoader
import dev.kuro.app.service.KuroService
import dev.kuro.app.service.Sound
import dev.kuro.core.rules.ParseResult
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var store: SettingsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = SettingsStore(this)
        val rules = describeRules()
        setContent {
            KuroTheme {
                HomeScreen(
                    store = store,
                    rules = rules,
                    isServiceEnabled = { isServiceEnabled(this) },
                    openAccessibilitySettings = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onSkipChange = { value -> lifecycleScope.launch { store.setSkipEnabled(value) } },
                    onMuteChange = { value -> lifecycleScope.launch { store.setMuteEnabled(value) } },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        recoverSoundIfServiceIsOff()
    }

    /**
     * If Kuro muted the sound and its service is no longer running (it crashed, or was turned off
     * mid-ad and never got to clean up), restore the sound here.
     */
    private fun recoverSoundIfServiceIsOff() {
        if (isServiceEnabled(this)) return // the running service handles its own recovery
        lifecycleScope.launch {
            if (!store.current().kuroMuted) return@launch
            val sound = Sound(this@MainActivity)
            if (sound.isMuted) sound.unmute()
            store.setKuroMuted(false)
        }
    }

    private fun describeRules(): RulesStatus = when (val result = RulesLoader.load(this)) {
        is ParseResult.Ok -> RulesStatus.Loaded(result.rules.apps.map { it.name })
        is ParseResult.Invalid -> RulesStatus.Problem(result.message)
    }

    companion object {
        fun isServiceEnabled(context: Context): Boolean {
            val manager = context.getSystemService(AccessibilityManager::class.java)
            return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                val info = it.resolveInfo.serviceInfo
                info.packageName == context.packageName && info.name == KuroService::class.java.name
            }
        }
    }
}

sealed interface RulesStatus {
    data class Loaded(val appNames: List<String>) : RulesStatus
    data class Problem(val message: String) : RulesStatus
}
