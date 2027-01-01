package com.gregmking.modemade.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.design.api.AppPageScroll
import com.gregmking.modemade.design.api.bleed
import com.gregmking.modemade.music.AppShortcuts
import com.gregmking.modemade.music.ExternalNavigationRequest
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.externalPlayerReady
import com.gregmking.modemade.music.library.SmartList
import com.gregmking.modemade.music.library.model.AlbumSort
import com.gregmking.modemade.music.library.model.ArtistSort
import com.gregmking.modemade.music.library.model.SongSort
import com.gregmking.modemade.music.library.model.TagNormalizer
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.*
import com.gregmking.modemade.music.ui.pages.*
import com.gregmking.modemade.music.ui.pages.MusicPlaylistPicker
import com.gregmking.modemade.music.ui.pages.SongTool
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first

internal enum class MusicTab { Artists, Albums, Songs, Library }
internal enum class MusicRoute {
    Album, Artist, ArtistAlbums, Folders, Playlist, Genres, Genre, Folder, Stats, Recap, Settings, Notices, ArtistLiked
}
private data class MusicDestination(val route: MusicRoute, val id: Long, val path: String)
/** The menu of a song in a list. [play] plays it there, with what follows it. */
internal data class TrackMenuRequest(val id: Long, val play: () -> Unit)

internal data class MusicPage(val route: MusicRoute?, val id: Long, val path: String, val depth: Int) {
    val key get() = "$depth/$route/$id/$path"
    companion object { /** The tabs. */ val Root = MusicPage(null, 0L, "", 0) }
}

@Stable
internal class MusicNavigation(val search: AppSearchState) {
    var tab by mutableStateOf(MusicTab.Albums)
    var route by mutableStateOf<MusicRoute?>(null)
    var id by mutableLongStateOf(0L)
    var path by mutableStateOf("")
    var playerOpen by mutableStateOf(false)
    var queueOpen by mutableStateOf(false)
    var lyricsOpen by mutableStateOf(false)
    var timerOpen by mutableStateOf(false)
    var playerMore by mutableStateOf(false)
    /** The playlists the song that plays can go in, opened by a button of the player. */
    var playerAdding by mutableStateOf(false)
    var trackMenu by mutableStateOf<TrackMenuRequest?>(null)
    var groupMenu by mutableStateOf<MusicGroupTarget?>(null)
    /** The song an album's page is to show when it opens. */
    var songToShow by mutableStateOf<Long?>(null)
    private val history = mutableStateListOf<MusicDestination>()
    /** The page on screen, and the one Back returns to. */
    val page get() = route?.let { MusicPage(it, id, path, history.size + 1) } ?: MusicPage.Root
    val behind get() = history.lastOrNull()?.let { MusicPage(it.route, it.id, it.path, history.size) } ?: MusicPage.Root
    /** Something over the page takes Back first. */
    val overlaid get() = groupMenu != null || trackMenu != null || playerMore || playerAdding || timerOpen || queueOpen || lyricsOpen || playerOpen
    fun selectTab(tab: MusicTab) { this.tab = tab; route = null; path = ""; history.clear(); search.close() }
    fun open(route: MusicRoute, id: Long = 0L, path: String = "") {
        if (this.route == route && this.id == id && this.path == path) return
        this.route?.let { history.add(MusicDestination(it,this.id,this.path)) }
        // Opened from the search, Back returns to it.
        search.stepAside()
        this.route = route; this.id = id; this.path = path
    }
    /** Leaves the player for the album, at one of its songs. */
    fun openAlbumAt(albumId: Long, songId: Long) { closePlayer(); songToShow = songId; open(MusicRoute.Album, albumId) }
    /** Picking from the list beside a page swaps that page, so Back doesn't step through each one looked at. */
    fun replace(route: MusicRoute, id: Long) { history.clear(); this.route = null; open(route, id) }
    var besideList by mutableStateOf(false)
    fun pick(route: MusicRoute, id: Long) = if (besideList) replace(route, id) else open(route, id)
    fun closeDetail() {
        val previous = history.removeLastOrNull()
        route = previous?.route; id = previous?.id ?: 0L; path = previous?.path.orEmpty()
        if (previous == null) search.resume()
    }
    /** The search is a window of its own, which the player would open under. */
    fun openPlayer() { if (search.isOpen) search.close(); playerOpen = true }
    fun closePlayer() {
        playerOpen = false; queueOpen = false; lyricsOpen = false; timerOpen = false; playerMore = false; playerAdding = false
    }
    fun back() {
        when {
            groupMenu != null -> groupMenu = null
            trackMenu != null -> trackMenu = null
            playerMore -> playerMore = false
            playerAdding -> playerAdding = false
            timerOpen -> timerOpen = false
            queueOpen -> queueOpen = false
            lyricsOpen -> lyricsOpen = false
            playerOpen -> closePlayer()
            route != null -> closeDetail()
            tab != MusicTab.Albums -> selectTab(MusicTab.Albums)
        }
    }
    val canBack get() = overlaid || route != null || tab != MusicTab.Albums
    companion object {
        fun saver(search: AppSearchState) = listSaver<MusicNavigation, Any>(
            save = { listOf(it.tab.name,it.route?.name.orEmpty(),it.id,it.playerOpen,it.path,it.lyricsOpen,it.queueOpen,it.timerOpen) +
                it.history.flatMap { entry -> listOf(entry.route.name,entry.id,entry.path) } },
            // State saved by an older version may not fit; starting at the top beats a crash.
            restore = { runCatching {
                MusicNavigation(search).apply {
                    tab = MusicTab.valueOf(it[0] as String)
                    route = (it[1] as String).takeIf(String::isNotEmpty)?.let { name -> MusicRoute.valueOf(name) }
                    id = it[2] as Long
                    playerOpen = it[3] as Boolean
                    path = it[4] as String
                    lyricsOpen = it[5] as Boolean
                    queueOpen = it[6] as Boolean
                    timerOpen = it[7] as Boolean
                    it.drop(8).chunked(3).forEach { entry ->
                        history.add(MusicDestination(MusicRoute.valueOf(entry[0] as String),entry[1] as Long,entry[2] as String))
                    }
                }
            }.getOrNull() },
        )
    }
}

@Composable
internal fun MusicScreen(
    library: MusicLibraryUiState,
    playback: PlaybackState,
    actions: MusicActions,
    onRequestPermission: () -> Unit,
    onAppSettings: () -> Unit,
    notificationOpenRequest: Long = 0L,
    onNotificationOpenHandled: (Long) -> Unit = {},
    playbackPosition: () -> Long = { playback.positionMs },
    searchState: MusicSearchUiState = MusicSearchUiState(),
    externalOpenRequest: ExternalNavigationRequest? = null,
    onExternalOpenHandled: (Long,Boolean) -> Unit = { _,_ -> },
    shortcutRequest: String? = null,
    onShortcutHandled: (String)->Unit = {},
    openPlayerIfPlaying: Boolean = false,
) {
    val notices = remember { UiMessages() }
    val host = LocalMusicPages.current
    // Messages from outside the screen, such as a finished backup, join the same bar.
    LaunchedEffect(host.message) {
        host.message?.let { notices.show(it); host.dismissMessage() }
    }
    UiMessageTimeout(notices)
    val resources = LocalResources.current
    val pages = remember(host, notices, resources) {
        host.copy(onMessage = notices::show, actions = ConfirmingPageActions(host.actions) { next ->
            notices.show(resources.getString(if (next) R.string.ui_music_playing_next else R.string.ui_music_queued))
        })
    }
    CompositionLocalProvider(LocalUiMessages provides notices, LocalMusicPages provides pages) {
        MusicScreenContent(library, playback, actions, onRequestPermission, onAppSettings, notificationOpenRequest,
            onNotificationOpenHandled, playbackPosition, searchState, externalOpenRequest, onExternalOpenHandled,
            shortcutRequest, onShortcutHandled, openPlayerIfPlaying, notices)
    }
}

@Composable
private fun MusicScreenContent(
    library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions,
    onRequestPermission: () -> Unit, onAppSettings: () -> Unit,
    notificationOpenRequest: Long, onNotificationOpenHandled: (Long) -> Unit,
    playbackPosition: () -> Long, searchState: MusicSearchUiState,
    externalOpenRequest: ExternalNavigationRequest?, onExternalOpenHandled: (Long, Boolean) -> Unit,
    shortcutRequest: String?, onShortcutHandled: (String) -> Unit,
    openPlayerIfPlaying: Boolean, notices: UiMessages,
) {
    val search = rememberAppSearchState()
    val navigation = rememberSaveable(saver = MusicNavigation.saver(search)) { MusicNavigation(search) }
    val pages = LocalMusicPages.current
    val resources = LocalResources.current
    val presentedActions = remember(actions,navigation,resources) { object : MusicActions by actions {
        override fun setLiked(id:Long,liked:Boolean) {
            if(!liked && (navigation.route in setOf(MusicRoute.ArtistLiked,MusicRoute.Artist) ||
                (navigation.route==MusicRoute.Playlist && navigation.id==SmartList.Liked.id))) notices.show(
                UiMessage(resources.getString(R.string.ui_unliked),LabeledAction(resources.getString(R.string.ui_undo),{ actions.setLiked(id,true) }),key=id))
            actions.setLiked(id,liked)
        }
        override fun enqueue(id: Long, next: Boolean) {
            actions.enqueue(id,next)
            notices.show(resources.getString(if (next) R.string.ui_music_playing_next else R.string.ui_music_queued))
        }
    } }
    val external = playback.current?.isExternal == true
    val permittedLibrary = library.permissionGranted && library.onboarded
    LaunchedEffect(navigation.playerOpen,permittedLibrary,library.restored) {
        // Search is a window of its own, over the player. Until the library is read, nobody knows it can't be searched.
        if (search.isOpen && (navigation.playerOpen || (library.restored && !permittedLibrary))) search.close()
        if(!permittedLibrary && notices.current?.action != null) notices.dismiss()
    }
    // Liked again some other way, there's nothing left to undo.
    LaunchedEffect(library.likedIds) {
        val unliked = notices.current?.key as? Long
        if (unliked != null && unliked in library.likedIds) notices.dismiss()
    }
    // Opening the app while music plays goes straight to the player, once per launch, unless you're already searching.
    var launchChecked by rememberSaveable { mutableStateOf(!openPlayerIfPlaying) }
    LaunchedEffect(permittedLibrary, playback.connected, launchChecked) {
        if (!launchChecked && permittedLibrary && playback.connected) {
            launchChecked = true
            if (playback.playing && playback.current != null && !search.isOpen) navigation.playerOpen = true
        }
    }
    LaunchedEffect(shortcutRequest,permittedLibrary,library.loading,playback.connected) {
        if (shortcutRequest != null && permittedLibrary && !library.loading) {
            when (shortcutRequest) {
                AppShortcuts.ACTION_SHUFFLE_ALL -> {
                    if (!playback.connected) { actions.connectPlayback(); return@LaunchedEffect }
                    actions.shuffleAll()
                    navigation.playerOpen = true
                }
                AppShortcuts.ACTION_OPEN_LIKED -> { navigation.closePlayer(); navigation.selectTab(MusicTab.Library); navigation.open(MusicRoute.Playlist, SmartList.Liked.id) }
                AppShortcuts.ACTION_OPEN_SEARCH -> { navigation.closePlayer(); navigation.selectTab(MusicTab.Albums); search.open() }
                else -> return@LaunchedEffect
            }
            onShortcutHandled(shortcutRequest)
        }
    }
    // A notification opens real current playback, including a temporarily shared file.
    LaunchedEffect(notificationOpenRequest, permittedLibrary, external, playback.connected, playback.interactionKey()) {
        if (notificationOpenRequest != 0L && (permittedLibrary || external) && playback.connected && playback.current != null) {
            navigation.queueOpen = false
            navigation.playerOpen = true
            onNotificationOpenHandled(notificationOpenRequest)
        }
    }
    LaunchedEffect(notificationOpenRequest) {
        if (notificationOpenRequest != 0L) {
            kotlinx.coroutines.delay(10_000)
            onNotificationOpenHandled(notificationOpenRequest)
        }
    }
    // Open With is a distinct user-granted, non-persistent request. Never expand for the
    // previously selected file just because dispatch returned successfully.
    LaunchedEffect(externalOpenRequest,playback.interactionKey(),playback.connected,playback.current?.uri) {
        if (externalOpenRequest != null && externalPlayerReady(externalOpenRequest,playback)) {
            navigation.queueOpen = false
            navigation.lyricsOpen = false
            navigation.playerOpen = true
            onExternalOpenHandled(externalOpenRequest.nonce,true)
        }
    }
    LaunchedEffect(externalOpenRequest) {
        if (externalOpenRequest != null) {
            kotlinx.coroutines.delay(12_000)
            onExternalOpenHandled(externalOpenRequest.nonce,false)
        }
    }
    // The route owns selection, and each backend detail snapshot is keyed by its own ID/path.
    LaunchedEffect(pages.actions,navigation.route,navigation.id,navigation.path) {
        pages.actions.selectPlaylist(navigation.id.takeIf { navigation.route == MusicRoute.Playlist })
        pages.actions.selectGenre(navigation.id.takeIf { navigation.route == MusicRoute.Genre })
        pages.actions.selectFolder(navigation.path.takeIf { navigation.route == MusicRoute.Folder })
        pages.actions.selectRecapYear(navigation.id.toInt().takeIf { navigation.route == MusicRoute.Recap })
    }
    val request = if (navigation.playerOpen && navigation.lyricsOpen && (permittedLibrary || external))
        pages.actions.currentLyricsRequest() else null
    LaunchedEffect(pages.actions,navigation.lyricsOpen,navigation.playerOpen,playback.interactionKey(),request) {
        if (request != null) pages.showLyrics(request) else pages.hideLyrics()
    }
    DisposableEffect(pages.actions) {
        onDispose { pages.hideLyrics() }
    }
    LaunchedEffect(navigation.playerOpen, playback.connected, playback.current?.id) {
        // Cold Activity restoration may precede the Media3 restore; give it time to attach.
        if (navigation.playerOpen && playback.connected && playback.current == null) {
            kotlinx.coroutines.delay(10_000)
            navigation.closePlayer()
        }
    }

    // External playback carries only the explicitly granted file, never retained library data.
    if (!permittedLibrary && navigation.playerOpen && playback.current != null && (external || library.permissionGranted)) {
        BackHandler { navigation.back() }
        val visibleLibrary = MusicLibraryUiState()
        PlatformMusicContent(visibleLibrary,playback,presentedActions,navigation,playbackPosition,searchState)
        MusicPageOverlays(visibleLibrary,playback,presentedActions,navigation)
    } else if (!library.permissionGranted) {
        MusicPermissionPage(onRequestPermission,onAppSettings,
            openExternalPlayer = if (external) ({ navigation.playerOpen = true }) else null)
    } else Crossfade(library.onboarded, animationSpec = Modemade.tokens.motion.fadeSpec, label = "set-up") { ready ->
        if (!ready) MusicFolderSetupPage(library,actions)
        else {
            BackHandler(navigation.canBack) { navigation.back() }
            PlatformMusicContent(library,playback,presentedActions,navigation,playbackPosition,searchState)
            MusicPageOverlays(library,playback,presentedActions,navigation)
        }
    }
}

@Composable
private fun MusicPageOverlays(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation) {
    val pages = LocalMusicPages.current
    nav.groupMenu?.let { group ->
        MusicGroupMenu(group,pages.state,playback,pages.actions,{ nav.groupMenu = null },pages.onMessage)
    }
    if (nav.playerOpen && nav.timerOpen && playback.current != null) {
        val timer = playback.sleepTimer
        MusicSleepTimerPanel(timer.endsAt,timer.endOfSong,timer.on,pages.actions::setSleepTimer) { nav.timerOpen = false }
    }
    val adding = playback.current?.id?.takeIf { nav.playerOpen && nav.playerAdding && playback.current?.isExternal != true }
    if (adding != null) {
        val done = { nav.playerAdding = false }
        MusicPlaylistPicker(listOf(adding),pages.state,pages.actions,done,done,pages.onMessage)
    }
    val menu = nav.trackMenu
    val playerTrackId = playback.current?.id?.takeIf { nav.playerMore && playback.current?.isExternal != true }
    val trackId = menu?.id ?: playerTrackId
    val track = trackId?.let { id -> library.tracks.firstOrNull { it.id == id } }
    if (track != null) {
        fun dismiss() { nav.trackMenu = null; nav.playerMore = false }
        MusicSongToolsPanel(track,library,playback,pages.state,actions,pages.actions,play = menu?.play ?: actions::togglePlaying,
            goAlbum = { nav.openAlbumAt(it,track.id) },
            goArtist = { nav.closePlayer(); nav.open(MusicRoute.Artist,it) },
            onDismiss = ::dismiss,onMessage = pages.onMessage,showPlay = menu != null,
            playerTools = if (menu != null) emptyList() else playerTools(library,playback,nav,pages.onMessage))
    }
}

/** What the player can do besides acting on the song. */
@Composable
private fun playerTools(library: MusicLibraryUiState, playback: PlaybackState, nav: MusicNavigation, onMessage: (String) -> Unit): List<SongTool> {
    val unavailable = stringResource(R.string.ui_output_unavailable)
    return listOfNotNull(
        SongTool(stringResource(R.string.ui_sleep_timer), UiSymbol.Timer, { nav.playerMore = false; nav.timerOpen = true },
            detail = if (playback.sleepTimer.on) stringResource(R.string.ui_timer_active) else null),
        rememberMusicOutput { onMessage(unavailable) }?.let { output ->
            SongTool(stringResource(R.string.ui_music_output), UiSymbol.Output, { nav.playerMore = false; output.open() }, detail = output.name, inPlayer = true)
        },
        contextRoute(playback.context, library)?.let { (route, id) ->
            SongTool(stringResource(R.string.ui_music_open_source), UiSymbol.Playlists, { nav.closePlayer(); nav.open(route, id) }, detail = playback.contextLabel)
        },
    )
}

@Composable
private fun MusicPermissionPage(onRequestPermission: () -> Unit, onAppSettings: () -> Unit, openExternalPlayer: (() -> Unit)? = null) {
    AppSurface(Modifier.fillMaxSize(), SurfaceTone.Page) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
            val title = stringResource(R.string.ui_music_permission_title)
            val detail = stringResource(R.string.ui_music_permission_detail)
            val allow = LabeledAction(stringResource(R.string.ui_music_permission_allow), onRequestPermission)
            val settings = LabeledAction(stringResource(R.string.ui_music_permission_settings), onAppSettings)
            val external = openExternalPlayer?.let { LabeledAction(stringResource(R.string.ui_open_external_player), it) }
            AppWelcomePage(UiSymbol.Songs, title, detail, listOfNotNull(allow, external, settings)) {
                Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    AppSymbol(UiSymbol.Songs, modifier = Modifier.size(56.dp))
                    AppText(title, Modifier.semantics { heading() }, TextRole.Display)
                    AppText(detail, role = TextRole.Body, tone = TextTone.Secondary)
                    AppButton(allow.label, allow.onClick, Modifier.fillMaxWidth())
                    AppButton(settings.label, settings.onClick, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
                    if (external != null) AppButton(external.label, external.onClick, Modifier.fillMaxWidth(), kind = ButtonKind.Secondary)
                }
            }
            AppMessageBar(stringResource(R.string.ui_music_close), Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp))
        }
    }
}

@Composable
private fun MusicFolderSetupPage(library: MusicLibraryUiState, actions: MusicActions) {
    AppScaffold(stringResource(R.string.ui_music_folders), emptyList(), 0, {}, showHeader = false) {
        // Once it's done this page still shows for a moment, on its way out.
        if ((library.setupStarted || library.onboarded) && !library.setupScanFailed) MusicImportPage()
        else if (library.setupStarted) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AppText(stringResource(R.string.ui_music_folders), role = TextRole.Display, modifier = Modifier.semantics { heading() })
                AppStatus(StatusKind.Error, stringResource(R.string.ui_music_scan_failed),
                    detail = stringResource(R.string.ui_music_scan_failed_detail),
                    action = LabeledAction(stringResource(R.string.ui_music_retry), actions::finishFolderSetup))
                AppButton(stringResource(R.string.ui_music_change_folders), actions::cancelFolderSetup, kind = ButtonKind.Text)
            }
        } else {
            MusicFolderList(library, actions, setup = true)
        }
    }
}

@Composable
internal fun MusicFolderList(library: MusicLibraryUiState, actions: MusicActions, setup: Boolean) {
    // The buttons stay above the dock, so the list ends there too.
    Column(Modifier.padding(bottom = LocalDockPadding.current).widthIn(max = 720.dp).fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(PlatformFolderSide, 16.dp + LocalPageTop.current, PlatformFolderSide, 16.dp)) {
            item("title") { PlatformFolderIntro(stringResource(R.string.ui_music_folders), stringResource(R.string.ui_music_folders_intro)) }
            if (!library.foldersLoaded) item("loading") {
                if (library.scanFailed) AppStatus(StatusKind.Error, stringResource(R.string.ui_music_scan_failed),
                    action = LabeledAction(stringResource(R.string.ui_music_retry), actions::refresh))
                else MusicListLoading(stringResource(R.string.ui_music_loading))
            }
            else if (library.folders.isEmpty()) item("empty") {
                AppStatus(StatusKind.Empty, stringResource(R.string.ui_music_folders_empty),
                    detail = stringResource(R.string.ui_music_folders_empty_detail),
                    action = LabeledAction(stringResource(R.string.ui_music_refresh), actions::refresh))
            } else itemsIndexed(library.folders, key = { _, folder -> folder.path }) { i, folder ->
                val path = folder.path.trim('/')
                val name = path.substringAfterLast('/')
                val count = pluralStringResource(R.plurals.ui_music_song_count, folder.audioCount, folder.audioCount)
                PlatformFolderRow(GroupPosition(i, library.folders.size), name.ifEmpty { folder.path }, folder.enabled, { actions.setFolderEnabled(folder.path, it) },
                    detail = if (name == path) count else stringResource(R.string.ui_music_two_parts, path, count))
            }
        }
        if (library.foldersLoaded) Column(Modifier.fillMaxWidth().padding(PlatformFolderSide, 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val chosen = library.folders.filter { it.enabled }.sumOf { it.audioCount }
            // With no music on the phone at all, setup can still finish; more can be added later.
            val nothingChosen = setup && library.folders.isNotEmpty() && chosen == 0
            if (setup && library.folders.isNotEmpty()) AppText(if (nothingChosen) stringResource(R.string.ui_music_folders_choose_one)
                else pluralStringResource(R.plurals.ui_music_songs_chosen, chosen, chosen), role = TextRole.Supporting, tone = TextTone.Secondary)
            AppButton(scanLine()?.label?.takeIf { !setup } ?: stringResource(if (setup) R.string.ui_music_continue else R.string.ui_music_rescan),
                if (setup) actions::finishFolderSetup else actions::rescan, Modifier.fillMaxWidth(),
                enabled = !library.scanning && !nothingChosen)
            AppButton(stringResource(R.string.ui_music_refresh), actions::refresh, Modifier.fillMaxWidth(), kind = ButtonKind.Text,
                enabled = !library.scanning)
        }
    }
}

private val splitRoutes = setOf(
    MusicRoute.Album, MusicRoute.Artist, MusicRoute.ArtistAlbums, MusicRoute.Playlist,
    MusicRoute.Genre, MusicRoute.Folder, MusicRoute.ArtistLiked,
)

/** The skin implements the header, detail hero and player layout; routes and actions stay here. */
@Composable
internal fun MusicLibraryScaffold(library: MusicLibraryUiState, playback: PlaybackState,
    actions: MusicActions, nav: MusicNavigation, splitDetails: Boolean, playbackPosition: () -> Long, searchState: MusicSearchUiState) {
    val current = playback.current
    val pages = LocalMusicPages.current
    val browseState = rememberSaveableStateHolder()
    val field = nav.search.field
    // The presenter debounces/cancels stale queries and uses the normalized
    // indexed search off the UI thread. Never scan the entire library on a keystroke.
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString().trim() }.collect { actions.setSearchQuery(it) }
    }
    val tabs = listOf(
        NavDestination(stringResource(R.string.ui_music_artists), { AppSymbol(UiSymbol.Artists) }, { AppSymbol(UiSymbol.ArtistsSelected) }),
        NavDestination(stringResource(R.string.ui_music_albums), { AppSymbol(UiSymbol.Albums) }, { AppSymbol(UiSymbol.AlbumsSelected) }),
        NavDestination(stringResource(R.string.ui_music_songs), { AppSymbol(UiSymbol.Songs) }, { AppSymbol(UiSymbol.SongsSelected) }),
        NavDestination(stringResource(R.string.ui_music_library), { AppSymbol(UiSymbol.Folder) }, { AppSymbol(UiSymbol.Folder) }),
    )
    val route = nav.route
    var covered by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // Tabs belong to the top of the library. Beside a list there's room to keep them.
    val roomy = maxWidth >= 600.dp
    // The library stays in place under the player, so it keeps its scroll, search and open pages.
    // While it's covered, TalkBack and the keyboard skip it. A file shared from another app can
    // play without library access, and then there's no library to show under it.
    if (library.permissionGranted && library.onboarded) AppScaffold(
        modifier = Modifier.focusProperties { onEnter = { if (covered) cancelFocusChange() } }.focusGroup()
            .then(if (covered) Modifier.clearAndSetSemantics {} else Modifier),
        title = stringResource(R.string.launcher_name),
        destinations = if (route == null || roomy && route in splitRoutes) tabs else emptyList(),
        selectedIndex = nav.tab.ordinal,
        onNavigate = { nav.selectTab(MusicTab.entries[it]) },
        accessory = { Column {
            AppMessageBar(stringResource(R.string.ui_music_close))
            if (route != MusicRoute.Recap) MusicMiniPlayer(library, playback, actions, nav, playbackPosition)
        } },
        edgeToEdge = true,
        search = if (route == null || roomy && route in splitRoutes) LabeledAction(stringResource(R.string.ui_music_search_hint), {
            if (nav.route != null) nav.selectTab(nav.tab)
            nav.search.open()
        }) else null,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pane = libraryPaneWidth(maxWidth, maxHeight, LocalDensity.current.fontScale)
            val beside = pane != null && splitDetails && route in splitRoutes
            DisposableEffect(beside) { nav.besideList = beside; onDispose { nav.besideList = false } }
            // An open page keeps its place while it's open, and gives it up once it's left.
            val opened = remember { mutableMapOf<String, Int>() }
            val page = nav.page
            LaunchedEffect(page) {
                opened.filter { (key, depth) -> depth > page.depth || depth == page.depth && key != page.key }.keys.forEach { key ->
                    opened.remove(key); browseState.removeState(key)
                }
                if (page.route != null) opened[page.key] = page.depth
            }
            Row(Modifier.fillMaxSize()) {
                if (beside) Box(Modifier.width(pane).fillMaxHeight()) {
                    AppPageTop(Modifier.fillMaxSize()) {
                        browseState.SaveableStateProvider("browse-${nav.tab.name}") { MusicBrowse(nav.tab, library, playback, actions, nav) }
                    }
                }
                AppPages(page, move = { from, to -> if (to.depth >= from.depth) PageMove.Open else PageMove.Close },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    back = nav.behind.takeIf { route != null && !nav.overlaid && !beside }, onBack = nav::back) { shown ->
                    if (shown.route != null) browseState.SaveableStateProvider(shown.key) { MusicDetailPage(shown, library, playback, actions, nav) }
                    // Its list has moved into the pane.
                    else if (!beside) MusicTabs(library, playback, actions, nav, browseState)
                }
            }
        }
    }
    if (library.permissionGranted && library.onboarded) MusicSearchPage(searchState, library, playback, actions, nav, playbackPosition)
    val queueInside = Modemade.decisions.listsInPlayer && roomyPlayer(maxWidth, maxHeight, LocalDensity.current.fontScale)
    AppPlayerSheet(
        open = nav.playerOpen && current != null,
        onClose = nav::closePlayer,
        onBack = nav::back,
        previewBack = !nav.lyricsOpen && !(queueInside && nav.queueOpen),
        onCovers = { covered = it },
    ) { sheet ->
        val track = remember(library.tracks, current?.id) { library.tracks.firstOrNull { it.id == current?.id } }
        Box(sheet.fillMaxSize()) {
            AppArtworkTheme(track?.seedArgb?.let { Color(it) }) {
                MusicPlayerPage(library, playback, actions, nav, playbackPosition)
                AppMessageBar(stringResource(R.string.ui_music_close), Modifier.align(Alignment.BottomCenter).safeDrawingPadding().widthIn(max = 560.dp))
                if (nav.playerOpen && nav.queueOpen && !queueInside && current?.isExternal == false) {
                    MusicQueuePanel(playback,library,actions,pages.actions,pages.onMessage) { nav.queueOpen = false }
                }
            }
        }
    }
    }
}

/** What is playing, low on the screen. */
@Composable
internal fun MusicMiniPlayer(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation, position: () -> Long) {
    val current = playback.current ?: return
    if (!playback.connected) return
    val track = remember(library.tracks, current.id) { library.tracks.firstOrNull { it.id == current.id } }
    val levels = rememberSongLevels(playback, position)
    AppArtworkTheme(track?.seedArgb?.let { Color(it) }) {
        AppMiniPlayer(
            title = current.title, subtitle = current.artist,
            artwork = { MusicArtwork(track?.artworkPath ?: localArtworkPath(current.artworkUri), Modifier.fillMaxSize(), title = current.album ?: current.title) },
            playing = playback.showPause, toggleLabel = stringResource(if (playback.showPause) R.string.ui_music_pause else R.string.ui_music_play),
            openLabel = stringResource(R.string.ui_music_open_player, current.title),
            onToggle = actions::togglePlaying, onOpen = nav::openPlayer,
            previous = LabeledAction(stringResource(R.string.ui_music_previous), actions::previous, playback.connected && playback.canPrevious),
            next = LabeledAction(stringResource(R.string.ui_music_next), actions::next, playback.connected && playback.canNext),
            extra = if (PlatformWays.queueInMini && !current.isExternal) LabeledAction(stringResource(R.string.ui_music_queue), { nav.openPlayer(); nav.queueOpen = true }) else null,
            progress = { mediaFraction(position(), playback.durationMs) }, interactionKey = playback.interactionKey(),
            levels = levels, time = { mediaTime(position()) },
        )
    }
}

/** The tabs under one search field. The field stays while they move. */
@Composable
private fun MusicTabs(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation,
    kept: SaveableStateHolder) {
    AppPageTop(Modifier.fillMaxSize(), header = {
        Column {
            AppSearchField(nav.search, stringResource(R.string.ui_music_search_hint), actions = { PlatformMusicActions { nav.open(MusicRoute.Settings) } })
            MusicProblems(library, playback, actions)
        }
    }) {
        AppPages(nav.tab, move = { _, _ -> PageMove.Sideways }, direction = { from, to -> to.ordinal.compareTo(from.ordinal) },
            modifier = Modifier.fillMaxSize(), back = MusicTab.Albums.takeIf { nav.tab != it && nav.route == null && !nav.overlaid }, onBack = nav::back) { tab ->
            kept.SaveableStateProvider("browse-${tab.name}") { MusicBrowse(tab, library, playback, actions, nav) }
        }
    }
}

/** A page opened from the library, with Back over it. An album's page wears the colors of its cover. */
@Composable
private fun MusicDetailPage(page: MusicPage, library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation) {
    // A story fills the screen and brings its own way out.
    if (page.route == MusicRoute.Recap) return MusicDetail(page, rememberLazyListState(), library, playback, actions, nav)
    val pages = LocalMusicPages.current
    val album = if (page.route == MusicRoute.Album) remember(library.albums, page.id) { library.albums.firstOrNull { it.id == page.id } } else null
    val list = rememberLazyListState()
    val pictured = page.route == MusicRoute.Album || page.route == MusicRoute.Artist
    val scrolled by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 24 } }
    AppArtworkTheme(album?.seedArgb?.takeIf { Modemade.decisions.coverColors }?.let { Color(it) }) {
        AppSurface(Modifier.fillMaxSize(), SurfaceTone.Page) {
            if (album != null) Box { PlatformMusicPageBackdrop(album.largeArtworkPath ?: album.artworkPath) {
                if (list.firstVisibleItemIndex > 0) null else list.firstVisibleItemScrollOffset
            } }
            val named = Modemade.decisions.titleInBar
            val bar = remember { MusicPageBar() }
            AppPageTop(Modifier.fillMaxSize(), fade = !pictured || scrolled, header = {
                Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = if (named) 4.dp else Modemade.tokens.spacing.page).padding(top = 4.dp, bottom = 8.dp),
                        Arrangement.SpaceBetween, if (named) Alignment.CenterVertically else Alignment.Top) {
                        AppIconButton(UiSymbol.Back, stringResource(R.string.ui_music_back), { nav.closeDetail() }, filled = true)
                        val more = when (page.route) {
                            MusicRoute.Album -> album?.let { albumGroup(it, library, actions, pages.actions, nav) }
                            MusicRoute.Artist -> library.artists.firstOrNull { it.id == page.id }?.let { artistGroup(it, library, actions, pages.actions) }
                            else -> null
                        }
                        if (named) bar.Title(Modifier.weight(1f).padding(horizontal = 4.dp))
                        val open = more?.let { { nav.groupMenu = it } } ?: bar.more
                        if (open != null) AppIconButton(UiSymbol.More, stringResource(R.string.ui_more_options), open, filled = true)
                    }
                    MusicProblems(library, playback, actions)
                }
            }) { CompositionLocalProvider(LocalMusicPageBar provides bar) { MusicDetail(page, list, library, playback, actions, nav) } }
        }
    }
}

/** What isn't going well, in words, with what to do about it. */
@Composable
private fun MusicProblems(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Modemade.tokens.spacing.page + Modemade.tokens.spacing.textInset)) {
        if (library.scanFailed) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(stringResource(R.string.ui_music_scan_failed), Modifier.weight(1f), TextRole.Supporting, TextTone.Error)
            AppButton(stringResource(R.string.ui_music_retry), actions::rescan, kind = ButtonKind.Text)
        }
        playback.error?.let { AppText(it, Modifier.padding(vertical = 6.dp), TextRole.Supporting, TextTone.Error) }
        if (!playback.connected) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AppText(stringResource(R.string.ui_music_playback_unavailable), Modifier.weight(1f), TextRole.Caption, TextTone.Secondary)
            AppButton(stringResource(R.string.ui_music_retry), actions::connectPlayback, kind = ButtonKind.Text)
        }
    }
}

@Composable
private fun MusicBrowse(tab: MusicTab, library: MusicLibraryUiState, playback: PlaybackState,
    actions: MusicActions, nav: MusicNavigation) {
    val pages = LocalMusicPages.current
    if (tab == MusicTab.Library) {
        MusicCollectionsScreen(pages.state,pages.actions,
            openPlaylist = { nav.open(MusicRoute.Playlist,it) },
            openGenres = { nav.open(MusicRoute.Genres) },
            openFolder = { nav.open(MusicRoute.Folder,path = it) },
            openStats = { nav.open(MusicRoute.Stats) },openSettings = { nav.open(MusicRoute.Settings) },
            onMessage = pages.onMessage)
        return
    }
    val locale = LocalResources.current.configuration.locales[0]
    // The backend sorts and persists these orders; playback uses the same ordering.
    val albums = library.albums
    val tracks = library.tracks
    val artists = library.artists
    val labels = when (tab) {
        MusicTab.Artists -> listOf(R.string.ui_music_sort_name, R.string.ui_music_sort_most_songs)
        MusicTab.Albums -> listOf(R.string.ui_music_sort_title, R.string.ui_music_sort_artist, R.string.ui_music_sort_year, R.string.ui_music_sort_date_added)
        MusicTab.Songs -> listOf(R.string.ui_music_sort_title, R.string.ui_music_sort_artist, R.string.ui_music_sort_album, R.string.ui_music_sort_date_added)
        MusicTab.Library -> return
    }.map { stringResource(it) }
    val selectedSort = when (tab) {
        MusicTab.Artists -> library.artistSort.ordinal
        MusicTab.Albums -> library.albumSort.ordinal
        MusicTab.Songs -> library.songSort.ordinal
        MusicTab.Library -> return
    }
    val onSort: (Int) -> Unit = { index ->
        when (tab) {
            MusicTab.Artists -> actions.setArtistSort(ArtistSort.entries[index])
            MusicTab.Albums -> actions.setAlbumSort(AlbumSort.entries[index])
            MusicTab.Songs -> actions.setSongSort(SongSort.entries[index])
            MusicTab.Library -> Unit
        }
    }
    val sortLine = labels.getOrNull(selectedSort)?.let { label ->
        val lettered = when (tab) {
            MusicTab.Artists -> library.artistSort == ArtistSort.Name
            MusicTab.Albums -> library.albumSort == AlbumSort.Title || library.albumSort == AlbumSort.Artist
            else -> library.songSort != SongSort.DateAdded
        }
        if (lettered) stringResource(R.string.ui_music_sort_letters, label)
        else if (tab == MusicTab.Artists) label else stringResource(R.string.ui_music_sort_newest, label)
    }
    val heading: @Composable (String, String) -> Unit = { title, count ->
        PlatformMusicHeading(title, count, LabeledAction(stringResource(R.string.ui_music_shuffle), actions::shuffleAll, playback.connected && tracks.isNotEmpty()),
            MusicSortMenu(labels, selectedSort, onSort, sortLine.orEmpty(), if (tab == MusicTab.Albums) library.albumsAsGrid else null, actions::albumsAsGrid))
    }
    if (tracks.isEmpty()) return MusicEmptyLibrary(tab, library, actions) { nav.open(MusicRoute.Folders) }
    val fastScroll = stringResource(R.string.ui_fast_scroll)
    val page = Modemade.tokens.spacing.page
    when (tab) {
        MusicTab.Artists -> {
            val list = rememberLazyListState()
            AppPageScroll(list)
            AppFastScroll(fastScroll, remember(artists, library.artistSort) { artists.map { artistScrollSection(it.name, library.artistSort) } },
                { (list.firstVisibleItemIndex - 1).coerceAtLeast(0) }, { list.scrollToItem(it + 1) }) {
                LazyColumn(state = list, contentPadding = musicPagePadding()) {
                    item("header") { heading(stringResource(R.string.ui_music_artists), pluralStringResource(R.plurals.ui_music_artist_count, artists.size, artists.size)) }
                    artistRows(artists, nav, library, actions)
                }
            }
        }
        MusicTab.Albums -> {
            val recent = if (Modemade.decisions.recentStrip) recentCovers(library, nav) else emptyList()
            val lead = if (recent.isEmpty()) 1 else 2
            val sections = remember(albums, library.albumSort) { albums.map { albumScrollSection(it, library.albumSort) } }
            val count = pluralStringResource(R.plurals.ui_music_album_count, albums.size, albums.size)
            if (library.albumsAsGrid) BoxWithConstraints(Modifier.fillMaxSize()) {
                val covers = Modemade.decisions.coverGrid
                val grid = rememberLazyGridState()
                AppPageScroll(grid)
                AppFastScroll(fastScroll, sections, { (grid.firstVisibleItemIndex - lead).coerceAtLeast(0) }, { grid.scrollToItem(it + lead) }) {
                    LazyVerticalGrid(GridCells.Fixed(covers.columnsIn(maxWidth, LocalDensity.current.fontScale)), state = grid, contentPadding = musicPagePadding(side = covers.edge),
                        horizontalArrangement = Arrangement.spacedBy(covers.gap), verticalArrangement = Arrangement.spacedBy(covers.rowGap)) {
                        if (recent.isNotEmpty()) item("recent", { GridItemSpan(maxLineSpan) }) { AppCoverStrip(recent, Modifier.bleed(covers.edge)) }
                        item("header", { GridItemSpan(maxLineSpan) }) { Box(Modifier.bleed(covers.edge).padding(horizontal = page)) { heading(stringResource(R.string.ui_music_albums), count) } }
                        items(albums, key = { it.id }) { album -> MusicAlbumTile(album, PlatformAlbumLine(album), library, actions, nav) { nav.pick(MusicRoute.Album, album.id) } }
                    }
                }
            } else {
                val list = rememberLazyListState()
                AppPageScroll(list)
                AppFastScroll(fastScroll, sections, { (list.firstVisibleItemIndex - lead).coerceAtLeast(0) }, { list.scrollToItem(it + lead) }) {
                    MusicSwipeList(state = list, contentPadding = musicPagePadding()) {
                        if (recent.isNotEmpty()) item("recent") { AppCoverStrip(recent, Modifier.bleed(page).padding(bottom = 16.dp)) }
                        item("header") { heading(stringResource(R.string.ui_music_albums), count) }
                        albumRows(albums, nav, library, actions) { nav.pick(MusicRoute.Album, it) }
                    }
                }
            }
        }
        MusicTab.Songs -> {
            val groups = remember(tracks, library.songSort, locale) {
                if (library.songSort == SongSort.DateAdded) listOf("" to tracks)
                else songSections(tracks) {
                    when (library.songSort) {
                        SongSort.Artist -> it.artist
                        SongSort.Album -> it.album
                        else -> TagNormalizer.sortKey(it.title).firstOrNull()?.takeIf { ch -> ch.isLetter() }?.toString()?.uppercase(locale) ?: "#"
                    }
                }
            }
            val sectioned = PlatformWays.letterHeadings || library.songSort != SongSort.Title
            val list=rememberLazyListState()
            AppPageScroll(list)
            val indexed = remember(groups, sectioned) {
                buildList { var index=1; groups.forEach { (label,rows) ->
                    if(sectioned && label.isNotBlank()) index++
                    rows.forEach { row -> add(index++ to songScrollSection(row,library.songSort)) }
                } }
            }
            AppFastScroll(fastScroll, remember(indexed) { indexed.map { it.second } },{ (indexed.binarySearchBy(list.firstVisibleItemIndex) { it.first }.let { if(it>=0)it else -it-2 }).coerceAtLeast(0) },{ list.scrollToItem(indexed[it].first) }) {
            MusicSwipeList(state=list,contentPadding = musicPagePadding()) {
                item("header") { heading(stringResource(R.string.ui_music_songs), pluralStringResource(R.plurals.ui_music_song_count, tracks.size, tracks.size)) }
                groups.forEachIndexed { index, (label, rows) ->
                    if (sectioned && label.isNotBlank()) item("section-$index") { PlatformMusicSection(label) }
                    trackRows(rows, library, playback, actions, nav)
                }
            } }
        }
    }
}

/** Nothing to browse: still looking, couldn't look, or no music on the phone. */
@Composable
private fun MusicEmptyLibrary(tab: MusicTab, library: MusicLibraryUiState, actions: MusicActions, chooseFolder: () -> Unit) {
    val name = stringResource(when (tab) {
        MusicTab.Artists -> R.string.ui_music_artists
        MusicTab.Albums -> R.string.ui_music_albums
        else -> R.string.ui_music_songs
    })
    if (library.loading) return AppLoadingPage(stringResource(R.string.ui_music_opening_library))
    if (library.scanning) return MusicImportPage()
    LazyColumn(contentPadding = musicPagePadding()) {
        item {
            if (library.scanFailed)
                AppStatus(StatusKind.Error, stringResource(R.string.ui_music_scan_failed), action = LabeledAction(stringResource(R.string.ui_music_retry), actions::rescan))
            else PlatformMusicEmpty(name, stringResource(R.string.ui_music_empty_title), stringResource(R.string.ui_music_empty_detail_library),
                LabeledAction(stringResource(R.string.ui_music_empty_action), chooseFolder))
        }
    }
}

@Composable
private fun MusicAlbumTile(album: MusicAlbumUi, detail: String, library: MusicLibraryUiState, actions: MusicActions, nav: MusicNavigation, open: () -> Unit) {
    val pages = LocalMusicPages.current
    AppMediaTile(album.title, subtitle = detail, onClick = open, titles = Modemade.decisions.coverGrid.titles,
        artwork = { MusicArtwork(album.artworkPath, Modifier.fillMaxSize(), title = album.title) },
        onLongClick = { nav.groupMenu = albumGroup(album, library, actions, pages.actions, nav) })
}

private fun LazyListScope.artistRows(artists: List<MusicArtistUi>, nav: MusicNavigation,library: MusicLibraryUiState,actions: MusicActions) {
    itemsIndexed(artists, key = { _, a -> "artist-${a.id}" }) { i, artist ->
        val pages = LocalMusicPages.current
        AppListRow(artist.name,
            subtitle = stringResource(R.string.ui_music_two_parts,
                pluralStringResource(R.plurals.ui_music_album_count, artist.albumCount, artist.albumCount),
                pluralStringResource(R.plurals.ui_music_song_count, artist.trackCount, artist.trackCount)),
            artwork = { MusicArtwork(artist.artworkPath, Modifier.fillMaxSize(), UiSymbol.Artists, artist.name) }, artworkShape = ArtworkShape.Circle, artworkSize = PlatformWays.rowCover,
            groupPosition = GroupPosition(i, artists.size), onClick = { nav.pick(MusicRoute.Artist, artist.id) },
            onLongClick = { nav.groupMenu = artistGroup(artist,library,actions,pages.actions) })
        MusicRowGap(i, artists.size)
    }
}

private fun LazyListScope.albumRows(albums: List<MusicAlbumUi>, nav: MusicNavigation,library: MusicLibraryUiState,actions: MusicActions,extraRow:Boolean=false,
    open: (Long) -> Unit = { nav.open(MusicRoute.Album, it) }) {
    itemsIndexed(albums, key = { _, a -> "album-${a.id}" }) { i, album ->
        val pages = LocalMusicPages.current
        AppListRow(album.title, subtitle = album.artist, artwork = { MusicArtwork(album.artworkPath, Modifier.fillMaxSize(), title = album.title) }, artworkSize = PlatformWays.rowCover,
            groupPosition = GroupPosition(i, albums.size + if(extraRow)1 else 0), onClick = { open(album.id) },
            onLongClick = { nav.groupMenu = albumGroup(album,library,actions,pages.actions,nav) })
        MusicRowGap(i, albums.size + if(extraRow)1 else 0)
    }
}

private fun LazyListScope.trackRows(tracks: List<MusicTrackUi>, library: MusicLibraryUiState, playback: PlaybackState,
    actions: MusicActions, nav: MusicNavigation, context: MusicTrackContext = MusicTrackContext.AllSongs, albumArtist: String? = null) {
    val albumContext = context as? MusicTrackContext.Album
    itemsIndexed(tracks, key = { _, t -> "track-${t.id}" }) { i, track ->
        val current = playback.current?.id == track.id
        val liked = track.id in library.likedIds
        AppListRow(track.title, subtitle = if (albumContext != null) track.artist.takeUnless { it.isBlank() || it == albumArtist } else stringResource(R.string.ui_music_two_parts, track.artist, track.album),
            leading = if (albumContext != null) { {
                Box(Modifier.widthIn(min = 24.dp), contentAlignment = Alignment.Center) { AppRowNumber(track.trackNo ?: (i + 1), current, current && playback.playing) }
            } } else null,
            artwork = if (albumContext == null) { { MusicArtwork(track.artworkPath, Modifier.fillMaxSize(), title = track.album) } } else null,
            artworkSize = 48.dp, current = current, playing = current && playback.playing, liked = liked,
            stateDescription = songState(track, library, playback), trailingText = if (albumContext != null || PlatformWays.lengthsInLists) track.lengthLabel() else null,
            groupPosition = GroupPosition(i, tracks.size), interactionKey = track.id,
            onClick = if (playback.connected) ({ actions.playInContext(track.id, context) }) else null,
            onLongClick = { nav.trackMenu = TrackMenuRequest(track.id) { actions.playInContext(track.id, context) } },
            swipeStart = LabeledAction(stringResource(if (liked) R.string.ui_music_unlike else R.string.ui_music_like), { actions.setLiked(track.id, !liked) },
                icon = { AppSymbol(if (liked) UiSymbol.Like else UiSymbol.LikeFilled) }),
            swipeEnd = if (playback.connected && !playback.externalPlaying) LabeledAction(stringResource(R.string.ui_music_queue_add),
                { actions.enqueue(track.id, false) }, icon = { AppSymbol(UiSymbol.Queue) }) else null,
        )
        MusicRowGap(i, tracks.size)
    }
}

/** Where a song is in an album's list: under the album's head, and a heading for each disc when there are more. */
internal fun albumRowIndex(discs: List<List<MusicTrackUi>>, songId: Long): Int? {
    var row = 1
    discs.forEach { songs ->
        if (discs.size > 1) row++
        val at = songs.indexOfFirst { it.id == songId }
        if (at >= 0) return row + at
        row += songs.size
    }
    return null
}

/** Brings the song the album was opened for into view, unless all of it already is. */
@Composable
private fun ShowSong(nav: MusicNavigation, list: LazyListState, discs: List<List<MusicTrackUi>>) {
    val song = nav.songToShow ?: return
    // Another album's page can still be on its way out; the request isn't for that one.
    val row = remember(discs, song) { albumRowIndex(discs, song) } ?: return
    LaunchedEffect(song, row) {
        val layout = snapshotFlow { list.layoutInfo }.first { it.totalItemsCount > row }
        val seen = layout.visibleItemsInfo.firstOrNull { it.index == row }
        val end = layout.viewportEndOffset - layout.afterContentPadding
        // A quarter of the way down, like the current line of the lyrics.
        if (seen == null || seen.offset < 0 || seen.offset + seen.size > end) list.scrollToItem(row, -layout.viewportSize.height / 4)
        nav.songToShow = null
    }
}

@Composable
private fun MusicDetail(page: MusicPage, list: LazyListState, library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation) {
    val pages = LocalMusicPages.current
    val moreTrack: (MusicTrackUi, ()->Unit)->Unit = { track,play -> nav.trackMenu = TrackMenuRequest(track.id,play) }
    when (page.route) {
        MusicRoute.Playlist -> MusicPlaylistDetailScreen(page.id,pages.state,library,playback,actions,pages.actions,
            onDeleted = nav::closeDetail,onMessage = pages.onMessage,onMoreTrack = moreTrack)
        MusicRoute.Genres -> MusicGenresScreen(pages.state.collections) { nav.open(MusicRoute.Genre,it) }
        MusicRoute.Genre -> MusicGenreDetailScreen(page.id,pages.state.genre,library,playback,actions,pages.actions,moreTrack)
        MusicRoute.Folder -> MusicFolderDetailScreen(page.path,pages.state.folder,library,playback,actions,pages.actions,
            openFolder = { nav.open(MusicRoute.Folder,path = it) },onMoreTrack = moreTrack)
        MusicRoute.Stats -> MusicStatisticsScreen(pages.routeStatistics(),library,playback,actions,pages.actions,
            openAlbum = { nav.open(MusicRoute.Album,it) },openArtist = { nav.open(MusicRoute.Artist,it) },
            openRecap = { nav.open(MusicRoute.Recap,it.toLong()) })
        MusicRoute.Recap -> MusicRecapScreen(pages.routeStatistics(),page.id.toInt(),library,playback,actions,pages.actions,pages.onMessage,openAlbum={nav.open(MusicRoute.Album,it)},openArtist={nav.open(MusicRoute.Artist,it)},close={ nav.closeDetail() })
        MusicRoute.Settings -> MusicSettingsScreen(pages.state,playback,pages.actions,actions,
            openFolders = { nav.open(MusicRoute.Folders) },openNotices = { nav.open(MusicRoute.Notices) },onMessage = pages.onMessage)
        MusicRoute.Notices -> LazyColumn(Modifier.fillMaxSize(),contentPadding = musicPagePadding(16.dp, 16.dp)) {
            item("title") { PlatformMusicHeading(stringResource(R.string.ui_licenses),null) }
            item("licenses") { MusicNoticesContent() }
        }
        MusicRoute.ArtistLiked -> {
            val artistId = page.id
            val artist = library.artists.firstOrNull { it.id == artistId }
            val rows by remember(pages.actions,artistId) { pages.actions.artistLikedTracks(artistId) }.collectAsStateWithLifecycle(initialValue = emptyList())
            CollectionDetail(stringResource(R.string.ui_artist_liked,artist?.name.orEmpty()),rows,library,playback,actions,
                playAll = { pages.actions.playArtistLiked(artistId,it) },queueAll = { pages.actions.enqueueArtistLiked(artistId) },
                playTrack = { pages.actions.playArtistLikedTrack(artistId,it.id) },onMoreTrack = moreTrack)
        }
        MusicRoute.Folders -> MusicFolderList(library, actions, false)
        MusicRoute.Album -> {
            val album = remember(library.albums, page.id) { library.albums.firstOrNull { it.id == page.id } }
            val tracks = library.albumTracks[page.id].orEmpty()
            if (album == null) AppStatus(StatusKind.Empty, stringResource(R.string.ui_music_empty_detail))
            else {
                val discs = remember(tracks) { tracks.groupBy { it.discNo ?: 1 } }
                ShowSong(nav, list, discs.values.toList())
                MusicSwipeList(Modifier.fillMaxSize(), list, contentPadding = musicPagePadding()) {
                    item("album-hero") {
                        PlatformMusicDetailHero(MusicHero(album.title, album.artist, album.largeArtworkPath ?: album.artworkPath, tracks.size, album.durationMs,
                            year = album.year, quality = albumQuality(tracks), onByline = { nav.open(MusicRoute.Artist, album.artistId) }),
                            LabeledAction(stringResource(R.string.ui_music_play), { actions.playAlbum(album.id) }, playback.connected && tracks.isNotEmpty(), { AppSymbol(UiSymbol.Play) }),
                            LabeledAction(stringResource(R.string.ui_music_shuffle), { actions.playAlbum(album.id, true) }, playback.connected && tracks.isNotEmpty(), { AppSymbol(UiSymbol.Shuffle) }))
                    }
                    discs.forEach { (disc,rows) ->
                        if(discs.size>1) item("disc-$disc") { PlatformMusicSection(stringResource(R.string.ui_disc,disc)) }
                        trackRows(rows, library, playback, actions, nav, MusicTrackContext.Album(album.id), album.artist)
                    }
                    item("album-foot") { PlatformMusicListFoot(tracks.size, album.durationMs) }
                }
            }
        }
        MusicRoute.Artist -> {
            val artist = remember(library.artists, page.id) { library.artists.firstOrNull { it.id == page.id } }
            val tracks = library.artistTracks[page.id].orEmpty()
            val albums = remember(library.albums,page.id) {
                library.albums.filter { it.artistId==page.id }.orderedArtistAlbums(ArtistAlbumOrder.Newest)
            }
            val liked by remember(pages.actions,page.id) { pages.actions.artistLikedTracks(page.id) }.collectAsStateWithLifecycle(initialValue=emptyList())
            if (artist == null) AppStatus(StatusKind.Empty, stringResource(R.string.ui_music_empty_detail))
            else MusicSwipeList(Modifier.fillMaxSize(), list, contentPadding = musicPagePadding()) {
                item("artist-hero") {
                    PlatformMusicDetailHero(MusicHero(artist.name, pluralStringResource(R.plurals.ui_music_album_count, albums.size, albums.size),
                        artist.artworkPath, tracks.size, tracks.sumOf { it.durationMs }, artist = true),
                        LabeledAction(stringResource(R.string.ui_music_play), { actions.playArtist(artist.id) }, playback.connected && tracks.isNotEmpty(), { AppSymbol(UiSymbol.Play) }),
                        LabeledAction(stringResource(R.string.ui_music_shuffle), { actions.playArtist(artist.id, true) }, playback.connected && tracks.isNotEmpty(), { AppSymbol(UiSymbol.Shuffle) }))
                }
                if (liked.isNotEmpty()) {
                    val preview=liked.take(3)
                    val seeAll=liked.size>3
                    val count=preview.size+if(seeAll)1 else 0
                    item("liked-title") { PlatformMusicSection(stringResource(R.string.liked_songs)) }
                    itemsIndexed(preview,key={_,track->"artist-liked-${track.id}"}) { i,track ->
                        val play={pages.actions.playArtistLikedTrack(artist.id,track.id)}
                        CollectionTrackRow(track,library,playback,actions,i,count,play,{moreTrack(track,play)},"artist-liked-${track.id}")
                        MusicRowGap(i,count)
                    }
                    if(seeAll) item("liked-all") {
                        AppListRow(stringResource(R.string.ui_artist_liked,artist.name),
                            subtitle=pluralStringResource(R.plurals.ui_music_song_count,liked.size,liked.size),
                            groupPosition=GroupPosition(count-1,count),trailing={AppSymbol(UiSymbol.ChevronRight)},
                            onClick={nav.open(MusicRoute.ArtistLiked,artist.id)})
                    }
                }
                if (albums.isNotEmpty()) {
                    item("albums-heading") { PlatformMusicSection(stringResource(R.string.ui_music_albums)) }
                    albumRows(albums.take(4),nav,library,actions,extraRow=albums.size>4)
                    if(albums.size>4) item("albums-all") {
                        AppListRow(stringResource(R.string.ui_all_albums),subtitle=pluralStringResource(R.plurals.ui_music_album_count,albums.size,albums.size),
                            groupPosition=GroupPosition(4,5),trailing={AppSymbol(UiSymbol.ChevronRight)},onClick={nav.open(MusicRoute.ArtistAlbums,artist.id)})
                    }
                }
                if (tracks.isNotEmpty()) {
                    item("tracks-heading") { PlatformMusicSection(stringResource(R.string.ui_music_songs)) }
                    trackRows(tracks, library, playback, actions, nav, MusicTrackContext.Artist(artist.id))
                }
            }
        }
        MusicRoute.ArtistAlbums -> {
            val artist = library.artists.firstOrNull { it.id == page.id }
            var order by rememberSaveable(page.id) { mutableStateOf(ArtistAlbumOrder.Newest) }
            val albums = remember(library.albums,page.id,order) { library.albums.filter { it.artistId == page.id }.orderedArtistAlbums(order) }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val covers = Modemade.decisions.coverGrid
                LazyVerticalGrid(GridCells.Fixed(covers.columnsIn(maxWidth, LocalDensity.current.fontScale)), contentPadding = musicPagePadding(side = covers.edge),
                    horizontalArrangement = Arrangement.spacedBy(covers.gap), verticalArrangement = Arrangement.spacedBy(covers.rowGap)) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        val labels = listOf(R.string.ui_newest, R.string.ui_oldest, R.string.ui_music_sort_title).map { stringResource(it) }
                        Box(Modifier.bleed(covers.edge).padding(horizontal = Modemade.tokens.spacing.page)) {
                            PlatformMusicHeading(artist?.name ?: stringResource(R.string.ui_music_albums), pluralStringResource(R.plurals.ui_music_album_count, albums.size, albums.size),
                                sort = MusicSortMenu(labels, order.ordinal, { order = ArtistAlbumOrder.entries[it] }, labels[order.ordinal]))
                        }
                    }
                    items(albums, key = { it.id }) { album -> MusicAlbumTile(album, album.year?.toString() ?: album.artist, library, actions, nav) { nav.open(MusicRoute.Album, album.id) } }
                }
            }
        }
        null -> Unit
    }
}

/** Contiguous sections preserve the backend order, including articles and accented sort keys. */
internal fun songSections(tracks: List<MusicTrackUi>, label: (MusicTrackUi) -> String): List<Pair<String,List<MusicTrackUi>>> {
    val sections = mutableListOf<Pair<String, MutableList<MusicTrackUi>>>()
    tracks.forEach { track ->
        val name = label(track)
        val tail = sections.lastOrNull()
        if (tail?.first == name) tail.second.add(track)
        else sections.add(name to mutableListOf(track))
    }
    return sections
}

internal fun albumGroup(album: MusicAlbumUi,library: MusicLibraryUiState,basic: MusicActions,actions: MusicPageActions,nav:MusicNavigation) =
    MusicGroupTarget(album.title,library.albumTracks[album.id].orEmpty().map { it.id },
        { shuffle -> basic.playAlbum(album.id,shuffle) },{ next -> actions.enqueueAlbum(album.id,next) },
        openArtist=if(library.artists.any{it.id==album.artistId}) ({nav.open(MusicRoute.Artist,album.artistId)}) else null)
internal fun artistGroup(artist: MusicArtistUi,library: MusicLibraryUiState,basic: MusicActions,actions: MusicPageActions) =
    MusicGroupTarget(artist.name,library.artistTracks[artist.id].orEmpty().map { it.id },
        { shuffle -> basic.playArtist(artist.id,shuffle) },{ next -> actions.enqueueArtist(artist.id,next) })
