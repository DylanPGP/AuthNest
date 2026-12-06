@file:OptIn(ExperimentalMaterial3Api::class)

package com.authnest.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.authnest.app.AppContainer
import com.authnest.app.R
import com.authnest.app.data.prefs.Accent
import com.authnest.app.data.prefs.ThemeMode
import com.authnest.app.ui.AppCard
import com.authnest.app.ui.BackgroundLayer
import com.authnest.app.ui.ScreenScaffold
import com.authnest.app.ui.SectionTitle
import com.authnest.app.ui.Tag
import com.authnest.app.ui.theme.AuthNestTheme

private enum class BgChoice { Keep, Staged, Removed }

@Composable
fun AppearanceScreen(c: AppContainer, nav: NavHostController) {
    val context = LocalContext.current
    val current by c.settings.appearance.collectAsState()
    var pending by remember { mutableStateOf(current) }
    var bg by remember { mutableStateOf(BgChoice.Keep) }
    var stageVersion by remember { mutableIntStateOf(0) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            if (c.settings.stageBackground(uri)) { bg = BgChoice.Staged; stageVersion++ }
            else Toast.makeText(context, R.string.appearance_bg_failed, Toast.LENGTH_LONG).show()
        }
    }

    val previewFile = when (bg) {
        BgChoice.Staged -> c.settings.stagedFile
        BgChoice.Keep -> if (current.hasBackground) c.settings.backgroundFile else null
        BgChoice.Removed -> null
    }
    val changed = pending.mode != current.mode || pending.accent != current.accent ||
        pending.bgOpacity != current.bgOpacity || bg != BgChoice.Keep

    ScreenScaffold(title = stringResource(R.string.settings_appearance), onBack = { nav.popBackStack() }) { pad ->
        Column(
            Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionTitle(stringResource(R.string.appearance_preview))
            AuthNestTheme(pending, applySystemBars = false) {
                Box(
                    Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.background)
                        .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(18.dp))
                ) {
                    if (previewFile != null) {
                        BackgroundLayer(previewFile, current.bgVersion + stageVersion, pending.bgOpacity, Modifier.fillMaxWidth().height(190.dp))
                    }
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppCard {
                            Text(stringResource(R.string.appearance_sample_title), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.appearance_sample_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button(onClick = {}) { Text(stringResource(R.string.save)) }
                                Tag("main", MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            SectionTitle(stringResource(R.string.appearance_mode))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { m ->
                    FilterChip(
                        selected = pending.mode == m, onClick = { pending = pending.copy(mode = m) },
                        label = {
                            Text(stringResource(when (m) {
                                ThemeMode.System -> R.string.appearance_system
                                ThemeMode.Light -> R.string.appearance_light
                                ThemeMode.Dark -> R.string.appearance_dark
                            }))
                        }
                    )
                }
            }

            SectionTitle(stringResource(R.string.appearance_accent))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Accent.entries.forEach { a ->
                    val selected = pending.accent == a
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Color(a.dark))
                            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable { pending = pending.copy(accent = a) }
                    )
                }
            }

            SectionTitle(stringResource(R.string.appearance_background))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Text(stringResource(R.string.appearance_choose_image))
                }
                OutlinedButton(onClick = { bg = BgChoice.Removed }, enabled = previewFile != null) {
                    Text(stringResource(R.string.appearance_remove_image))
                }
            }
            Text(stringResource(R.string.appearance_opacity, (pending.bgOpacity * 100).toInt()), style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = pending.bgOpacity, onValueChange = { pending = pending.copy(bgOpacity = it) },
                valueRange = 0.05f..0.6f, enabled = previewFile != null
            )
            Text(stringResource(R.string.appearance_readability), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Button(
                enabled = changed, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val hasBg = when (bg) {
                        BgChoice.Staged -> c.settings.commitStagedBackground()
                        BgChoice.Keep -> current.hasBackground
                        BgChoice.Removed -> { c.settings.removeBackground(); false }
                    }
                    c.settings.saveAppearance(pending.copy(hasBackground = hasBg, bgVersion = current.bgVersion + 1))
                    bg = BgChoice.Keep
                    Toast.makeText(context, R.string.saved_ok, Toast.LENGTH_SHORT).show()
                }
            ) { Text(stringResource(R.string.appearance_apply)) }
            OutlinedButton(
                enabled = changed, modifier = Modifier.fillMaxWidth(),
                onClick = { c.settings.discardStaged(); pending = current; bg = BgChoice.Keep }
            ) { Text(stringResource(R.string.appearance_discard)) }
            androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
        }
    }
}
