package com.authnest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.authnest.app.AppContainer
import com.authnest.app.R
import com.authnest.app.core.shortDate
import com.authnest.app.data.github.Repo
import com.authnest.app.ui.AppCard
import com.authnest.app.ui.ErrorBox
import com.authnest.app.ui.Routes
import com.authnest.app.ui.ScreenScaffold
import com.authnest.app.ui.SectionTitle
import com.authnest.app.ui.Tag
import com.authnest.app.ui.theme.StatusColors
import com.authnest.app.ui.WarningBox

@Composable
fun HomeScreen(c: AppContainer, nav: NavHostController) {
    val user by c.session.user.collectAsState()
    val repos by c.session.repos.collectAsState()
    val loading by c.session.loadingRepos.collectAsState()
    val error by c.session.reposError.collectAsState()
    val tokenInfo by c.session.tokenInfo.collectAsState()
    val lastRepo = c.settings.lastRepo.orEmpty()

    ScreenScaffold(
        title = stringResource(R.string.app_name),
        actions = {
            IconButton(onClick = { c.session.refreshReposAsync() }) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
            }
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                AppCard(onClick = { nav.navigate(Routes.SETTINGS) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        AsyncImage(
                            model = user?.avatarUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp).clip(CircleShape)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(user?.displayName.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("@" + user?.login.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Stat(repos.size.toString(), stringResource(R.string.home_repos), Modifier.weight(1f))
                        Stat(repos.count { it.isPrivate }.toString(), stringResource(R.string.home_private), Modifier.weight(1f))
                        Stat(repos.count { !it.isPrivate }.toString(), stringResource(R.string.home_public), Modifier.weight(1f))
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Quick(Icons.Default.CloudUpload, stringResource(R.string.home_uploads), Modifier.weight(1f)) {
                        nav.navigate(Routes.upload(lastRepo))
                    }
                    Quick(Icons.Default.Bolt, stringResource(R.string.home_actions), Modifier.weight(1f)) {
                        nav.navigate(Routes.actions(lastRepo))
                    }
                    Quick(Icons.Default.NewReleases, stringResource(R.string.home_releases), Modifier.weight(1f)) {
                        nav.navigate(Routes.releases(lastRepo))
                    }
                }
            }
            val exp = tokenInfo?.expiresAt
            if (!exp.isNullOrBlank()) {
                item { WarningBox(stringResource(R.string.home_token_expires, exp)) }
            }
            error?.let { e -> item { ErrorBox(e, onRetry = { c.session.refreshReposAsync() }) } }
            item { SectionTitle(stringResource(R.string.home_recent)) }
            if (repos.isEmpty() && !loading && error == null) {
                item { Text(stringResource(R.string.home_no_repos), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(repos.take(5), key = { it.id }) { r -> RepoCard(r) { nav.navigate(Routes.repo(r.owner, r.name)) } }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Quick(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    AppCard(modifier = modifier, onClick = onClick) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun RepoCard(r: Repo, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                if (r.isPrivate) Icons.Default.Lock else Icons.Default.Public, null,
                Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(r.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Tag(stringResource(if (r.isPrivate) R.string.visibility_private else R.string.visibility_public),
                if (r.isPrivate) StatusColors.warn else StatusColors.info)
        }
        if (r.owner.isNotEmpty() && r.fullName.isNotEmpty()) {
            Text(r.fullName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!r.description.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(r.description, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            r.language?.let { Tag(it, StatusColors.info) }
            if (r.archived) Tag(stringResource(R.string.repo_archived), StatusColors.neutral)
            Box(Modifier.weight(1f))
            Text(shortDate(r.updatedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
