package com.authnest.app.ui.screens

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.authnest.app.AppContainer
import com.authnest.app.R
import com.authnest.app.data.TokenKind
import com.authnest.app.ui.AppCard
import com.authnest.app.ui.ConfirmDialog
import com.authnest.app.ui.Routes
import com.authnest.app.ui.ScreenScaffold
import com.authnest.app.ui.SectionTitle
import com.authnest.app.ui.Tag
import com.authnest.app.ui.describeError
import com.authnest.app.ui.openUrl
import com.authnest.app.ui.theme.StatusColors
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SettingsScreen(c: AppContainer, nav: NavHostController) {
    val context = LocalContext.current
    val user by c.session.user.collectAsState()
    val info by c.session.tokenInfo.collectAsState()
    var replacing by remember { mutableStateOf(false) }
    var disconnecting by remember { mutableStateOf(false) }

    val currentLang = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { Locale.getDefault().language }.take(2)
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }

    ScreenScaffold(title = stringResource(R.string.nav_settings)) { pad ->
        Column(
            Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionTitle(stringResource(R.string.settings_account))
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AsyncImage(user?.avatarUrl, null, Modifier.size(48.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                    Column {
                        Text(user?.displayName.orEmpty(), style = MaterialTheme.typography.titleMedium)
                        Text("@" + user?.login.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val kindLabel = when (info?.kind) {
                        TokenKind.FineGrained -> stringResource(R.string.token_fine_grained)
                        TokenKind.Classic -> stringResource(R.string.token_classic)
                        else -> stringResource(R.string.token_unknown)
                    }
                    Tag(kindLabel, StatusColors.info)
                    info?.expiresAt?.let { Tag(stringResource(R.string.token_expires, it), StatusColors.warn) }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { replacing = true }) { Text(stringResource(R.string.settings_replace_token)) }
                    OutlinedButton(onClick = { disconnecting = true }) { Text(stringResource(R.string.settings_disconnect)) }
                }
            }
            NavRow(Icons.Default.Key, stringResource(R.string.settings_permissions), stringResource(R.string.settings_permissions_sub)) { nav.navigate(Routes.PERMISSIONS) }
            NavRow(Icons.Default.Badge, stringResource(R.string.settings_identity), stringResource(R.string.settings_identity_sub)) { nav.navigate(Routes.IDENTITY) }
            NavRow(Icons.Default.Palette, stringResource(R.string.settings_appearance), stringResource(R.string.settings_appearance_sub)) { nav.navigate(Routes.APPEARANCE) }

            SectionTitle(stringResource(R.string.settings_language))
            AppCard {
                listOf("en" to stringResource(R.string.lang_english), "es" to stringResource(R.string.lang_spanish)).forEach { (tag, label) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = currentLang == tag, onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) })
                        Text(label)
                    }
                }
            }

            SectionTitle(stringResource(R.string.settings_about))
            AppCard {
                Text(stringResource(R.string.settings_version, version), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.settings_privacy_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.settings_security_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (disconnecting) {
        ConfirmDialog(
            title = stringResource(R.string.settings_disconnect),
            text = stringResource(R.string.settings_disconnect_body),
            confirmLabel = stringResource(R.string.settings_disconnect), destructive = true,
            onDismiss = { disconnecting = false },
            onConfirm = { disconnecting = false; c.upload.reset(); c.session.disconnect() }
        )
    }
    if (replacing) ReplaceTokenDialog(c) { replacing = false }
}

@Composable
private fun NavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ReplaceTokenDialog(c: AppContainer, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.settings_replace_token)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    token, { token = it.trim() }, singleLine = true, label = { Text(stringResource(R.string.login_token_label)) },
                    visualTransformation = PasswordVisualTransformation()
                )
                Text(stringResource(R.string.settings_replace_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { openUrl(context, TOKEN_PAGE) }) { Text(stringResource(R.string.login_create_token)) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(enabled = token.isNotBlank() && !busy, onClick = {
                busy = true; error = null
                scope.launch {
                    try { c.session.connect(token); onDismiss() }
                    catch (e: Exception) { error = describeError(context, e) }
                    finally { busy = false }
                }
            }) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } }
    )
}
