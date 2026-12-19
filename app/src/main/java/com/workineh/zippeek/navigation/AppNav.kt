package com.workineh.zippeek.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.workineh.zippeek.ui.archiveviewer.ArchiveScreen
import com.workineh.zippeek.ui.creator.CreatorScreen
import com.workineh.zippeek.ui.dashboard.HomeScreen
import com.workineh.zippeek.ui.filepreview.PreviewScreen
import com.workineh.zippeek.ui.settings.SettingsScreen
import com.workineh.zippeek.ui.ziplist.ListMode
import com.workineh.zippeek.ui.ziplist.ZipListScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

@Composable
fun AppNav(startUri: Uri?) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val tabs = listOf(Tab("home", "Home", Icons.Default.Home), Tab("zips", "Archives", Icons.Default.FolderZip), Tab("favorites", "Favorites", Icons.Default.Star), Tab("recent", "Recent", Icons.Default.History), Tab("settings", "Settings", Icons.Default.Settings))
    LaunchedEffect(startUri) { startUri?.let { nav.navigate("archive/${Uri.encode(it.toString())}") } }
    Scaffold(bottomBar = {
        if (route in tabs.map { it.route }) NavigationBar {
            tabs.forEach { t -> NavigationBarItem(route == t.route, { nav.navigate(t.route) { popUpTo("home"); launchSingleTop = true } }, { Icon(t.icon, null) }, label = { Text(t.label) }) }
        }
    }) { pad ->
        NavHost(nav, "home", Modifier.padding(pad)) {
            composable("home") { HomeScreen(nav) }
            composable("zips") { ZipListScreen(nav, ListMode.ALL) }
            composable("favorites") { ZipListScreen(nav, ListMode.FAVORITES) }
            composable("recent") { ZipListScreen(nav, ListMode.RECENT) }
            composable("settings") { SettingsScreen() }
            composable("creator") { CreatorScreen(nav) }
            composable("archive/{uri}", listOf(navArgument("uri") { type = NavType.StringType })) { ArchiveScreen(Uri.parse(it.arguments!!.getString("uri")!!), nav) }
            composable("preview/{path}", listOf(navArgument("path") { type = NavType.StringType })) { PreviewScreen(it.arguments!!.getString("path")!!, nav) }
        }
    }
}
