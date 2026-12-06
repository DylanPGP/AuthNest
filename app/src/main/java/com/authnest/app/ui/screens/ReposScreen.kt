package com.authnest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.authnest.app.AppContainer
import com.authnest.app.R
import com.authnest.app.ui.EmptyState
import com.authnest.app.ui.ErrorBox
import com.authnest.app.ui.LoadingBox
import com.authnest.app.ui.Routes
import com.authnest.app.ui.ScreenScaffold
import com.authnest.app.ui.describeError
import kotlinx.coroutines.launch

@Composable
fun ReposScreen(c: AppContainer, nav: NavHostController) {
    val repos by c.session.repos.collectAsState()
    val loading by c.session.loadingRepos.collectAsState()
    val error by c.session.reposError.collectAsState()
    var query by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    val filtered = repos.filter { query.isBlank() || it.fullName.contains(query.trim(), ignoreCase = true) }

    ScreenScaffold(
        title = stringResource(R.string.nav_repos),
        actions = {
            IconButton(onClick = { c.session.refreshReposAsync() }) {
                Icon(Icons.Default.Refresh, stringResource(R.string.refresh))
            }
        },
        floating = {
            FloatingActionButton(onClick = { creating = true }) {
                Icon(Icons.Default.Add, stringResource(R.string.repo_create))
            }
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.repo_search)) },
                    leadingIcon = { Icon(Icons.Default.Search, null) }
                )
            }
            error?.let { e -> item { ErrorBox(e, onRetry = { c.session.refreshReposAsync() }) } }
            if (loading && repos.isEmpty()) item { LoadingBox() }
            if (!loading && filtered.isEmpty() && error == null) {
                item { EmptyState(Icons.Default.Folder, stringResource(R.string.repo_none)) }
            }
            items(filtered, key = { it.id }) { r ->
                RepoCard(r) {
                    c.settings.lastRepo = r.fullName
                    nav.navigate(Routes.repo(r.owner, r.name))
                }
            }
        }
    }

    if (creating) {
        CreateRepoDialog(c, onDismiss = { creating = false }, onCreated = { owner, name ->
            creating = false
            c.session.refreshReposAsync()
            nav.navigate(Routes.repo(owner, name))
        })
    }
}

@Composable
private fun CreateRepoDialog(c: AppContainer, onDismiss: () -> Unit, onCreated: (String, String) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var isPrivate by remember { mutableStateOf(true) }   // private by default: nothing becomes public by accident
    var readme by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val validName = name.isNotBlank() && name.matches(Regex("[A-Za-z0-9._-]+"))

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.repo_create)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    name, { name = it.trim() }, singleLine = true, label = { Text(stringResource(R.string.repo_name)) },
                    isError = name.isNotEmpty() && !validName,
                    supportingText = { if (name.isNotEmpty() && !validName) Text(stringResource(R.string.repo_name_invalid)) }
                )
                OutlinedTextField(desc, { desc = it }, label = { Text(stringResource(R.string.repo_description)) }, maxLines = 3)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(if (isPrivate) R.string.visibility_private else R.string.visibility_public), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(if (isPrivate) R.string.repo_private_hint else R.string.repo_public_hint),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.repo_add_readme), Modifier.weight(1f))
                    Switch(checked = readme, onCheckedChange = { readme = it })
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                enabled = validName && !busy,
                onClick = {
                    busy = true; error = null
                    scope.launch {
                        try {
                            val r = c.api.createRepo(name, desc, isPrivate, readme)
                            onCreated(r.owner, r.name)
                        } catch (e: Exception) {
                            error = describeError(context, e)
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { if (busy) CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } }
    )
}
