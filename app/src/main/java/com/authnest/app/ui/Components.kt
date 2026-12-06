@file:OptIn(ExperimentalMaterial3Api::class)

package com.authnest.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.authnest.app.R
import com.authnest.app.data.github.ErrorKind
import com.authnest.app.data.github.GitHubException
import com.authnest.app.data.upload.UploadException
import com.authnest.app.ui.theme.StatusColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.text.DateFormat
import java.util.Date

// ------------------------------------------------------------------ errors

/** Human, localized explanation of a failure. Never includes the token. */
fun describeError(context: Context, e: Throwable): String {
    if (e is UploadException) {
        return context.getString(
            when (e.code) {
                UploadException.Code.InvalidDestination -> R.string.err_invalid_destination
                UploadException.Code.InvalidIdentity -> R.string.err_invalid_identity
                UploadException.Code.EmptyMessage -> R.string.err_empty_message
                UploadException.Code.NothingToUpload -> R.string.err_nothing_to_upload
                UploadException.Code.ArchiveTooLarge -> R.string.err_archive_too_large
            }
        )
    }
    val ge = e as? GitHubException
    val base = when (ge?.kind) {
        ErrorKind.Unauthorized -> context.getString(R.string.err_401)
        ErrorKind.Forbidden -> context.getString(R.string.err_403)
        ErrorKind.RateLimited -> {
            val reset = ge?.resetEpochSeconds
            if (reset != null) {
                context.getString(R.string.err_rate_limit_at, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(reset * 1000)))
            } else context.getString(R.string.err_rate_limit)
        }
        ErrorKind.NotFound -> context.getString(R.string.err_404)
        ErrorKind.Conflict -> context.getString(R.string.err_409)
        ErrorKind.Validation -> context.getString(R.string.err_422)
        ErrorKind.Network -> context.getString(R.string.err_network)
        else -> context.getString(R.string.err_generic)
    }
    val sb = StringBuilder(base)
    val detail = ge?.message ?: e.message
    if (!detail.isNullOrBlank() && ge?.kind != ErrorKind.Network) {
        sb.append("\n").append(context.getString(R.string.err_github_says, detail))
    }
    val perms = ge?.acceptedPermissions
    if (!perms.isNullOrBlank()) sb.append("\n").append(context.getString(R.string.err_required_perm, perms))
    return sb.toString()
}

fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

// ------------------------------------------------------------------ loading helper

sealed interface Load<out T> {
    object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Fail(val error: Throwable) : Load<Nothing>
}

@Stable
class Loader<T>(private val scope: CoroutineScope, private val block: suspend () -> T) {
    var state by mutableStateOf<Load<T>>(Load.Loading)
        private set

    fun reload() {
        state = Load.Loading
        scope.launch {
            state = try {
                Load.Ok(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Load.Fail(e)
            }
        }
    }

    val value: T? get() = (state as? Load.Ok<T>)?.value
}

@Composable
fun <T> rememberLoader(vararg keys: Any?, block: suspend () -> T): Loader<T> {
    val scope = rememberCoroutineScope()
    return remember(*keys) { Loader(scope, block).also { it.reload() } }
}

// ------------------------------------------------------------------ file saving (system picker)

class FileSaver internal constructor(private val start: (String, suspend (OutputStream) -> Unit) -> Unit) {
    fun save(suggestedName: String, writer: suspend (OutputStream) -> Unit) = start(suggestedName, writer)
}

/** Lets the user choose where to save a download (no storage permission needed). */
@Composable
fun rememberFileSaver(onDone: (Throwable?) -> Unit): FileSaver {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<(suspend (OutputStream) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val writer = pending
        pending = null
        if (uri != null && writer != null) {
            scope.launch {
                val err: Throwable? = try {
                    withContext(Dispatchers.IO) {
                        val out = context.contentResolver.openOutputStream(uri) ?: throw IOException("Cannot open destination")
                        out.use { writer(it) }
                    }
                    null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    e
                }
                onDone(err)
            }
        }
    }
    return remember(launcher) { FileSaver { name, w -> pending = w; launcher.launch(name) } }
}

// ------------------------------------------------------------------ building blocks

@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    snackbar: SnackbarHostState? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floating: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent)
            )
        },
        floatingActionButton = floating,
        snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
        content = content
    )
}

@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val m = if (onClick != null) modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick) else modifier.fillMaxWidth()
    Card(
        modifier = m,
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun Tag(text: String, color: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 8.dp, bottom = 2.dp)
    )
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun EmptyState(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ErrorBox(error: Throwable, onRetry: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val color = MaterialTheme.colorScheme.error
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.10f))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Default.Error, null, tint = color)
            Text(describeError(context, error), style = MaterialTheme.typography.bodyMedium)
        }
        if (onRetry != null) TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}

@Composable
fun WarningBox(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StatusColors.warn.copy(alpha = 0.12f))
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(Icons.Default.Warning, null, tint = StatusColors.warn)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (destructive) ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError
                ) else ButtonDefaults.buttonColors()
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Simple dropdown selector (button + menu). */
@Composable
fun <T> Dropdown(
    label: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { opt ->
                DropdownMenuItem(text = { Text(optionLabel(opt)) }, onClick = { open = false; onSelect(opt) })
            }
        }
    }
}
