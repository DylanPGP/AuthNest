package com.authnest.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.authnest.app.AppContainer
import com.authnest.app.R
import com.authnest.app.core.formatSize
import com.authnest.app.data.github.Entry
import com.authnest.app.data.github.GitHubException
import com.authnest.app.data.github.Repo
import com.authnest.app.data.upload.GitUploader
import com.authnest.app.data.upload.UploadFile
import com.authnest.app.ui.AppCard
import com.authnest.app.ui.Dropdown
import com.authnest.app.ui.EmptyState
import com.authnest.app.ui.ErrorBox
import com.authnest.app.ui.Load
import com.authnest.app.ui.LoadingBox
import com.authnest.app.ui.Routes
import com.authnest.app.ui.ScreenScaffold
import com.authnest.app.ui.Tag
import com.authnest.app.ui.describeError
import com.authnest.app.ui.rememberLoader
import com.authnest.app.ui.openUrl
import com.authnest.app.ui.theme.StatusColors
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

@Composable
fun RepoScreen(c: AppContainer, nav: NavHostController, owner: String, name: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val repoLoader = rememberLoader(owner, name) { c.api.getRepo(owner, name) }
    val branchesLoader = rememberLoader(owner, name) { c.api.branches(owner, name) }
    var branch by rememberSaveable { mutableStateOf("") }
    var path by rememberSaveable { mutableStateOf("") }
    val repo = repoLoader.value

    LaunchedEffect(repo) { if (repo != null && branch.isEmpty()) branch = repo.defaultBranch }
    LaunchedEffect(owner, name) { c.settings.lastRepo = "$owner/$name" }

    val listing = rememberLoader(owner, name, branch, path) {
        if (branch.isEmpty()) emptyList() else c.api.listContents(owner, name, path, branch)
    }

    var showInfo by remember { mutableStateOf(false) }
    var fabOpen by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf(false) }

    BackHandler(enabled = path.isNotEmpty()) { path = path.substringBeforeLast('/', "") }

    ScreenScaffold(
        title = name,
        onBack = { if (path.isNotEmpty()) path = path.substringBeforeLast('/', "") else nav.popBackStack() },
        actions = {
            IconButton(onClick = { listing.reload() }) { Icon(Icons.Default.Refresh, stringResource(R.string.refresh)) }
            IconButton(onClick = { showInfo = true }) { Icon(Icons.Default.Info, stringResource(R.string.repo_info)) }
        },
        floating = {
            Box {
                FloatingActionButton(onClick = { fabOpen = true }) { Icon(Icons.Default.Add, stringResource(R.string.add)) }
                DropdownMenu(expanded = fabOpen, onDismissRequest = { fabOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.file_new)) },
                        leadingIcon = { Icon(Icons.Default.NoteAdd, null) },
                        onClick = {
                            fabOpen = false
                            nav.navigate(Routes.file(owner, name, branch, if (path.isEmpty()) "" else "$path/", isNew = true))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.folder_new)) },
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, null) },
                        onClick = { fabOpen = false; newFolder = true }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.upload_here)) },
                        leadingIcon = { Icon(Icons.Default.CloudUpload, null) },
                        onClick = { fabOpen = false; nav.navigate(Routes.upload("$owner/$name", branch, path)) }
                    )
                }
            }
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val branches = branchesLoader.value.orEmpty().ifEmpty { listOfNotNull(branch.ifEmpty { null }) }
                        Dropdown(
                            label = branch.ifEmpty { "…" }, options = branches, optionLabel = { it },
                            onSelect = { branch = it; path = "" }, modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { nav.navigate(Routes.actions("$owner/$name")) }) {
                            Icon(Icons.Default.Bolt, null, Modifier.size(18.dp))
                        }
                        OutlinedButton(onClick = { nav.navigate(Routes.releases("$owner/$name")) }) {
                            Icon(Icons.Default.NewReleases, null, Modifier.size(18.dp))
                        }
                    }
                    Text(
                        "/" + path, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            when (val st = listing.state) {
                is Load.Loading -> item { LoadingBox() }
                is Load.Fail -> item {
                    val e = st.error
                    if (e is GitHubException && e.isEmptyRepository) {
                        EmptyState(Icons.Default.Folder, stringResource(R.string.repo_empty))
                    } else ErrorBox(e, onRetry = { listing.reload() })
                }
                is Load.Ok -> {
                    val sorted = st.value.sortedWith(compareBy<Entry>({ !it.isDir }, { it.name.lowercase() }))
                    if (sorted.isEmpty()) item { EmptyState(Icons.Default.Folder, stringResource(R.string.folder_empty)) }
                    items(sorted, key = { it.path }) { e ->
                        AppCard(onClick = {
                            when {
                                e.isDir -> path = e.path
                                e.isFile -> nav.navigate(Routes.file(owner, name, branch, e.path))
                            }
                        }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(
                                    if (e.isDir) Icons.Default.Folder else Icons.Default.Description, null,
                                    tint = if (e.isDir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(e.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (e.isFile) Text(formatSize(e.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (!e.isDir && !e.isFile) Tag(e.type, StatusColors.neutral)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showInfo && repo != null) {
        RepoInfoDialog(c, repo, onDismiss = { showInfo = false }, onChanged = { repoLoader.reload(); c.session.refreshReposAsync() }, onDeleted = {
            showInfo = false
            c.session.refreshReposAsync()
            nav.popBackStack()
        })
    }

    if (newFolder) {
        var folderName by remember { mutableStateOf("") }
        val valid = folderName.isNotBlank() && !folderName.contains('/') && folderName != "." && folderName != ".." && folderName != ".git"
        AlertDialog(
            onDismissRequest = { newFolder = false },
            title = { Text(stringResource(R.string.folder_new)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(folderName, { folderName = it.trim() }, singleLine = true, label = { Text(stringResource(R.string.folder_name)) })
                    Text(stringResource(R.string.folder_gitkeep_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(enabled = valid, onClick = {
                    val target = (if (path.isEmpty()) "" else "$path/") + folderName + "/.gitkeep"
                    newFolder = false
                    scope.launch {
                        try {
                            val id = c.settings.identity.value
                            val entry = GitUploader.addEntry(target, c.api.createBlob(owner, name, ByteArray(0)))
                            GitUploader.commitEntries(
                                c.api, owner, name, branch, listOf(entry),
                                context.getString(R.string.folder_commit_message, folderName), id.toCommitIdentity()
                            )
                            listing.reload()
                        } catch (e: Exception) {
                            Toast.makeText(context, describeError(context, e), Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text(stringResource(R.string.create)) }
            },
            dismissButton = { TextButton(onClick = { newFolder = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun RepoInfoDialog(c: AppContainer, repo: Repo, onDismiss: () -> Unit, onChanged: () -> Unit, onDeleted: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var desc by remember { mutableStateOf(repo.description.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val canAdmin = repo.perms?.admin == true
    val canPush = repo.perms?.push == true

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(repo.fullName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tag(stringResource(if (repo.isPrivate) R.string.visibility_private else R.string.visibility_public), if (repo.isPrivate) StatusColors.warn else StatusColors.info)
                    Tag(stringResource(R.string.repo_default_branch, repo.defaultBranch), StatusColors.neutral)
                    if (repo.archived) Tag(stringResource(R.string.repo_archived), StatusColors.neutral)
                }
                OutlinedTextField(
                    desc, { desc = it }, label = { Text(stringResource(R.string.repo_description)) },
                    enabled = canPush && !busy, modifier = Modifier.fillMaxWidth(), maxLines = 4
                )
                if (!canPush) Text(stringResource(R.string.repo_no_write), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { openUrl(context, repo.htmlUrl) }) { Text(stringResource(R.string.open_on_github)) }
                HorizontalDivider()
                Text(stringResource(R.string.repo_danger), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                OutlinedButton(
                    onClick = { confirmDelete = true }, enabled = canAdmin && !busy,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.repo_delete)) }
                if (!canAdmin) {
                    Text(stringResource(R.string.repo_delete_unavailable), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(stringResource(R.string.repo_delete_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(enabled = canPush && !busy && desc != repo.description.orEmpty(), onClick = {
                busy = true; error = null
                scope.launch {
                    try {
                        c.api.updateDescription(repo.owner, repo.name, desc)
                        onChanged(); onDismiss()
                    } catch (e: Exception) {
                        error = describeError(context, e)
                    } finally { busy = false }
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.close)) } }
    )

    if (confirmDelete) {
        var typed by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!busy) confirmDelete = false },
            title = { Text(stringResource(R.string.repo_delete_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.repo_delete_confirm_body, repo.fullName))
                    Text(repo.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(typed, { typed = it }, singleLine = true, label = { Text(stringResource(R.string.repo_delete_type)) })
                }
            },
            confirmButton = {
                Button(
                    enabled = typed == repo.name && !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                c.api.deleteRepo(repo.owner, repo.name)
                                onDeleted()
                            } catch (e: Exception) {
                                error = describeError(context, e); confirmDelete = false
                            } finally { busy = false }
                        }
                    }
                ) { Text(stringResource(R.string.repo_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }, enabled = !busy) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
