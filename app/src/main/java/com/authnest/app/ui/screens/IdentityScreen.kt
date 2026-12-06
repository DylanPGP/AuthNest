package com.authnest.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.authnest.app.AppContainer
import com.authnest.app.R
import com.authnest.app.data.prefs.GitIdentity
import com.authnest.app.ui.AppCard
import com.authnest.app.ui.ScreenScaffold
import com.authnest.app.ui.SectionTitle

@Composable
fun IdentityScreen(c: AppContainer, nav: NavHostController) {
    val context = LocalContext.current
    val user by c.session.user.collectAsState()
    val saved by c.settings.identity.collectAsState()
    var id by remember { mutableStateOf(saved) }
    val issues = id.issues()

    @Composable
    fun field(label: String, value: String, hint: String? = null, single: Boolean = true, onChange: (String) -> Unit) {
        OutlinedTextField(
            value, onChange, modifier = Modifier.fillMaxWidth(), singleLine = single,
            label = { Text(label) }, supportingText = if (hint != null) { { Text(hint) } } else null
        )
    }

    ScreenScaffold(title = stringResource(R.string.settings_identity), onBack = { nav.popBackStack() }) { pad ->
        Column(
            Modifier.padding(pad).padding(horizontal = 16.dp).imePadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.identity_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SectionTitle(stringResource(R.string.identity_author))
            AppCard {
                field(stringResource(R.string.identity_name), id.authorName) { id = id.copy(authorName = it) }
                field(stringResource(R.string.identity_email), id.authorEmail) { id = id.copy(authorEmail = it.trim()) }
                field(stringResource(R.string.identity_date), id.authorDate, stringResource(R.string.identity_date_hint)) { id = id.copy(authorDate = it.trim()) }
                OutlinedButton(
                    enabled = user != null,
                    onClick = {
                        user?.let { u ->
                            id = id.copy(
                                authorName = id.authorName.ifBlank { u.displayName },
                                authorEmail = u.noreplyEmail
                            )
                        }
                    }
                ) { Text(stringResource(R.string.identity_use_noreply)) }
            }
            SectionTitle(stringResource(R.string.identity_committer))
            AppCard {
                Text(stringResource(R.string.identity_committer_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                field(stringResource(R.string.identity_name), id.committerName) { id = id.copy(committerName = it) }
                field(stringResource(R.string.identity_email), id.committerEmail) { id = id.copy(committerEmail = it.trim()) }
                field(stringResource(R.string.identity_date), id.committerDate, stringResource(R.string.identity_date_hint)) { id = id.copy(committerDate = it.trim()) }
            }
            SectionTitle(stringResource(R.string.identity_message))
            AppCard {
                field(stringResource(R.string.identity_default_message), id.defaultMessage) { id = id.copy(defaultMessage = it) }
            }
            Text(stringResource(R.string.identity_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            issues.forEach {
                Text(
                    stringResource(
                        when (it) {
                            GitIdentity.Issue.NameWithoutEmail -> R.string.identity_issue_name_no_email
                            GitIdentity.Issue.EmailWithoutName -> R.string.identity_issue_email_no_name
                            GitIdentity.Issue.InvalidEmail -> R.string.identity_issue_email
                            GitIdentity.Issue.InvalidDate -> R.string.identity_issue_date
                            GitIdentity.Issue.DateWithoutIdentity -> R.string.identity_issue_date_no_identity
                        }
                    ),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
                )
            }
            Button(
                enabled = issues.isEmpty() && id != saved, modifier = Modifier.fillMaxWidth(),
                onClick = { c.settings.saveIdentity(id); Toast.makeText(context, R.string.saved_ok, Toast.LENGTH_SHORT).show() }
            ) { Text(stringResource(R.string.save)) }
            OutlinedButton(onClick = { id = GitIdentity() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.identity_clear)) }
            androidx.compose.foundation.layout.Spacer(Modifier.padding(8.dp))
        }
    }
}
