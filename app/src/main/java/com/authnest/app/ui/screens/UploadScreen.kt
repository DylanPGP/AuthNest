package com.authnest.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.authnest.app.core.PathSafety
import com.authnest.app.core.SensitiveReason
import com.authnest.app.core.formatSize
import com.authnest.app.data.upload.Busy
import com.authnest.app.data.upload.Outcome
import com.authnest.app.data.upload.Phase
import com.authnest.app.data.upload.PlanItem
import com.authnest.app.data.upload.RemoteState
import com.authnest.app.ui.AppCard
import com.authnest.app.ui.Dropdown
import com.authnest.app.ui.ErrorBox
import com.authnest.app.ui.Routes
import com.authnest.app.ui.ScreenScaffold
import com.authnest.app.ui.SectionTitle
import com.authnest.app.ui.Tag
import com.authnest.app.ui.WarningBox
import com.authnest.app.ui.openUrl
import com.authnest.app.ui.rememberLoader
import com.authnest.app.ui.theme.StatusColors

private data class TreeRow(val key: String, val depth: Int, val name: String, val item: PlanItem?)

private fun buildRows(items: List<PlanItem>, finalOf: (PlanItem) -> String): List<TreeRow> {
    val rows = ArrayList<TreeRow>()
    val seen = HashSet<String>()
    items.map { it to finalOf(it) }.sortedBy { it.second.lowercase() }.forEach { (item, path) ->
        val segs = path.split('/')
        var acc = ""
        for (i in 0 until segs.size - 1) {
            acc += segs[i] + "/"
            if (seen.add(acc)) rows += TreeRow("d:$acc", i, segs[i], null)
        }
        rows += TreeRow("f:" + item.path, segs.size - 1, segs.last(), item)
    }
    return rows
}

@Composable
fun reasonLabel(r: SensitiveReason): String = stringResource(
    when (r) {
        SensitiveReason.EnvFile -> R.string.sens_env
        SensitiveReason.PrivateKeyFile -> R.string.sens_key_file
        SensitiveReason.KeystoreFile -> R.string.sens_keystore
        SensitiveReason.CredentialsFile -> R.string.sens_credentials
        SensitiveReason.TokenFile -> R.string.sens_token_file
        SensitiveReason.PasswordFile -> R.string.sens_password
        SensitiveReason.PrivateKeyContent -> R.string.sens_key_content
        SensitiveReason.TokenContent -> R.string.sens_token_content
    }
)

@Composable
fun UploadScreen(c: AppContainer, nav: NavHostController, initRepo: String, initBranch: String, initDir: String) {
    val ctrl = c.upload
    val st by ctrl.state.collectAsState()
    val repos by c.session.repos.collectAsState()
    val identity by c.settings.identity.collectAsState()
    val context = LocalContext.current

    var repoFull by rememberSaveable { mutableStateOf(initRepo.ifBlank { c.settings.lastRepo.orEmpty() }) }
    var branch by rememberSaveable { mutableStateOf(initBranch) }
    var destDir by rememberSaveable { mutableStateOf(initDir) }
    var message by rememberSaveable { mutableStateOf("") }
    var includeRoot by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }

    val repo = repos.firstOrNull { it.fullName == repoFull }
    LaunchedEffect(repo?.fullName) { if (repo != null && branch.isBlank()) branch = repo.defaultBranch }
    LaunchedEffect(identity.defaultMessage) {
        if (message.isBlank()) message = identity.defaultMessage.ifBlank { context.getString(R.string.upload_default_message) }
    }
    val branchesLoader = rememberLoader(repoFull) { if (repo == null) emptyList() else c.api.branches(repo.owner, repo.name) }
    val branches = branchesLoader.value.orEmpty()

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) ctrl.pickFolder(uri) }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) ctrl.pickZip(uri) }
    val filesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) ctrl.pickFiles(uris) }

    val key = ctrl.checkKey(repoFull, branch, destDir, includeRoot)
    val checked = st.checkKey == key
    val destValid = destDir.isBlank() || PathSafety.normalizeEntry(destDir) != null
    val destClean = if (destDir.isBlank() || !destValid) "" else PathSafety.normalizeEntry(destDir).orEmpty()
    val rows = remember(st.items, destClean, includeRoot, st.rootName) {
        buildRows(st.items) { ctrl.finalPath(it, destClean, includeRoot, st.rootName) }
    }
    val selected = st.items.filter { it.selected && !it.tooLarge }
    val sensitiveCount = st.items.count { it.sensitive.isNotEmpty() }
    val sensitiveSelected = selected.count { it.sensitive.isNotEmpty() }
    val toUpload = selected.filter { it.remote != RemoteState.Same && (it.remote != RemoteState.Different || it.overwrite) }
    val busy = st.busy != null
    val issues = identity.issues()

    ScreenScaffold(title = stringResource(R.string.nav_upload)) { pad ->
        LazyColumn(
            Modifier.padding(pad).imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                AppCard {
                    Text(stringResource(R.string.upload_source), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({ folderPicker.launch(null) }, Modifier.weight(1f), enabled = !busy, contentPadding = PaddingValues(8.dp)) {
                            Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.upload_folder), maxLines = 1)
                        }
                        FilledTonalButton(
                            { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                            Modifier.weight(1f), enabled = !busy, contentPadding = PaddingValues(8.dp)
                        ) {
                            Icon(Icons.Default.FolderZip, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("ZIP", maxLines = 1)
                        }
                        FilledTonalButton({ filesPicker.launch(arrayOf("*/*")) }, Modifier.weight(1f), enabled = !busy, contentPadding = PaddingValues(8.dp)) {
                            Icon(Icons.Default.Description, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.upload_files), maxLines = 1)
                        }
                    }
                    if (st.sourceName != null) {
                        Spacer(Modifier.height(10.dp))
                        if (st.busy == Busy.Scanning) {
                            Text(stringResource(R.string.upload_scanning, st.scanned), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                        } else {
                            Text(
                                stringResource(R.string.upload_summary, st.items.size, selected.size),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (st.skippedIgnored > 0) Text(stringResource(R.string.upload_skipped_ignored, st.skippedIgnored), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { ctrl.reset() }) { Text(stringResource(R.string.upload_clear)) }
                        }
                    }
                }
            }
            if (st.skippedUnsafe > 0) item { WarningBox(stringResource(R.string.upload_skipped_unsafe, st.skippedUnsafe)) }
            if (st.truncated) item { WarningBox(stringResource(R.string.upload_truncated)) }
            if (sensitiveCount > 0) {
                item {
                    WarningBox(stringResource(R.string.upload_sensitive_warning, sensitiveCount))
                }
            }

            item {
                AppCard {
                    Text(stringResource(R.string.upload_destination), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Dropdown(
                        label = repoFull.ifBlank { stringResource(R.string.upload_choose_repo) },
                        options = repos, optionLabel = { it.fullName },
                        onSelect = { repoFull = it.fullName; branch = ""; c.settings.lastRepo = it.fullName }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        branch, { branch = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.upload_branch)) },
                        supportingText = {
                            if (repo != null && branch.isNotBlank() && branches.isNotEmpty() && branch !in branches) {
                                Text(stringResource(R.string.upload_branch_new, repo.defaultBranch))
                            }
                        }
                    )
                    if (branches.isNotEmpty()) {
                        Dropdown(label = stringResource(R.string.upload_existing_branches), options = branches, optionLabel = { it }, onSelect = { branch = it })
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        destDir, { destDir = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.upload_dest_dir)) },
                        isError = !destValid,
                        supportingText = { Text(stringResource(if (destValid) R.string.upload_dest_dir_hint else R.string.err_invalid_destination)) }
                    )
                    if (st.rootName != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                            Text(stringResource(R.string.upload_include_root, st.rootName.orEmpty()), Modifier.weight(1f))
                            Switch(includeRoot, { includeRoot = it })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        message, { message = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.commit_message)) }, maxLines = 4
                    )
                    Spacer(Modifier.height(4.dp))
                    val who = if (identity.authorName.isNotBlank()) "${identity.authorName} <${identity.authorEmail}>" else stringResource(R.string.upload_identity_default)
                    Text(stringResource(R.string.upload_identity, who), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { nav.navigate(Routes.IDENTITY) }) { Text(stringResource(R.string.upload_edit_identity)) }
                    if (issues.isNotEmpty()) Text(stringResource(R.string.err_invalid_identity), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }

            if (st.items.isNotEmpty()) {
                item {
                    Column {
                        SectionTitle(stringResource(R.string.upload_structure))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ ctrl.selectAll(true, false) }, enabled = !busy) { Text(stringResource(R.string.upload_select_safe)) }
                            OutlinedButton({ ctrl.selectAll(false, false) }, enabled = !busy) { Text(stringResource(R.string.upload_select_none)) }
                        }
                    }
                }
                items(rows, key = { it.key }) { row ->
                    val item = row.item
                    Row(Modifier.fillMaxWidth().padding(start = (row.depth * 14).dp), verticalAlignment = Alignment.CenterVertically) {
                        if (item == null) {
                            Icon(Icons.Default.Folder, null, Modifier.padding(horizontal = 12.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(row.name, style = MaterialTheme.typography.titleSmall)
                        } else {
                            Checkbox(item.selected, { ctrl.toggle(item.path) }, enabled = !item.tooLarge && !busy)
                            Column(Modifier.weight(1f)) {
                                Text(row.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(formatSize(item.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (item.generated) Tag(".gitkeep", StatusColors.neutral)
                                    if (item.tooLarge) Tag(stringResource(R.string.upload_too_large), StatusColors.bad)
                                    when (item.remote) {
                                        RemoteState.New -> Tag(stringResource(R.string.upload_state_new), StatusColors.ok)
                                        RemoteState.Same -> Tag(stringResource(R.string.upload_state_same), StatusColors.neutral)
                                        RemoteState.Different -> Tag(stringResource(R.string.upload_state_conflict), StatusColors.warn)
                                        RemoteState.Unknown -> {}
                                    }
                                }
                                item.sensitive.forEach { Tag(reasonLabel(it), StatusColors.warn) }
                                if (item.remote == RemoteState.Different) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(item.overwrite, { ctrl.setOverwrite(item.path, it) })
                                        Text(stringResource(R.string.upload_overwrite), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (st.treeTruncated && checked) WarningBox(stringResource(R.string.upload_tree_truncated))
                    st.progress?.let { p ->
                        val label = when (p.phase) {
                            Phase.Preparing -> stringResource(R.string.up_phase_prepare)
                            Phase.Blobs -> stringResource(R.string.up_phase_blobs, p.done, p.total)
                            Phase.Trees -> stringResource(R.string.up_phase_trees, p.done, p.total)
                            Phase.Committing -> stringResource(R.string.up_phase_commit)
                        }
                        Text(label)
                        if (p.total > 0 && p.phase != Phase.Preparing) {
                            LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
                        } else LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    if (st.busy == Busy.Checking) { Text(stringResource(R.string.upload_checking)); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    if (st.busy == Busy.Uploading) {
                        OutlinedButton(onClick = { ctrl.cancel() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
                    } else {
                        OutlinedButton(
                            onClick = { if (repo != null) ctrl.preflight(repo, branch, destDir, includeRoot) },
                            enabled = repo != null && branch.isNotBlank() && selected.isNotEmpty() && destValid && !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(stringResource(R.string.upload_check)) }
                        Button(
                            onClick = { confirm = true },
                            enabled = repo != null && checked && toUpload.isNotEmpty() && !busy && issues.isEmpty() && message.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) { Text(stringResource(R.string.upload_start, toUpload.size)) }
                        if (!checked && selected.isNotEmpty()) {
                            Text(stringResource(R.string.upload_check_first), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    when (val o = st.outcome) {
                        is Outcome.Success -> AppCard {
                            Text(stringResource(R.string.upload_success, o.files), color = StatusColors.ok, style = MaterialTheme.typography.titleSmall)
                            if (o.url.isNotBlank()) TextButton(onClick = { openUrl(context, o.url) }) { Text(stringResource(R.string.upload_open_commit)) }
                            TextButton(onClick = { ctrl.reset() }) { Text(stringResource(R.string.upload_new)) }
                        }
                        is Outcome.Failure -> ErrorBox(o.error)
                        Outcome.Cancelled -> Text(stringResource(R.string.upload_cancelled), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        null -> {}
                    }
                }
            }
        }
    }

    if (confirm && repo != null) {
        val conflicts = toUpload.count { it.remote == RemoteState.Different }
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.upload_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.upload_confirm_body, toUpload.size, repo.fullName, branch))
                    if (!repo.isPrivate) Text(stringResource(R.string.upload_confirm_public), color = StatusColors.warn)
                    if (sensitiveSelected > 0) Text(stringResource(R.string.upload_confirm_sensitive, sensitiveSelected), color = StatusColors.warn)
                    if (conflicts > 0) Text(stringResource(R.string.upload_confirm_overwrite, conflicts), color = StatusColors.warn)
                }
            },
            confirmButton = {
                Button(onClick = {
                    confirm = false
                    ctrl.upload(repo, branch, destDir, includeRoot, message, identity)
                }) { Text(stringResource(R.string.upload_confirm_go)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
