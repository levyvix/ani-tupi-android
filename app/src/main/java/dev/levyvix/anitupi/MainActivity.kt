package dev.levyvix.anitupi

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.levyvix.anitupi.domain.BrowsePreset
import dev.levyvix.anitupi.domain.DownloadRules
import dev.levyvix.anitupi.domain.PlaybackProgress
import dev.levyvix.anitupi.ui.BrowseViewModel
import dev.levyvix.anitupi.ui.DetailViewModel
import dev.levyvix.anitupi.ui.DownloadsViewModel
import dev.levyvix.anitupi.ui.HistoryViewModel
import dev.levyvix.anitupi.ui.HomeViewModel
import dev.levyvix.anitupi.ui.LibraryViewModel
import dev.levyvix.anitupi.ui.MangaDetailViewModel
import dev.levyvix.anitupi.ui.MangaReaderViewModel
import dev.levyvix.anitupi.ui.MangaViewModel
import dev.levyvix.anitupi.ui.NotificationsViewModel
import dev.levyvix.anitupi.ui.PlayerViewModel
import dev.levyvix.anitupi.ui.SearchViewModel
import dev.levyvix.anitupi.ui.SettingsViewModel
import dev.levyvix.anitupi.ui.screens.BrowseScreen
import dev.levyvix.anitupi.ui.screens.DetailScreen
import dev.levyvix.anitupi.ui.screens.DownloadsScreen
import dev.levyvix.anitupi.ui.screens.HistoryScreen
import dev.levyvix.anitupi.ui.screens.HomeScreen
import dev.levyvix.anitupi.ui.screens.LibraryScreen
import dev.levyvix.anitupi.ui.screens.MangaDetailScreen
import dev.levyvix.anitupi.ui.screens.MangaReaderScreen
import dev.levyvix.anitupi.ui.screens.MangaScreen
import dev.levyvix.anitupi.ui.screens.NotificationsScreen
import dev.levyvix.anitupi.ui.screens.PlayerScreen
import dev.levyvix.anitupi.ui.screens.SearchScreen
import dev.levyvix.anitupi.ui.screens.SettingsScreen
import dev.levyvix.anitupi.ui.theme.AniTupiTheme
import dev.levyvix.anitupi.ui.theme.LocalAniColors
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val pendingAnimeRequests = MutableStateFlow<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingAnimeRequests.value = intent.animeIdExtra()
        val container = (application as AniTupiApp).container
        setContent {
            // Only theme changes recompose the root; other settings update their own screens.
            val theme by container.themeMode.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme =
                when (theme) {
                    "dark" -> true
                    "light" -> false
                    else -> systemDark
                }
            AniTupiTheme(darkTheme = darkTheme) {
                AniTupiAppUi(container, pendingAnimeRequests)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.animeIdExtra()?.let { pendingAnimeRequests.value = it }
    }

    private fun Intent.animeIdExtra(): Int? = getIntExtra(EXTRA_ANIME_ID, -1).takeIf { it > 0 }

    companion object {
        const val EXTRA_ANIME_ID = "extra_anime_id"
    }
}

private val topLevelRoutes = listOf("home", "search", "library", "downloads", "settings")

private tailrec fun android.content.Context.findActivity(): ComponentActivity? =
    when (this) {
        is ComponentActivity -> this
        is android.content.ContextWrapper -> baseContext.findActivity()
        else -> null
    }

private fun <T : ViewModel> vmFactory(create: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM {
            @Suppress("UNCHECKED_CAST")
            return create() as VM
        }
    }

@Composable
private fun AniTupiAppUi(
    container: AppContainer,
    pendingAnimeRequests: MutableStateFlow<Int?>,
) {
    val navController = rememberNavController()
    val pendingAnimeId by pendingAnimeRequests.collectAsStateWithLifecycle()
    LaunchedEffect(pendingAnimeId) {
        val id = pendingAnimeId ?: return@LaunchedEffect
        pendingAnimeRequests.value = null
        // Sempre abre os detalhes do anime (sem episódio automático) e limpa o player do caminho.
        navController.navigate("anime/$id") {
            popUpTo(navController.graph.findStartDestination().id)
            launchSingleTop = true
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route.orEmpty()
    val showBottomBar = route in topLevelRoutes
    val colors = LocalAniColors.current
    val context = LocalContext.current
    val pluginNames = remember(container) { container.plugins.all.associate { it.name to it.displayName } }
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(colors.isDark) {
        val activity = context.findActivity()
        if (activity != null) {
            androidx.core.view.WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars = !colors.isDark
                isAppearanceLightNavigationBars = !colors.isDark
            }
        }
        onDispose {}
    }

    val notificationPermission =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun selectTab(target: String) {
        if (route == target) return
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.canvas,
        contentColor = colors.text,
        bottomBar = {
            if (showBottomBar) {
                AniBottomBar(
                    currentRoute = route,
                    onSelect = { target -> selectTab(target) },
                )
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding()),
        ) {
            NavHost(
                navController = navController,
                startDestination = "home",
                modifier = Modifier.fillMaxSize(),
            ) {
                composable("home") {
                    val vm: HomeViewModel = viewModel(factory = vmFactory { HomeViewModel(container) })
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        HomeScreen(
                            viewModel = vm,
                            onOpenAnime = { id -> navController.navigate("anime/$id") },
                            onContinueWatching = { entry ->
                                navController.navigate(
                                    detailRoute(
                                        source = entry.source,
                                        url = entry.animeUrl,
                                        title = entry.animeTitle,
                                        anilistId = entry.anilistId,
                                        episode = PlaybackProgress.continueEpisodeNumber(entry),
                                        audio = entry.audio,
                                    ),
                                )
                            },
                            onOpenSearch = { selectTab("search") },
                            onOpenBrowse = { preset -> navController.navigate("browse/${preset.routeArg}") },
                            onOpenManga = { navController.navigate("manga") },
                            onOpenHistory = { navController.navigate("history") },
                            onOpenProfile = { selectTab("library") },
                            onOpenNotifications = { navController.navigate("notifications") },
                            onOpenSettings = { navController.navigate("settings") },
                        )
                    }
                }

                composable("search") {
                    val vm: SearchViewModel = viewModel(factory = vmFactory { SearchViewModel(container) })
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        SearchScreen(
                            viewModel = vm,
                            pluginNames = pluginNames,
                            onOpenAnime = { id -> navController.navigate("anime/$id") },
                            onOpenSource = { title, source, url ->
                                navController.navigate(detailRoute(source = source, url = url, title = title))
                            },
                        )
                    }
                }

                composable("library") {
                    val vm: LibraryViewModel = viewModel(factory = vmFactory { LibraryViewModel(container) })
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        LibraryScreen(
                            viewModel = vm,
                            onOpenAnime = { id -> navController.navigate("anime/$id") },
                        )
                    }
                }

                composable("downloads") {
                    val app = context.applicationContext as AniTupiApp
                    val vm: DownloadsViewModel = viewModel(factory = vmFactory { DownloadsViewModel(app) })
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        DownloadsScreen(
                            viewModel = vm,
                            pluginNames = pluginNames,
                            onOpenAnime = { id -> navController.navigate("anime/$id") },
                            onPlayOffline = { row ->
                                val request =
                                    DownloadRules.offlinePlaybackRequest(vm.rows.value, row)
                                        ?: return@DownloadsScreen
                                container.playback.play(request)
                                navController.navigate("player")
                            },
                            onOpenLibrary = { selectTab("library") },
                        )
                    }
                }

                composable("history") {
                    val vm: HistoryViewModel = viewModel(factory = vmFactory { HistoryViewModel(container) })
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        HistoryScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onContinue = { entry ->
                                navController.navigate(
                                    detailRoute(
                                        source = entry.source,
                                        url = entry.animeUrl,
                                        title = entry.animeTitle,
                                        anilistId = entry.anilistId,
                                        episode = PlaybackProgress.continueEpisodeNumber(entry),
                                        audio = entry.audio,
                                    ),
                                )
                            },
                        )
                    }
                }

                composable("notifications") {
                    val vm: NotificationsViewModel = viewModel(factory = vmFactory { NotificationsViewModel(container) })
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        NotificationsScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenAnime = { id -> navController.navigate("anime/$id") },
                        )
                    }
                }

                composable(
                    route = "browse/{preset}",
                    arguments =
                        listOf(
                            navArgument("preset") {
                                type = NavType.StringType
                                defaultValue = BrowsePreset.EXPLORE.routeArg
                            },
                        ),
                ) { entry ->
                    val preset = BrowsePreset.fromRoute(entry.arguments?.getString("preset"))
                    val vm: BrowseViewModel =
                        viewModel(
                            key = "browse-${preset.routeArg}",
                            factory = vmFactory { BrowseViewModel(container, preset) },
                        )
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        BrowseScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenAnime = { id -> navController.navigate("anime/$id") },
                        )
                    }
                }

                composable("settings") {
                    val app = context.applicationContext as AniTupiApp
                    val vm: SettingsViewModel = viewModel(factory = vmFactory { SettingsViewModel(app) })
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        SettingsScreen(viewModel = vm)
                    }
                }

                composable("manga") {
                    val vm: MangaViewModel = viewModel(factory = vmFactory { MangaViewModel(container) })
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        MangaScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenManga = { id -> navController.navigate("manga/$id") },
                        )
                    }
                }

                composable(
                    route = "manga/read/{chapterId}",
                    arguments = listOf(navArgument("chapterId") { type = NavType.StringType }),
                ) { entry ->
                    val chapterId = entry.arguments?.getString("chapterId").orEmpty()
                    val app = context.applicationContext as AniTupiApp
                    val vm: MangaReaderViewModel =
                        viewModel(
                            key = "manga-reader-$chapterId",
                            factory = vmFactory { MangaReaderViewModel(app, chapterId) },
                        )
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        MangaReaderScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }

                composable(
                    route = "manga/{mangaId}",
                    arguments = listOf(navArgument("mangaId") { type = NavType.StringType }),
                ) { entry ->
                    val mangaId = entry.arguments?.getString("mangaId").orEmpty()
                    val app = context.applicationContext as AniTupiApp
                    val vm: MangaDetailViewModel =
                        viewModel(
                            key = "manga-detail-$mangaId",
                            factory = vmFactory { MangaDetailViewModel(app, mangaId) },
                        )
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        MangaDetailScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onRead = { chapterId -> navController.navigate("manga/read/$chapterId") },
                        )
                    }
                }

                composable(
                    route = "anime/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.IntType }),
                ) { entry ->
                    val id = entry.arguments?.getInt("id")
                    DetailDestination(
                        container = container,
                        anilistId = id,
                        source = null,
                        url = null,
                        title = null,
                        episode = null,
                        audio = null,
                        pluginNames = pluginNames,
                        navController = navController,
                    )
                }

                composable(
                    route = "detail?source={source}&url={url}&title={title}&anilistId={anilistId}&episode={episode}&audio={audio}",
                    arguments =
                        listOf(
                            navArgument("source") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument("url") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument("title") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument("anilistId") {
                                type = NavType.IntType
                                defaultValue = -1
                            },
                            navArgument("episode") {
                                type = NavType.IntType
                                defaultValue = -1
                            },
                            navArgument("audio") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                        ),
                ) { entry ->
                    val args = entry.arguments
                    DetailDestination(
                        container = container,
                        anilistId = args?.getInt("anilistId")?.takeIf { it > 0 },
                        source = args?.getString("source")?.takeIf { it.isNotBlank() },
                        url = args?.getString("url")?.takeIf { it.isNotBlank() },
                        title = args?.getString("title")?.takeIf { it.isNotBlank() },
                        episode = args?.getInt("episode")?.takeIf { it > 0 },
                        audio = args?.getString("audio")?.takeIf { it.isNotBlank() },
                        pluginNames = pluginNames,
                        navController = navController,
                    )
                }

                composable("player") {
                    val app = context.applicationContext as AniTupiApp
                    val vm: PlayerViewModel = viewModel(factory = vmFactory { PlayerViewModel(app) })
                    PlayerScreen(
                        viewModel = vm,
                        onBack = {
                            container.playback.clear()
                            navController.popBackStack()
                        },
                        onOpenAnime = { id ->
                            container.playback.clear()
                            navController.navigate("anime/$id") {
                                popUpTo("player") { inclusive = true }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailDestination(
    container: AppContainer,
    anilistId: Int?,
    source: String?,
    url: String?,
    title: String?,
    episode: Int?,
    audio: String?,
    pluginNames: Map<String, String>,
    navController: NavHostController,
) {
    val context = LocalContext.current
    val app = context.applicationContext as AniTupiApp
    val key = "detail-$anilistId-$source-$url-$title-$episode-$audio"
    val vm: DetailViewModel =
        viewModel(
            key = key,
            factory =
                vmFactory {
                    DetailViewModel(app, anilistId, source, url, title, episode, audio)
                },
        )
    DetailScreen(
        viewModel = vm,
        pluginNames = pluginNames,
        onBack = { navController.popBackStack() },
        onPlay = { navController.navigate("player") },
        onOpenAnime = { id -> navController.navigate("anime/$id") },
    )
}

private fun detailRoute(
    source: String? = null,
    url: String? = null,
    title: String? = null,
    anilistId: Int? = null,
    episode: Int? = null,
    audio: String? = null,
): String {
    val q =
        buildList {
            add("source=${Uri.encode(source.orEmpty())}")
            add("url=${Uri.encode(url.orEmpty())}")
            add("title=${Uri.encode(title.orEmpty())}")
            add("anilistId=${anilistId ?: -1}")
            add("episode=${episode ?: -1}")
            add("audio=${Uri.encode(audio.orEmpty())}")
        }.joinToString("&")
    return "detail?$q"
}

private data class TabSpec(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val tabs =
    listOf(
        TabSpec("home", "Início", Icons.Outlined.Home, Icons.Rounded.Home),
        TabSpec("search", "Buscar", Icons.Outlined.Search, Icons.Rounded.Search),
        TabSpec("library", "Biblioteca", Icons.Outlined.Bookmarks, Icons.Rounded.Bookmarks),
        TabSpec("downloads", "Downloads", Icons.Outlined.Download, Icons.Rounded.Download),
        TabSpec("settings", "Ajustes", Icons.Outlined.Settings, Icons.Rounded.Settings),
    )

@Composable
private fun AniBottomBar(
    currentRoute: String,
    onSelect: (String) -> Unit,
) {
    val colors = LocalAniColors.current
    Column(Modifier.fillMaxWidth().background(colors.canvasWeak)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            tabs.forEach { tab ->
                val selected = currentRoute == tab.route
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(tab.route) }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) colors.accent else colors.textTertiary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) colors.text else colors.textTertiary,
                    )
                }
            }
        }
    }
}
