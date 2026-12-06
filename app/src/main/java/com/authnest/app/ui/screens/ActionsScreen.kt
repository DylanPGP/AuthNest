package com.authnest.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.authnest.app.AppContainer
import com.authnest.app.R
import com.authnest.app.core.shortDate
import com.authnest.app.data.github.Workflow
import com.authnest.app.ui.AppCard
import com.authnest.app.ui.Dropdown
import com.authnest.app.ui.EmptyState
import com.authnest.app.ui.ErrorBox
import com.authnest.app.ui.Load
import com.authnest.app.ui.LoadingBox
import com.authnest.app.ui.Routes
import com.authnest.app.ui.ScreenScaffold
import com.authnest.app.ui.SectionTitle
import com.authnest.app.ui.Tag
import com.authnest.app.ui.describeError
import com.authnest.app.ui.rememberLoader
import com.authnest.app.ui.theme.StatusColors
import kotlinx.coroutines.launch

@Composable
fun statusUi(status: String, conclusion: String?): Pair<String, Color> = when {
    status == "completed" && conclusion == "success" -> stringResource(R.string.status_success) to StatusColors.ok
    status == "completed" && (conclusion == "failure" || conclusion == "timed_out" || conclusion == "startup_failure") ->
        stringResource(R.string.status_failure) to StatusColors.bad
    status == "completed" && (conclusion == "cancelled" || conclusion == "skipped") ->
        stringResource(R.string.status_cancelled) to StatusColors.neutral
    status == "in_progress" -> stringResource(R.string.status_running) to StatusColors.warn
    status == "queued" || status == "waiting" || status == "pending" -> stringResource(R.string.status_queued) to StatusColors.info
    else -> (conclusion ?: status) to StatusColors.neutral
}

@Composable
fun ActionsScreen(c: AppContainer, nav: NavHostController, repoArg: String) {
    val repos by c.session.repos.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var repoFull by rememberSaveable { mutableStateOf(repoArg.ifBlank { c.settings.lastRepo.orEmpty() }) }
    val repo = repos.firstOrNull { it.fullName == repoFull }
    val canWrite = repo?.perms?.push == true

    val workflows = rememberLoader(repoFull, repos.size) { if (repo == null) emptyList() else c.api.workflows(repo.owner, repo.name) }
    val runs = rememberLoader(repoFull, repos.size) { if (repo == null) emptyList() else c.api.runs(repo.owner, repo.name) }
    var dispatching by remember { mutableStateOf<Workflow?>(null) }

    fun refresh() { workflows.reload(); runs.reload() }

    ScreenScaffold(
        title = stringResource(R.string.home_actions),
        onBack = { nav.popBackStack() },
        actions = { IconButton(onClick = { refresh() }) { Icon(Icons.Default.Refresh, stringResource(R.string.refresh)) } }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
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
                item { EmptyState(Icons.Default.Bolt, stringResource(R.string.pick_repo_first)) }
                return@LazyColumn
            }
            if (!canWrite) item { Text(stringResource(R.string.actions_read_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item {
                OutlinedButton(
                    onClick = { nav.navigate(Routes.file(repo.owner, repo.name, repo.defaultBranch, "", isNew = true, template = "workflow")) },
                    enabled = canWrite, modifier = Modifier.fillMaxWidth()
                ) { Icon(Icons.Default.Add, null); Spacer(Modifier.padding(3.dp)); Text(stringResource(R.string.actions_new_workflow)) }
            }
            item { SectionTitle(stringResource(R.string.actions_workflows)) }
            when (val st = workflows.state) {
                is Load.Loading -> item { LoadingBox() }
                is Load.Fail -> item { ErrorBox(st.error, onRetry = { workflows.reload() }) }
                is Load.Ok -> {
                    if (st.value.isEmpty()) item { Text(stringResource(R.string.actions_no_workflows), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(st.value, key = { it.id }) { w ->
                        AppCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(w.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Tag(w.state, if (w.isActive) StatusColors.ok else StatusColors.neutral)
                            }
                            Text(w.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { dispatching = w }, enabled = canWrite && w.isActive) { Text(stringResource(R.string.actions_run)) }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            try {
                                                c.api.setWorkflowEnabled(repo.owner, repo.name, w.id, !w.isActive)
                                                workflows.reload()
                                            } catch (e: Exception) {
                                                Toast.makeText(context, describeError(context, e), Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    enabled = canWrite
                                ) { Text(stringResource(if (w.isActive) R.string.actions_disable else R.string.actions_enable)) }
                            }
                        }
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.actions_runs)) }
            when (val st = runs.state) {
                is Load.Loading -> item { LoadingBox() }
                is Load.Fail -> item { ErrorBox(st.error, onRetry = { runs.reload() }) }
                is Load.Ok -> {
                    if (st.value.isEmpty()) item { Text(stringResource(R.string.actions_no_runs), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(st.value, key = { it.id }) { r ->
                        val (label, color) = statusUi(r.status, r.conclusion)
                        AppCard(onClick = { nav.navigate(Routes.run(repo.owner, repo.name, r.id)) }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(r.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Tag(label, color)
                            }
                            Text(
                                "#${r.number} · ${r.workflowName} · ${r.branch} · ${r.event} · ${shortDate(r.createdAt)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    dispatching?.let { w ->
        var ref by remember { mutableStateOf(repo?.defaultBranch ?: "main") }
        AlertDialog(
            onDismissRequest = { dispatching = null },
            title = { Text(stringResource(R.string.actions_run_title, w.name)) },
            text = {
                androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(ref, { ref = it.trim() }, singleLine = true, label = { Text(stringResource(R.string.actions_ref)) })
                    Text(stringResource(R.string.actions_run_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(enabled = ref.isNotBlank(), onClick = {
                    dispatching = null
                    scope.launch {
                        try {
                            c.api.dispatchWorkflow(repo!!.owner, repo.name, w.id, ref)
                            Toast.makeText(context, R.string.actions_run_started, Toast.LENGTH_SHORT).show()
                            runs.reload()
                        } catch (e: Exception) {
                            Toast.makeText(context, describeError(context, e), Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text(stringResource(R.string.actions_run)) }
            },
            dismissButton = { TextButton(onClick = { dispatching = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
