package com.authnest.app.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.authnest.app.AppContainer
import com.authnest.app.R
import com.authnest.app.data.AuthState
import com.authnest.app.ui.screens.ActionsScreen
import com.authnest.app.ui.screens.AppearanceScreen
import com.authnest.app.ui.screens.FileEditorScreen
import com.authnest.app.ui.screens.HomeScreen
import com.authnest.app.ui.screens.IdentityScreen
import com.authnest.app.ui.screens.LoginScreen
import com.authnest.app.ui.screens.PermissionsScreen
import com.authnest.app.ui.screens.ReleasesScreen
import com.authnest.app.ui.screens.ReposScreen
import com.authnest.app.ui.screens.RepoScreen
import com.authnest.app.ui.screens.RunScreen
import com.authnest.app.ui.screens.SettingsScreen
import com.authnest.app.ui.screens.UploadScreen
import com.authnest.app.ui.theme.AuthNestTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

fun enc(s: String): String = Uri.encode(s)

object Routes {
    const val HOME = "home"
    const val REPOS = "repos"
    const val SETTINGS = "settings"
    const val IDENTITY = "identity"
    const val APPEARANCE = "appearance"
    const val PERMISSIONS = "permissions"

    const val UPLOAD = "upload?repo={repo}&branch={branch}&dir={dir}"
    fun upload(repo: String = "", branch: String = "", dir: String = "") =
        "upload?repo=${enc(repo)}&branch=${enc(branch)}&dir=${enc(dir)}"

    const val REPO = "repo/{owner}/{name}"
    fun repo(owner: String, name: String) = "repo/${enc(owner)}/${enc(name)}"

    const val FILE = "file?owner={owner}&repo={repo}&branch={branch}&path={path}&new={new}&template={template}"
    fun file(owner: String, repo: String, branch: String, path: String, isNew: Boolean = false, template: String = "") =
        "file?owner=${enc(owner)}&repo=${enc(repo)}&branch=${enc(branch)}&path=${enc(path)}&new=$isNew&template=${enc(template)}"

    const val ACTIONS = "actions?repo={repo}"
    fun actions(repo: String = "") = "actions?repo=${enc(repo)}"

    const val RUN = "run/{owner}/{repo}/{id}"
    fun run(owner: String, repo: String, id: Long) = "run/${enc(owner)}/${enc(repo)}/$id"

    const val RELEASES = "releases?repo={repo}"
    fun releases(repo: String = "") = "releases?repo=${enc(repo)}"
}

@Composable
fun AuthNestRoot(container: AppContainer) {
    val appearance by container.settings.appearance.collectAsState()
    AuthNestTheme(appearance) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (appearance.hasBackground) {
                BackgroundLayer(container.settings.backgroundFile, appearance.bgVersion, appearance.bgOpacity, Modifier.fillMaxSize())
            }
            val auth by container.session.authState.collectAsState()
            when (auth) {
                AuthState.Checking -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                AuthState.SignedOut -> LoginScreen(container)
                AuthState.SignedIn -> MainNav(container)
            }
        }
    }
}

/** Custom background image with a scrim, so text always stays readable. */
@Composable
fun BackgroundLayer(file: File, version: Int, opacity: Float, modifier: Modifier) {
    val bmp by produceState<ImageBitmap?>(null, file.path, version) {
        value = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }.getOrNull()
        }
    }
    Box(modifier) {
        bmp?.let {
            Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = opacity)
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.35f)))
        }
    }
}

private fun NavBackStackEntry.arg(name: String): String = arguments?.getString(name).orEmpty()

@Composable
fun MainNav(c: AppContainer) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val top = entry?.destination?.route?.substringBefore('?')
    val showBar = top == "home" || top == "repos" || top == "upload" || top == "settings"

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.weight(1f).then(if (showBar) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)
        ) {
            NavHost(
                navController = nav,
                startDestination = Routes.HOME,
                enterTransition = { fadeIn(tween(200)) + slideInHorizontally(tween(220)) { it / 14 } },
                exitTransition = { fadeOut(tween(120)) },
                popEnterTransition = { fadeIn(tween(200)) },
                popExitTransition = { fadeOut(tween(140)) }
            ) {
                composable(Routes.HOME) { HomeScreen(c, nav) }
                composable(Routes.REPOS) { ReposScreen(c, nav) }
                composable(Routes.SETTINGS) { SettingsScreen(c, nav) }
                composable(Routes.IDENTITY) { IdentityScreen(c, nav) }
                composable(Routes.APPEARANCE) { AppearanceScreen(c, nav) }
                composable(Routes.PERMISSIONS) { PermissionsScreen(c, nav) }

                composable(
                    Routes.UPLOAD,
                    arguments = listOf("repo", "branch", "dir").map {
                        navArgument(it) { type = NavType.StringType; defaultValue = "" }
                    }
                ) { e -> UploadScreen(c, nav, e.arg("repo"), e.arg("branch"), e.arg("dir")) }

                composable(
                    Routes.REPO,
                    arguments = listOf(navArgument("owner") { type = NavType.StringType }, navArgument("name") { type = NavType.StringType })
                ) { e -> RepoScreen(c, nav, e.arg("owner"), e.arg("name")) }

                composable(
                    Routes.FILE,
                    arguments = listOf(
                        navArgument("owner") { type = NavType.StringType; defaultValue = "" },
                        navArgument("repo") { type = NavType.StringType; defaultValue = "" },
                        navArgument("branch") { type = NavType.StringType; defaultValue = "" },
                        navArgument("path") { type = NavType.StringType; defaultValue = "" },
                        navArgument("new") { type = NavType.BoolType; defaultValue = false },
                        navArgument("template") { type = NavType.StringType; defaultValue = "" }
                    )
                ) { e ->
                    FileEditorScreen(
                        c, nav, e.arg("owner"), e.arg("repo"), e.arg("branch"), e.arg("path"),
                        e.arguments?.getBoolean("new") ?: false, e.arg("template")
                    )
                }

                composable(
                    Routes.ACTIONS,
                    arguments = listOf(navArgument("repo") { type = NavType.StringType; defaultValue = "" })
                ) { e -> ActionsScreen(c, nav, e.arg("repo")) }

                composable(
                    Routes.RUN,
                    arguments = listOf(
                        navArgument("owner") { type = NavType.StringType },
                        navArgument("repo") { type = NavType.StringType },
                        navArgument("id") { type = NavType.LongType }
                    )
                ) { e -> RunScreen(c, nav, e.arg("owner"), e.arg("repo"), e.arguments?.getLong("id") ?: 0L) }

                composable(
                    Routes.RELEASES,
                    arguments = listOf(navArgument("repo") { type = NavType.StringType; defaultValue = "" })
                ) { e -> ReleasesScreen(c, nav, e.arg("repo")) }
            }
        }
        if (showBar) BottomBar(nav, top)
    }
}

@Composable
private fun BottomBar(nav: NavHostController, current: String?) {
    data class Item(val route: String, val base: String, val labelRes: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector)
    val items = listOf(
        Item(Routes.HOME, "home", R.string.nav_home, Icons.Default.Home),
        Item(Routes.REPOS, "repos", R.string.nav_repos, Icons.Default.Folder),
        Item(Routes.upload(), "upload", R.string.nav_upload, Icons.Default.CloudUpload),
        Item(Routes.SETTINGS, "settings", R.string.nav_settings, Icons.Default.Settings)
    )
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f)) {
        items.forEach { item ->
            NavigationBarItem(
                selected = current == item.base,
                onClick = {
                    nav.navigate(item.route) {
                        popUpTo(Routes.HOME) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(item.icon, contentDescription = null) },
                label = { Text(stringResource(item.labelRes)) }
            )
        }
    }
}
