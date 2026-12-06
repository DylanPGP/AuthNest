package com.authnest.app.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.authnest.app.core.shortDate
import com.authnest.app.data.github.Release
import com.authnest.app.ui.AppCard
import com.authnest.app.ui.ConfirmDialog
import com.authnest.app.ui.Dropdown
import com.authnest.app.ui.EmptyState
import com.authnest.app.ui.ErrorBox
import com.authnest.app.ui.Load
import com.authnest.app.ui.LoadingBox
import com.authnest.app.ui.ScreenScaffold
import com.authnest.app.ui.Tag
import com.authnest.app.ui.describeError
import com.authnest.app.ui.openUrl
import com.authnest.app.ui.rememberFileSaver
import com.authnest.app.ui.rememberLoader
import com.authnest.app.ui.theme.StatusColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class Attach(val uri: Uri, val name: String, val size: Long)

private fun mimeFor(name: String, reported: String?): String = when {
    name.endsWith(".apk", true) -> "application/vnd.android.package-archive"
    name.endsWith(".zip", true) -> "application/zip"
    !reported.isNullOrBlank() && reported != "*/*" -> reported
    else -> "application/octet-stream"
}

@Composable
fun ReleasesScreen(c: AppContainer, nav: NavHostController, repoArg: String) {
    val repos by c.session.repos.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var repoFull by rememberSaveable { mutableStateOf(repoArg.ifBlank { c.settings.lastRepo.orEmpty() }) }
    val repo = repos.firstOrNull { it.fullName == repoFull }
    val canWrite = repo?.perms?.push == true
    val releases = rememberLoader(repoFull, repos.size) { if (repo == null) emptyList() else c.api.releases(repo.owner, repo.name) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Release?>(null) }
    val saver = rememberFileSaver { err ->
        Toast.makeText(context, if (err == null) context.getString(R.string.download_done) else describeError(context, err), Toast.LENGTH_LONG).show()
    }

    ScreenScaffold(
        title = stringResource(R.string.home_releases),
        onBack = { nav.popBackStack() },
        actions = { IconButton(onClick = { releases.reload() }) { Icon(Icons.Default.Refresh, stringResource(R.string.refresh)) } },
        floating = {
            if (repo != null && canWrite) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, stringResource(R.string.release_create)) }
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Dropdown(
                    label = repoFull.ifBlank { stringResource(R.string.upload_choose_repo) },
                    options = repos, optionLabel = { it.fullName },
                    onSelect = { repoFull = it.fullName; c.settings.lastRepo = it.fullName }
                )
            }
            if (repo == null) {
                item { EmptyState(Icons.Default.NewReleases, stringResource(R.string.pick_repo_first)) }
                return@LazyColumn
            }
            if (!canWrite) item { Text(stringResource(R.string.release_read_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            when (val st = releases.state) {
                is Load.Loading -> item { LoadingBox() }
                is Load.Fail -> item { ErrorBox(st.error, onRetry = { releases.reload() }) }
                is Load.Ok -> {
                    if (st.value.isEmpty()) item { EmptyState(Icons.Default.NewReleases, stringResource(R.string.release_none)) }
                    items(st.value, key = { it.id }) { r ->
                        var expanded by remember { mutableStateOf(false) }
                        AppCard(onClick = { expanded = !expanded }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(r.name?.ifBlank { null } ?: r.tag, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (r.draft) Tag(stringResource(R.string.release_draft), StatusColors.neutral)
                                if (r.prerelease) Tag(stringResource(R.string.release_prerelease), StatusColors.warn)
                            }
                            Text("${r.tag} · ${shortDate(r.date)} · " + stringResource(R.string.release_assets_count, r.assets.size),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (expanded) {
                                Spacer(Modifier.height(8.dp))
                                if (!r.body.isNullOrBlank()) Text(r.body, style = MaterialTheme.typography.bodyMedium)
                                r.assets.forEach { a ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(a.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${formatSize(a.size)} · ${a.downloads}↓", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton(onClick = {
                                            saver.save(a.name) { out -> c.api.downloadTo("/repos/${repo.owner}/${repo.name}/releases/assets/${a.id}", out) }
                                        }) { Icon(Icons.Default.Download, stringResource(R.string.download)) }
                                        if (canWrite) IconButton(onClick = {
                                            scope.launch {
                                                try { c.api.deleteAsset(repo.owner, repo.name, a.id); releases.reload() }
                                                catch (e: Exception) { Toast.makeText(context, describeError(context, e), Toast.LENGTH_LONG).show() }
                                            }
                                        }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { openUrl(context, r.htmlUrl) }) { Text(stringResource(R.string.open_on_github)) }
                                    if (canWrite) TextButton(onClick = { deleting = r }) {
                                        Text(stringResource(R.string.release_delete), color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { r ->
        ConfirmDialog(
            title = stringResource(R.string.release_delete_title),
            text = stringResource(R.string.release_delete_body, r.tag),
            confirmLabel = stringResource(R.string.delete), destructive = true,
            onDismiss = { deleting = null },
            onConfirm = {
                deleting = null
                scope.launch {
                    try { c.api.deleteRelease(repo!!.owner, repo.name, r.id); releases.reload() }
                    catch (e: Exception) { Toast.makeText(context, describeError(context, e), Toast.LENGTH_LONG).show() }
                }
            }
        )
    }

    if (creating && repo != null) {
        CreateReleaseDialog(c, repo.owner, repo.name, repo.defaultBranch, onDismiss = { creating = false }, onDone = { creating = false; releases.reload() })
    }
}

@Composable
private fun CreateReleaseDialog(c: AppContainer, owner: String, name: String, defaultBranch: String, onDismiss: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tag by remember { mutableStateOf("") }
    var target by remember { mutableStateOf(defaultBranch) }
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf(false) }
    var pre by remember { mutableStateOf(false) }
    var files by remember { mutableStateOf<List<Attach>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var fraction by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        files = files + uris.map { uri ->
            var n = uri.lastPathSegment ?: "asset"
            var s = -1L
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cur ->
                if (cur.moveToFirst()) {
                    cur.getString(0)?.let { n = it }
                    if (!cur.isNull(1)) s = cur.getLong(1)
                }
            }
            Attach(uri, n, s)
        }
    }

    fun start() {
        busy = true; error = null
        job = scope.launch {
            var created: Release? = null
            try {
                status = context.getString(R.string.release_creating)
                val rel = c.api.createRelease(owner, name, tag.trim(), target.trim(), title.trim(), notes, draft, pre)
                created = rel
                files.forEachIndexed { i, a ->
                    status = context.getString(R.string.release_uploading, i + 1, files.size, a.name)
                    fraction = 0f
                    val len = if (a.size >= 0) a.size else context.contentResolver.openInputStream(a.uri)?.use { it.readBytes().size.toLong() } ?: 0L
                    c.api.uploadReleaseAsset(
                        owner, name, rel.id, a.name, mimeFor(a.name, context.contentResolver.getType(a.uri)), len,
                        open = { context.contentResolver.openInputStream(a.uri) ?: throw java.io.IOException("Cannot open file") },
                        onProgress = { sent -> if (len > 0) fraction = (sent.toFloat() / len).coerceIn(0f, 1f) }
                    )
                }
                Toast.makeText(context, R.string.release_created, Toast.LENGTH_SHORT).show()
                onDone()
            } catch (e: CancellationException) {
                error = context.getString(R.string.upload_cancelled)
                if (created != null) error += "\n" + context.getString(R.string.release_partial)
            } catch (e: Exception) {
                error = describeError(context, e)
                if (created != null) error += "\n" + context.getString(R.string.release_partial)
            } finally {
                busy = false; status = null; fraction = null
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.release_create)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(tag, { tag = it }, singleLine = true, enabled = !busy, label = { Text(stringResource(R.string.release_tag)) })
                OutlinedTextField(target, { target = it }, singleLine = true, enabled = !busy, label = { Text(stringResource(R.string.release_target)) })
                OutlinedTextField(title, { title = it }, singleLine = true, enabled = !busy, label = { Text(stringResource(R.string.release_title)) })
                OutlinedTextField(notes, { notes = it }, enabled = !busy, minLines = 3, maxLines = 6, label = { Text(stringResource(R.string.release_notes)) })
                Row(verticalAlignment = Alignment.CenterVertically) { Text(stringResource(R.string.release_draft), Modifier.weight(1f)); Switch(draft, { draft = it }, enabled = !busy) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text(stringResource(R.string.release_prerelease), Modifier.weight(1f)); Switch(pre, { pre = it }, enabled = !busy) }
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy) { Text(stringResource(R.string.release_add_assets)) }
                files.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${a.name}" + if (a.size >= 0) " (${formatSize(a.size)})" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!busy) IconButton(onClick = { files = files - a }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                    }
                }
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (busy) {
                    val f = fraction
                    if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            if (busy) TextButton(onClick = { job?.cancel() }) { Text(stringResource(R.string.cancel)) }
            else Button(enabled = tag.isNotBlank() && target.isNotBlank(), onClick = { start() }) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { if (!busy) TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}
