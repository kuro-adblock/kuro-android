package dev.kuro.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuro.app.R
import dev.kuro.app.data.Settings
import dev.kuro.app.data.SettingsStore

@Composable
fun HomeScreen(
    store: SettingsStore,
    rules: RulesStatus,
    isServiceEnabled: () -> Boolean,
    openAccessibilitySettings: () -> Unit,
    onSkipChange: (Boolean) -> Unit,
    onMuteChange: (Boolean) -> Unit,
) {
    val settings by store.settings.collectAsStateWithLifecycle(initialValue = Settings())
    // Re-check whenever the screen comes back, e.g. after visiting Accessibility settings.
    var enabled by remember { mutableStateOf(isServiceEnabled()) }
    LifecycleResumeEffect(Unit) {
        enabled = isServiceEnabled()
        onPauseOrDispose { }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            StatusCard(enabled, rules, openAccessibilitySettings)
            PermissionCard()
            SettingsCard(settings, onSkipChange, onMuteChange)
            CountsCard(settings)
        }
    }
}

@Composable
private fun StatusCard(enabled: Boolean, rules: RulesStatus, openSettings: () -> Unit) {
    Section {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(if (enabled) KuroOn else KuroOff, CircleShape),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(if (enabled) R.string.status_on else R.string.status_off),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Text(
            stringResource(if (enabled) R.string.status_on_detail else R.string.status_off_detail),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (rules) {
            is RulesStatus.Loaded -> Text(
                stringResource(R.string.rules_loaded, rules.appNames.joinToString()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            is RulesStatus.Problem -> Text(
                stringResource(R.string.rules_problem, rules.message),
                style = MaterialTheme.typography.bodySmall,
                color = KuroOff,
            )
        }
        if (enabled) {
            OutlinedButton(onClick = openSettings, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.open_accessibility_settings))
            }
        } else {
            Button(onClick = openSettings, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.open_accessibility_settings))
            }
        }
    }
}

@Composable
private fun PermissionCard() {
    Section {
        Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.permission_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsCard(settings: Settings, onSkipChange: (Boolean) -> Unit, onMuteChange: (Boolean) -> Unit) {
    Section {
        ToggleRow(R.string.toggle_skip, R.string.toggle_skip_detail, settings.skipEnabled, onSkipChange)
        ToggleRow(R.string.toggle_mute, R.string.toggle_mute_detail, settings.muteEnabled, onMuteChange)
    }
}

@Composable
private fun ToggleRow(title: Int, detail: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun CountsCard(settings: Settings) {
    Section {
        Row(Modifier.fillMaxWidth()) {
            Count(settings.adsSkipped, R.plurals.ads_skipped, Modifier.weight(1f))
            Count(settings.adsMuted, R.plurals.ads_muted, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Count(value: Long, label: Int, modifier: Modifier) {
    Column(modifier) {
        Text(value.toString(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            pluralStringResource(label, value.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Section(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}
