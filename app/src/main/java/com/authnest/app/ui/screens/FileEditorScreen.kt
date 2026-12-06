package com.authnest.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.authnest.app.AppContainer
import com.authnest.app.R
import com.authnest.app.core.PathSafety
import com.authnest.app.core.formatSize
import com.authnest.app.data.github.ErrorKind
import com.authnest.app.data.github.FileData
import com.authnest.app.data.github.GitHubException
import com.authnest.app.data.upload.GitUploader
import com.authnest.app.ui.ConfirmDialog
import com.authnest.app.ui.ErrorBox
import com.authnest.app.ui.Load
import com.authnest.app.ui.LoadingBox
import com.authnest.app.ui.ScreenScaffold
import com.authnest.app.ui.WarningBox
import com.authnest.app.ui.describeError
import com.authnest.app.ui.rememberLoader
import kotlinx.coroutines.launch

private const val MAX_EDIT_BYTES = 1_000_000L

private const val WORKFLOW_TEMPLATE = """name: CI

on:
  push:
    branches: [main]
  workflow_dispatch:

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Say hello
        run: echo "Hello from GitHub Actions"
"""

@Composable
fun FileEditorScreen(
    c: AppContainer, nav: NavHostController, owner: String, repo: String, branch: String,
    path: String, isNew: Boolean, template: String
) {
    val loader = rememberLoader(owner, repo, branch, path, isNew) {
        if (isNew) null else c.api.getFile(owner, repo, path, branch)
    }
    val title = if (isNew) stringResource(R.string.file_new) else path.substringAfterLast('/')
    ScreenScaffold(title = title, onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            when (val st = loader.state) {
                is Load.Loading -> LoadingBox()
                is Load.Fail -> ErrorBox(st.error, onRetry = { loader.reload() })
                is Load.Ok -> EditorBody(c, nav, owner, repo, branch, path, isNew, template, st.value)
            }
        }
    }
}

@Composable
private fun EditorBody(
    c: AppContainer, nav: NavHostController, owner: String, repo: String, branch: String,
    path: String, isNew: Boolean, template: String, file: FileData?
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val binary = file != null && file.bytes.take(8000).any { it.toInt() == 0 }
    val tooBig = file != null && file.size > MAX_EDIT_BYTES
    val editable = !binary && !tooBig

    var filePath by remember { mutableStateOf(if (isNew && template == "workflow") ".github/workflows/new-workflow.yml" else path) }
    var text by remember {
        mutableStateOf(
            when {
                file != null && editable -> String(file.bytes, Charsets.UTF_8)
                isNew && template == "workflow" -> WORKFLOW_TEMPLATE
                else -> ""
            }
        )
    }
    val defaultMsg = if (isNew) stringResource(R.string.commit_create, filePath) else stringResource(R.string.commit_update, path)
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }

    val cleanPath = PathSafety.normalizeEntry(filePath)
    val pathOk = cleanPath != null && !filePath.endsWith("/") && !cleanPath.split('/').contains(".git")

    fun run(block: suspend () -> Unit) {
        busy = true; error = null
        scope.launch {
            try { block() } catch (e: Exception) { error = describeError(context, e) } finally { busy = false }
        }
    }

    Column(
        Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isNew) {
            OutlinedTextField(
                filePath, { filePath = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.file_path)) }, isError = !pathOk && filePath.isNotEmpty()
            )
        } else {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(path, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { renaming = true }, enabled = !busy) { Icon(Icons.Default.Edit, stringResource(R.string.rename)) }
                IconButton(onClick = { confirmDelete = true }, enabled = !busy) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
            }
        }
        if (binary) WarningBox(stringResource(R.string.file_binary, formatSize(file?.size ?: 0)))
        else if (tooBig) WarningBox(stringResource(R.string.file_too_big))
        if (editable) {
            OutlinedTextField(
                text, { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp),
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp)
            )
            OutlinedTextField(
                message, { message = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.commit_message)) }, placeholder = { Text(defaultMsg) }
            )
            Text(stringResource(R.string.file_branch_note, branch), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Button(
                enabled = !busy && pathOk && (file == null || text != String(file.bytes, Charsets.UTF_8)),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (c.settings.identity.value.issues().isNotEmpty()) {
                        error = context.getString(R.string.err_invalid_identity)
                    } else {
                        run {
                            val id = c.settings.identity.value.toCommitIdentity()
                            c.api.putFile(owner, repo, cleanPath!!, text.toByteArray(Charsets.UTF_8), message.ifBlank { defaultMsg }, branch, file?.sha, id)
                            Toast.makeText(context, R.string.saved_ok, Toast.LENGTH_SHORT).show()
                            nav.popBackStack()
                        }
                    }
                }
            ) { if (busy) CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.commit_changes)) }
        } else error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }

    if (confirmDelete && file != null) {
        ConfirmDialog(
            title = stringResource(R.string.file_delete_title),
            text = stringResource(R.string.file_delete_body, path),
            confirmLabel = stringResource(R.string.delete), destructive = true,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                run {
                    val id = c.settings.identity.value.toCommitIdentity()
                    c.api.deleteFile(owner, repo, path, file.sha, context.getString(R.string.commit_delete, path), branch, id)
                    nav.popBackStack()
                }
            }
        )
    }

    if (renaming && file != null) {
        var newPath by remember { mutableStateOf(path) }
        val newClean = PathSafety.normalizeEntry(newPath)
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(newPath, { newPath = it }, singleLine = true, label = { Text(stringResource(R.string.file_path)) }) },
            confirmButton = {
                Button(enabled = newClean != null && newClean != path && !newPath.endsWith("/"), onClick = {
                    renaming = false
                    run {
                        // Never overwrite silently: refuse when the target already exists.
                        val exists = try { c.api.listContents(owner, repo, newClean!!, branch); true }
                        catch (e: GitHubException) { if (e.kind == ErrorKind.NotFound) false else throw e }
                        if (exists) throw GitHubException(ErrorKind.Conflict, 409, context.getString(R.string.file_exists))
                        val entries = listOf(GitUploader.addEntry(newClean!!, file.sha), GitUploader.deleteEntry(path))
                        GitUploader.commitEntries(c.api, owner, repo, branch, entries,
                            context.getString(R.string.commit_rename, path, newClean), c.settings.identity.value.toCommitIdentity())
                        nav.popBackStack()
                    }
                }) { Text(stringResource(R.string.rename)) }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
