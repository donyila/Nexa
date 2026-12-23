package com.delfan.tv.ui

import com.delfan.tv.common.ImageCategory
import com.delfan.tv.common.imageCategory

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.delfan.tv.ui.screens.DelfanSplashScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.delfan.tv.AppContainer
import com.delfan.tv.DelfanTvApplication
import coil.ImageLoader
import coil.request.ImageRequest
import com.delfan.tv.domain.model.HomeContent
import kotlinx.coroutines.Dispatchers
import com.delfan.tv.R
import com.delfan.tv.common.AppLocale
import com.delfan.tv.common.tr
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.domain.repository.UiLanguage
import com.delfan.tv.navigation.Routes
import com.delfan.tv.server.ServerType
import com.delfan.tv.ui.components.LocalShowEnglishTitles
import com.delfan.tv.ui.components.LocalTvdbRepository
import com.delfan.tv.ui.components.TvFocusable
import com.delfan.tv.ui.screens.AccountScreen
import com.delfan.tv.ui.screens.CastDetailScreen
import com.delfan.tv.ui.screens.CatalogKind
import com.delfan.tv.ui.screens.CatalogScreen
import com.delfan.tv.ui.screens.CollectionDetailScreen
import com.delfan.tv.ui.screens.CollectionsScreen
import com.delfan.tv.ui.screens.DetailsScreen
import com.delfan.tv.ui.screens.FavoritesScreen
import com.delfan.tv.ui.screens.GenresScreen
import com.delfan.tv.ui.screens.LastViewedScreen
import com.delfan.tv.ui.screens.HomeScreen
import com.delfan.tv.ui.screens.LoginScreen
import com.delfan.tv.ui.screens.PlayerScreen
import com.delfan.tv.ui.screens.SearchScreen
import com.delfan.tv.ui.screens.ServersScreen
import com.delfan.tv.ui.screens.SettingsScreen
import com.delfan.tv.ui.screens.SupportScreen
import com.delfan.tv.ui.theme.DelfanPalette
import com.delfan.tv.ui.theme.DelfanTheme

internal data class RailEntry(val route: String, val label: String, val icon: ImageVector)

// Only entries backed by real screens/features are present. There is no live TV
// or trending endpoint in Delfan, so those placeholder destinations are omitted.
internal val railEntries = listOf(
    RailEntry(Routes.SEARCH, "جستجو", Icons.Filled.Search),
    RailEntry(Routes.HOME, "خانه", Icons.Filled.Home),
    RailEntry(Routes.MOVIES, "فیلم‌ها", Icons.Filled.Movie),
    RailEntry(Routes.SERIES, "سریال‌ها", Icons.Filled.Tv),
    RailEntry(Routes.COLLECTIONS, "مجموعه‌ها", Icons.Filled.VideoLibrary),
    RailEntry(Routes.SETTINGS, "تنظیمات", Icons.Filled.Settings),
    RailEntry(Routes.LAST_VIEWED, "آخرین بازدیدها", Icons.Filled.History),
    RailEntry(Routes.FAVORITES, "علاقه‌مندی‌ها", Icons.Filled.Favorite),
    RailEntry(Routes.GENRES, "ژانرها", Icons.Filled.Category),
    RailEntry(Routes.ACCOUNT, "حساب کاربری", Icons.Filled.Person),
    RailEntry(Routes.SERVERS, "سرورها", Icons.Filled.Dns),
)

internal fun shouldShowRail(route: String?): Boolean = route == null || route in Routes.topLevel

/** Content direction: RTL for Persian, LTR for English. */
internal fun contentLayoutDirection(language: UiLanguage): LayoutDirection =
    if (language == UiLanguage.ENGLISH) LayoutDirection.Ltr else LayoutDirection.Rtl

/** Shell direction: the rail sits at the start edge, right for Persian and left for English. */
internal fun railLayoutDirection(language: UiLanguage): LayoutDirection =
    contentLayoutDirection(language)

@Composable
fun DelfanApp() {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as DelfanTvApplication).container }
    val fontSize by container.settings.fontSize.collectAsStateWithLifecycle()
    DelfanTheme(fontSize = fontSize) {
        DelfanAppContent(container)
    }
}

@Composable
private fun DelfanAppContent(container: AppContainer) {
    val context = LocalContext.current
    val mode by container.settings.dataMode.collectAsStateWithLifecycle()
    val activeType by container.serverManager.activeType.collectAsStateWithLifecycle()
    val activeServerLabel = if (activeType == ServerType.DELFAN) "دلفان" else "اسکول‌خان"
    val showEnglishTitles by container.settings.showEnglishTitles.collectAsStateWithLifecycle()
    val uiLanguage by container.settings.uiLanguage.collectAsStateWithLifecycle()
    val contentDirection = contentLayoutDirection(uiLanguage)
    val navController = rememberNavController()
    val focusCoordinator = remember { SidebarFocusCoordinator() }
    val fallbackFocus = remember { FocusRequester() }
    var fallbackFocusActive by remember { mutableStateOf(false) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showRail = shouldShowRail(currentRoute)

    // Splash is shown until essential initialization and Home image preload finish.
    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        runCatching {
            // Ensure Home data is loaded first.
            val currentMode = container.settings.dataMode.value
            container.catalogFor(currentMode).home()
        }
        // Preload Home images via Coil so they are cached for Home.
        // Bounded by a timeout so a bad URL/network never traps the user.
        kotlinx.coroutines.withTimeoutOrNull(8_000) {
            runCatching { preloadHomeImages(context, container, container.settings.dataMode.value) }
        }
        // Small minimum display so splash doesn't flash.
        kotlinx.coroutines.delay(300)
        showSplash = false
    }

    if (showSplash) {
        CompositionLocalProvider(LocalLayoutDirection provides contentDirection) {
            BackHandler { /* consume back during splash */ }
            DelfanSplashScreen()
        }
        return
    }

    // If the destination screen has no focusable control, move focus to a
    // neutral content node after a bounded wait so focus never stays on the sidebar.
    val focusPending = focusCoordinator.pending
    LaunchedEffect(focusCoordinator.generation, focusPending) {
        val generation = focusCoordinator.generation
        if (!focusCoordinator.pending) return@LaunchedEffect
        kotlinx.coroutines.delay(5_000)
        if (focusCoordinator.pending && focusCoordinator.generation == generation) {
            focusCoordinator.completeCurrent()
            // No destination control appeared: focus a neutral content node
            // instead of leaving focus on the sidebar.
            fallbackFocusActive = true
        }
    }
    LaunchedEffect(fallbackFocusActive) {
        if (fallbackFocusActive) {
            withFrameNanos { }
            runCatching { fallbackFocus.requestFocus() }
        }
    }

    // The shell follows the selected UI language: Persian RTL puts the rail
    // on the right, English LTR puts it on the left. It updates immediately.
    DelfanShell(
        uiLanguage = uiLanguage,
        showRail = showRail,
        rail = {
            DelfanRail(
                currentRoute = currentRoute,
                mode = mode,
                activeServerLabel = activeServerLabel,
                onNavigate = { route ->
                    fallbackFocusActive = false
                    focusCoordinator.onSidebarNavigate(route)
                    navController.navigateTopLevel(route)
                },
            )
        },
    ) {
        CompositionLocalProvider(
            LocalTvdbRepository provides container.tvdb,
            LocalShowEnglishTitles provides showEnglishTitles,
            LocalSidebarFocusCoordinator provides focusCoordinator,
        ) {
            key(activeType) {
            val fallbackEnabled = fallbackFocusActive
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(fallbackFocus)
                    .focusProperties { canFocus = fallbackEnabled }
                    .focusTarget(),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    composable(Routes.HOME) {
                        ScreenRouteScope(Routes.HOME) {
                            HomeScreen(
                                container = container,
                                onOpenItem = { navController.navigate(Routes.details(it.id)) },
                                onOpenSearch = { navController.navigateTopLevel(Routes.SEARCH) },
                                onOpenCollection = { navController.navigate(Routes.collection(it.id)) },
                                onOpenMovies = { navController.navigateTopLevel(Routes.MOVIES) },
                                onOpenSeries = { navController.navigateTopLevel(Routes.SERIES) },
                                onPlay = { mediaId, episodeId, qualityId -> navController.navigate(Routes.player(mediaId, episodeId, qualityId = qualityId)) },
                                onPlayTrailer = { mediaId, trailerUrl ->
                                    navController.navigate(Routes.player(mediaId, null, trailerUrl))
                                },
                            )
                        }
                    }
                    composable(Routes.MOVIES) {
                        ScreenRouteScope(Routes.MOVIES) {
                            CatalogScreen(
                                container = container,
                                title = tr("فیلم‌های سینمایی"),
                                kind = CatalogKind.MOVIES,
                                onOpenItem = { navController.navigate(Routes.details(it.id)) },
                            )
                        }
                    }
                    composable(Routes.SERIES) {
                        ScreenRouteScope(Routes.SERIES) {
                            CatalogScreen(
                                container = container,
                                title = tr("سریال‌ها"),
                                kind = CatalogKind.SERIES,
                                onOpenItem = { navController.navigate(Routes.details(it.id)) },
                            )
                        }
                    }
                    composable(Routes.GENRES) {
                        ScreenRouteScope(Routes.GENRES) {
                            GenresScreen(
                                container = container,
                                onOpenGenre = { navController.navigate(Routes.genre(it.id)) },
                            )
                        }
                    }
                    composable(
                        route = Routes.GENRE_PATTERN,
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    ) { entry ->
                        val genreId = entry.arguments?.getString("id").orEmpty()
                        CatalogScreen(
                            container = container,
                            title = tr("ژانر"),
                            kind = CatalogKind.GENRE,
                            genreId = genreId,
                            onOpenItem = { navController.navigate(Routes.details(it.id)) },
                        )
                    }
                    composable(Routes.COLLECTIONS) {
                        ScreenRouteScope(Routes.COLLECTIONS) {
                            CollectionsScreen(
                                container = container,
                                onOpenCollection = { navController.navigate(Routes.collection(it.id)) },
                            )
                        }
                    }
                    composable(Routes.LAST_VIEWED) {
                        ScreenRouteScope(Routes.LAST_VIEWED) {
                            LastViewedScreen(
                                container = container,
                                onOpenItem = { navController.navigate(Routes.details(it.id)) },
                                onPlay = { mediaId, episodeId, qualityId -> navController.navigate(Routes.player(mediaId, episodeId, qualityId = qualityId)) },
                            )
                        }
                    }
                    composable(
                        route = Routes.CAST_PATTERN,
                        arguments = listOf(
                            navArgument("id") { type = NavType.StringType },
                            navArgument("name") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                        ),
                    ) { entry ->
                        val castId = entry.arguments?.getString("id").orEmpty()
                        val castName = entry.arguments?.getString("name")
                        CastDetailScreen(
                            castId = castId,
                            castName = castName,
                            container = container,
                            onBack = { navController.popBackStack() },
                            onOpenItem = { navController.navigate(Routes.details(it.id)) },
                        )
                    }
                    composable(
                        route = Routes.COLLECTION_PATTERN,
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    ) { entry ->
                        val collectionId = entry.arguments?.getString("id").orEmpty()
                        CollectionDetailScreen(
                            container = container,
                            collectionId = collectionId,
                            onOpenItem = { navController.navigate(Routes.details(it.id)) },
                        )
                    }
                    composable(Routes.SEARCH) {
                        ScreenRouteScope(Routes.SEARCH) {
                            SearchScreen(
                                container = container,
                                onOpenItem = { navController.navigate(Routes.details(it.id)) },
                            )
                        }
                    }
                    composable(
                        route = Routes.DETAILS_PATTERN,
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    ) { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        DetailsScreen(
                            mediaId = id,
                            container = container,
                            onBack = { navController.popBackStack() },
                            onPlay = { mediaId, episodeId, qualityId -> navController.navigate(Routes.player(mediaId, episodeId, qualityId = qualityId)) },
                            onOpenItem = { navController.navigate(Routes.details(it.id)) },
                            onOpenCast = { castId, castName -> navController.navigate(Routes.cast(castId, castName)) },
                            onPlayTrailer = { mediaId, trailerUrl ->
                                navController.navigate(Routes.player(mediaId, null, trailerUrl))
                            },
                        )
                    }
                    composable(
                        route = Routes.PLAYER_PATTERN,
                        arguments = listOf(
                            navArgument("id") { type = NavType.StringType },
                            navArgument("episodeId") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument("trailerUrl") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument("qualityId") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                        ),
                    ) { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        val episodeId = entry.arguments?.getString("episodeId")
                        val trailerUrl = entry.arguments?.getString("trailerUrl")
                        val qualityId = entry.arguments?.getString("qualityId")
                        PlayerScreen(
                            mediaId = id,
                            episodeId = episodeId,
                            container = container,
                            onBack = { navController.popBackStack() },
                            trailerUrl = trailerUrl,
                            qualityId = qualityId,
                        )
                    }
                    composable(Routes.FAVORITES) {
                        ScreenRouteScope(Routes.FAVORITES) {
                            FavoritesScreen(
                                container = container,
                                onOpenItem = { navController.navigate(Routes.details(it.id)) },
                            )
                        }
                    }
                    composable(Routes.ACCOUNT) {
                        ScreenRouteScope(Routes.ACCOUNT) {
                            AccountScreen(
                                container = container,
                                onLogin = { navController.navigate(Routes.LOGIN) },
                                onPlay = { mediaId, episodeId, qualityId -> navController.navigate(Routes.player(mediaId, episodeId, qualityId = qualityId)) },
                                onOpenItem = { navController.navigate(Routes.details(it.id)) },
                            )
                        }
                    }
                    composable(Routes.LOGIN) {
                        LoginScreen(
                            auth = container.auth,
                            settings = container.settings,
                            onBack = { navController.popBackStack() },
                        )
                    }
                    composable(Routes.SETTINGS) {
                        ScreenRouteScope(Routes.SETTINGS) {
                            SettingsScreen(
                                settings = container.settings,
                                container = container,
                                onOpenServers = { navController.navigateTopLevel(Routes.SERVERS) },
                            )
                        }
                    }
                    composable(Routes.SERVERS) {
                        ScreenRouteScope(Routes.SERVERS) {
                            ServersScreen(container = container)
                        }
                    }
                    composable(Routes.SUPPORT) {
                        ScreenRouteScope(Routes.SUPPORT) {
                            SupportScreen(container = container)
                        }
                    }
                }
            }
            }
        }
    }
}

/** App shell: rail at the start edge, so right in RTL (Persian) and left in LTR (English). */
@Composable
internal fun DelfanShell(
    uiLanguage: UiLanguage,
    showRail: Boolean,
    rail: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val direction = railLayoutDirection(uiLanguage)
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(DelfanPalette.Background),
        ) {
            if (showRail) rail()
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    content()
                }
            }
        }
    }
}

private fun NavHostController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
internal fun DelfanRail(
    currentRoute: String?,
    mode: DataMode,
    onNavigate: (String) -> Unit,
    activeServerLabel: String? = null,
) {
    Box(
        modifier = Modifier
            .width(92.dp)
            .fillMaxHeight()
            .zIndex(2f)
            .background(
                Brush.horizontalGradient(
                    listOf(Color(0xFF0B0B0B), Color(0xFF0B0B0B), Color(0xFF0B0B0B).copy(alpha = 0.94f))
                )
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(top = 22.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DelfanPalette.Blue),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_delfan_logo),
                    contentDescription = tr("نکسا"),
                    colorFilter = ColorFilter.tint(Color.White),
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                railEntries.forEach { entry ->
                    RailItem(
                        entry = entry,
                        selected = currentRoute == entry.route,
                        onClick = { onNavigate(entry.route) },
                    )
                }
            }
            Text(
                text = when {
                    mode == DataMode.SAMPLE -> tr("نمونه")
                    activeServerLabel != null -> tr(activeServerLabel)
                    else -> tr("دلفان")
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (mode == DataMode.REMOTE) DelfanPalette.TextMuted else DelfanPalette.Warning,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RailItem(
    entry: RailEntry,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier = Modifier
            .width(78.dp)
            .height(58.dp),
        contentAlignment = Alignment.Center,
    ) {
        TvFocusable(
            onClick = onClick,
            modifier = Modifier.size(50.dp),
            shape = RoundedCornerShape(10.dp),
            focusedScale = 1.08f,
            background = Color.Transparent,
            focusedBackground = DelfanPalette.SurfaceFocused,
            unfocusedBorder = Color.Transparent,
            focusedBorder = Color.White.copy(alpha = 0.9f),
            borderWidth = 2,
            onFocusChange = { focused = it },
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = tr(entry.label),
                tint = if (focused || selected) Color.White else DelfanPalette.TextMuted,
                modifier = Modifier.size(27.dp),
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp)
                    .width(22.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(DelfanPalette.Accent),
            )
        }
        if (focused) {
            Box(
                modifier = Modifier
                    .align(if (isRtl) Alignment.CenterEnd else Alignment.CenterStart)
                    .offset(x = if (isRtl) (-54).dp else 54.dp)
                    .zIndex(3f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1F1F1F))
                    .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = tr(entry.label),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}


/** Preloads the Hero backdrop/poster/logo and visible Home posters into Coil cache. */
private suspend fun preloadHomeImages(
    context: android.content.Context,
    container: com.delfan.tv.AppContainer,
    mode: com.delfan.tv.domain.repository.DataMode,
) {
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val home: HomeContent = runCatching { container.catalogFor(mode).home() }.getOrNull() ?: return@withContext
        val urls = linkedMapOf<String, ImageCategory>()
        fun add(url: String?, category: ImageCategory) {
            url?.takeIf { it.startsWith("http") }?.let { urls.putIfAbsent(it, category) }
        }
        home.hero.take(3).forEach { hero ->
            val enriched = runCatching {
                container.tvdb.enrich(
                    hero,
                    includeEpisodes = false,
                    priority = com.delfan.tv.data.tvdb.TvdbPriority.HIGH,
                    language = container.settings.uiLanguage.value,
                )
            }.getOrNull()
            (listOf(enriched, hero).filterNotNull()).forEach { it2 ->
                add(it2.backdropUrl, ImageCategory.BACKDROP)
                add(it2.logoUrl, ImageCategory.LOGO)
                add(it2.posterUrl, ImageCategory.POSTER)
                add(it2.delfanPosterUrl, ImageCategory.POSTER)
                add(it2.delfanArtworkUrl, ImageCategory.BACKDROP)
            }
        }
        home.rows.forEach { row ->
            row.items.take(12).forEach { item ->
                add(item.posterUrl, ImageCategory.POSTER)
                add(item.delfanPosterUrl, ImageCategory.POSTER)
                add(item.artworkUrl, ImageCategory.POSTER)
                add(item.delfanArtworkUrl, ImageCategory.POSTER)
            }
        }
        val loader = coil.Coil.imageLoader(context)
        // Real preload: execute() awaits download+decode; bounded concurrency;
        // failures of individual URLs do not abort the rest.
        urls.forEach { (url, category) ->
            runCatching {
                loader.execute(
                    coil.request.ImageRequest.Builder(context)
                        .data(url)
                        .imageCategory(category)
                        .build()
                )
            }
        }
    }
}
