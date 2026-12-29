package com.gregmking.modemade.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.AppShortcuts
import com.gregmking.modemade.music.ExternalNavigationRequest
import com.gregmking.modemade.music.externalPlayerReady
import com.gregmking.modemade.music.ui.parity.*
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.library.SmartList
import com.gregmking.modemade.music.library.model.AlbumSort
import com.gregmking.modemade.music.library.model.ArtistSort
import com.gregmking.modemade.music.library.model.SongSort
import com.gregmking.modemade.music.library.model.TagNormalizer
import com.gregmking.modemade.music.presentation.*
import kotlinx.coroutines.flow.collect

internal enum class MusicTab { Artists, Albums, Songs, Library }
internal enum class MusicRoute {
    Album, Artist, ArtistAlbums, Liked, Folders, Playlist, Genres, Genre, Folder, Stats, Recap, Settings, Notices, ArtistLiked
}
private data class MusicDestination(val route: MusicRoute, val id: Long, val path: String)
internal data class ParityTrackMenuRequest(val id: Long, val play: () -> Unit)

internal data class MusicPage(val route: MusicRoute?, val id: Long, val path: String, val depth: Int) {
    val key get() = "$depth/$route/$id/$path"
    companion object { /** The tabs. */ val Root = MusicPage(null, 0L, "", 0) }
}

@Stable
internal class MusicNavigation {
    var tab by mutableStateOf(MusicTab.Albums)
    var route by mutableStateOf<MusicRoute?>(null)
    var id by mutableLongStateOf(0L)
    var path by mutableStateOf("")
    var playerOpen by mutableStateOf(false)
    var searchOpenRequest by mutableLongStateOf(0L)
    private var searchSequence = 0L
    private var returnToSearch = false
    fun requestSearch() { searchOpenRequest = ++searchSequence }
    fun fromSearch() { returnToSearch = true; searchOpenRequest = 0L }
    var queueOpen by mutableStateOf(false)
    var lyricsOpen by mutableStateOf(false)
    var timerOpen by mutableStateOf(false)
    var playerMore by mutableStateOf(false)
    var trackMenu by mutableStateOf<MusicTrackMenuRequest?>(null)
    var parityTrackMenu by mutableStateOf<ParityTrackMenuRequest?>(null)
    var groupMenu by mutableStateOf<MusicGroupTarget?>(null)
    private val history = mutableStateListOf<MusicDestination>()
    /** The page on screen, and the one Back returns to. */
    val page get() = route?.let { MusicPage(it, id, path, history.size + 1) } ?: MusicPage.Root
    val behind get() = history.lastOrNull()?.let { MusicPage(it.route, it.id, it.path, history.size) } ?: MusicPage.Root
    /** Something over the page takes Back first. */
    val overlaid get() = groupMenu != null || parityTrackMenu != null || trackMenu != null || playerMore || timerOpen || queueOpen || lyricsOpen || playerOpen
    fun selectTab(tab: MusicTab) { this.tab = tab; route = null; path = ""; history.clear(); returnToSearch = false; searchOpenRequest = 0L }
    fun open(route: MusicRoute, id: Long = 0L, path: String = "") {
        if (this.route == route && this.id == id && this.path == path) return
        this.route?.let { history.add(MusicDestination(it,this.id,this.path)) }
        searchOpenRequest = 0L
        this.route = route; this.id = id; this.path = path
    }
    /** Picking from the list beside a page swaps that page, so Back doesn't step through each one looked at. */
    fun replace(route: MusicRoute, id: Long) { history.clear(); this.route = null; open(route, id) }
    var besideList by mutableStateOf(false)
    fun pick(route: MusicRoute, id: Long) = if (besideList) replace(route, id) else open(route, id)
    fun closeDetail() {
        val previous = history.removeLastOrNull()
        route = previous?.route; id = previous?.id ?: 0L; path = previous?.path.orEmpty()
        if (previous == null && returnToSearch) { returnToSearch = false; requestSearch() }
    }
    fun closePlayer() {
        playerOpen = false; queueOpen = false; lyricsOpen = false; timerOpen = false; playerMore = false
    }
    fun back() {
        when {
            groupMenu != null -> groupMenu = null
            parityTrackMenu != null -> parityTrackMenu = null
            trackMenu != null -> trackMenu = null
            playerMore -> playerMore = false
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
        val Saver = listSaver<MusicNavigation, Any>(
            save = { listOf(it.tab.name,it.route?.name.orEmpty(),it.id,it.playerOpen,it.path,it.lyricsOpen,it.returnToSearch,it.searchSequence,it.queueOpen,it.timerOpen) +
                it.history.flatMap { entry -> listOf(entry.route.name,entry.id,entry.path) } },
            // State saved by an older version may not fit; starting at the top beats a crash.
            restore = { runCatching {
                MusicNavigation().apply {
                    tab = MusicTab.valueOf(it[0] as String)
                    route = (it[1] as String).takeIf(String::isNotEmpty)?.let { name -> MusicRoute.valueOf(name) }
                    id = it[2] as Long
                    playerOpen = it[3] as Boolean
                    path = it[4] as String
                    lyricsOpen = it[5] as Boolean
                    returnToSearch = it[6] as Boolean
                    searchSequence = it[7] as Long
                    queueOpen = it[8] as Boolean
                    timerOpen = it[9] as Boolean
                    it.drop(10).chunked(3).forEach { entry ->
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
    val host = LocalMusicParity.current
    // Messages from outside the screen, such as a finished backup, join the same bar.
    LaunchedEffect(host?.message) {
        host?.message?.let { notices.show(it); host.dismissMessage() }
    }
    UiMessageTimeout(notices)
    val resources = LocalResources.current
    val parity = remember(host, notices, resources) {
        host?.copy(onMessage = notices::show, actions = ConfirmingParityActions(host.actions) { next ->
            notices.show(resources.getString(if (next) R.string.ui_music_playing_next else R.string.ui_music_queued))
        })
    }
    CompositionLocalProvider(LocalUiMessages provides notices, LocalMusicParity provides parity) {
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
    val navigation = rememberSaveable(saver = MusicNavigation.Saver) { MusicNavigation() }
    val parity = LocalMusicParity.current
    val resources = LocalResources.current
    val latestParity by rememberUpdatedState(parity)
    val presentedActions = remember(actions,navigation,resources) { object : MusicActions by actions {
        override fun setLiked(id:Long,liked:Boolean) {
            if(!liked && (navigation.route in setOf(MusicRoute.Liked,MusicRoute.ArtistLiked,MusicRoute.Artist) ||
                (navigation.route==MusicRoute.Playlist && latestParity?.state?.collections?.playlists?.any { it.id==navigation.id && it.smart==SmartList.Liked }==true))) notices.show(
                UiMessage(resources.getString(R.string.ui_parity_unliked),LabeledAction(resources.getString(R.string.ui_parity_undo),{ actions.setLiked(id,true) }),key=id))
            actions.setLiked(id,liked)
        }
        override fun enqueue(id: Long, next: Boolean) {
            actions.enqueue(id,next)
            notices.show(resources.getString(if (next) R.string.ui_music_playing_next else R.string.ui_music_queued))
        }
    } }
    val external = playback.current?.isExternal == true
    val permittedLibrary = library.permissionGranted && library.onboarded
    LaunchedEffect(navigation.playerOpen,permittedLibrary) {
        if(navigation.playerOpen || !permittedLibrary) navigation.searchOpenRequest=0L
        if(!permittedLibrary && notices.current?.action != null) notices.dismiss()
    }
    // Liked again some other way, there's nothing left to undo.
    LaunchedEffect(library.likedIds) {
        val unliked = notices.current?.key as? Long
        if (unliked != null && unliked in library.likedIds) notices.dismiss()
    }
    // Opening the app while music plays goes straight to the player, once per launch.
    var launchChecked by rememberSaveable { mutableStateOf(!openPlayerIfPlaying) }
    LaunchedEffect(permittedLibrary, playback.connected, launchChecked) {
        if (!launchChecked && permittedLibrary && playback.connected) {
            launchChecked = true
            if (playback.playing && playback.current != null) navigation.playerOpen = true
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
                AppShortcuts.ACTION_OPEN_LIKED -> { navigation.closePlayer(); navigation.selectTab(MusicTab.Library); navigation.open(if (parity != null) MusicRoute.Playlist else MusicRoute.Liked, if (parity != null) SmartList.Liked.id else 0L) }
                AppShortcuts.ACTION_OPEN_SEARCH -> { navigation.closePlayer(); navigation.selectTab(MusicTab.Albums); navigation.requestSearch() }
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
    LaunchedEffect(parity?.actions,navigation.route,navigation.id,navigation.path) {
        parity?.actions?.let { model ->
            model.selectPlaylist(navigation.id.takeIf { navigation.route == MusicRoute.Playlist })
            model.selectGenre(navigation.id.takeIf { navigation.route == MusicRoute.Genre })
            model.selectFolder(navigation.path.takeIf { navigation.route == MusicRoute.Folder })
            model.selectRecapYear(navigation.id.toInt().takeIf { navigation.route == MusicRoute.Recap })
        }
    }
    val request = if (navigation.playerOpen && navigation.lyricsOpen && (permittedLibrary || external))
        parity?.actions?.currentLyricsRequest() else null
    LaunchedEffect(parity?.actions,navigation.lyricsOpen,navigation.playerOpen,playback.interactionKey(),request) {
        if (request != null) parity?.showLyrics?.invoke(request) else parity?.hideLyrics?.invoke()
    }
    DisposableEffect(parity?.actions) {
        onDispose { parity?.hideLyrics?.invoke() }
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
        MusicParityOverlays(visibleLibrary,playback,presentedActions,navigation)
    } else if (!library.permissionGranted) {
        MusicPermissionPage(onRequestPermission,onAppSettings,
            openExternalPlayer = if (external) ({ navigation.playerOpen = true }) else null)
    } else if (!library.onboarded) {
        MusicFolderSetupPage(library,actions)
    } else {
        BackHandler(navigation.canBack) { navigation.back() }
        PlatformMusicContent(library,playback,presentedActions,navigation,playbackPosition,searchState)
        MusicParityOverlays(library,playback,presentedActions,navigation)
    }
}

@Composable
private fun MusicParityOverlays(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation) {
    val parity = LocalMusicParity.current ?: return
    nav.groupMenu?.let { group ->
        MusicGroupMenu(group,parity.state,playback,parity.actions,{ nav.groupMenu = null },parity.onMessage)
    }
    if (nav.playerOpen && nav.timerOpen && playback.current != null) {
        val timer = playback.sleepTimer
        MusicSleepTimerPanel(timer.endsAt,timer.endOfSong,timer.on,parity.actions::setSleepTimer) { nav.timerOpen = false }
    }
    val baseMenu = nav.trackMenu
    val parityMenu = nav.parityTrackMenu
    val playerTrackId = playback.current?.id?.takeIf { nav.playerMore && playback.current?.isExternal != true }
    val trackId = parityMenu?.id ?: baseMenu?.id ?: playerTrackId
    val track = trackId?.let { id -> library.tracks.firstOrNull { it.id == id } }
    if (track != null) {
        fun dismiss() { nav.parityTrackMenu = null; nav.trackMenu = null; nav.playerMore = false }
        val play = parityMenu?.play ?: baseMenu?.let { request -> { actions.playInContext(request.id,request.context) } }
            ?: { actions.togglePlaying() }
        MusicSongToolsPanel(track,library,playback,parity.state,actions,parity.actions,play,
            goAlbum = { nav.closePlayer(); nav.open(MusicRoute.Album,it) },
            goArtist = { nav.closePlayer(); nav.open(MusicRoute.Artist,it) },
            onDismiss = ::dismiss,onMessage = parity.onMessage,showPlay = playerTrackId == null,
            playerRows = if (playerTrackId == null) null else ({ PlayerRows(library,playback,nav,parity.onMessage) }))
    }
}

/** What the player can do besides acting on the song. */
@Composable
private fun PlayerRows(library: MusicLibraryUiState, playback: PlaybackState, nav: MusicNavigation, onMessage: (String) -> Unit) {
    AppListRow(stringResource(R.string.ui_parity_sleep_timer), leading = { AppSymbol(UiSymbol.Timer) },
        subtitle = if (playback.sleepTimer.on) stringResource(R.string.ui_parity_timer_active) else null,
        onClick = { nav.playerMore = false; nav.timerOpen = true })
    val unavailable = stringResource(R.string.ui_parity_output_unavailable)
    rememberMusicOutput { onMessage(unavailable) }?.let { output ->
        AppListRow(stringResource(R.string.ui_music_output), subtitle = output.name, leading = { AppSymbol(UiSymbol.Output) },
            onClick = { nav.playerMore = false; output.open() })
    }
    contextRoute(playback.context, library)?.let { (route, id) ->
        AppListRow(stringResource(R.string.ui_music_open_source), subtitle = playback.contextLabel, leading = { AppSymbol(UiSymbol.Playlists) },
            onClick = { nav.closePlayer(); nav.open(route, id) })
    }
}

@Composable
private fun MusicPermissionPage(onRequestPermission: () -> Unit, onAppSettings: () -> Unit, openExternalPlayer: (() -> Unit)? = null) {
    AppSurface(Modifier.fillMaxSize(), SurfaceTone.Page) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AppSymbol(UiSymbol.Songs, modifier = Modifier.size(56.dp))
                AppText(stringResource(R.string.ui_music_permission_title), Modifier.semantics { heading() }, TextRole.Display)
                AppText(stringResource(R.string.ui_music_permission_detail), role = TextRole.Body, tone = TextTone.Secondary)
                AppButton(stringResource(R.string.ui_music_permission_allow), onRequestPermission, Modifier.fillMaxWidth())
                AppButton(stringResource(R.string.ui_music_permission_settings), onAppSettings, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
                if (openExternalPlayer != null) AppButton(stringResource(R.string.ui_parity_open_external_player),openExternalPlayer,Modifier.fillMaxWidth(),kind = ButtonKind.Secondary)
            }
            AppMessageBar(stringResource(R.string.ui_music_close), Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp))
        }
    }
}

@Composable
private fun MusicFolderSetupPage(library: MusicLibraryUiState, actions: MusicActions) {
    AppScaffold(stringResource(R.string.ui_music_folders), emptyList(), 0, {}, showHeader = false) {
        if (library.setupStarted) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AppText(stringResource(R.string.ui_music_folders), role = TextRole.Display, modifier = Modifier.semantics { heading() })
                if (library.setupScanFailed) {
                    AppStatus(StatusKind.Error, stringResource(R.string.ui_music_scan_failed),
                        detail = stringResource(R.string.ui_music_scan_failed_detail),
                        action = LabeledAction(stringResource(R.string.ui_music_retry), actions::finishFolderSetup))
                    AppButton(stringResource(R.string.ui_music_change_folders), actions::cancelFolderSetup, kind = ButtonKind.Text)
                } else {
                    AppStatus(StatusKind.Loading, scanLabel(library.scan) ?: stringResource(R.string.ui_music_loading))
                }
            }
        } else {
            MusicFolderList(library, actions, setup = true)
        }
    }
}

@Composable
private fun scanLabel(scan: MusicScanUi): String? = when (scan) {
    MusicScanUi.Idle -> null
    is MusicScanUi.Tags -> stringResource(R.string.ui_music_scan_tags, scan.done, scan.total)
    is MusicScanUi.Artwork -> stringResource(R.string.ui_music_scan_artwork, scan.done, scan.total)
}

@Composable
internal fun MusicFolderList(library: MusicLibraryUiState, actions: MusicActions, setup: Boolean) {
    // The buttons stay above the dock, so the list ends there too.
    Column(Modifier.padding(bottom = LocalDockPadding.current).widthIn(max = 720.dp).fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("title") {
                AppText(stringResource(R.string.ui_music_folders), role = TextRole.Display, modifier = Modifier.semantics { heading() })
                AppText(stringResource(R.string.ui_music_folders_intro), Modifier.padding(top = 8.dp),
                    TextRole.Body, TextTone.Secondary)
            }
            if (!library.foldersLoaded) item("loading") {
                AppStatus(if (library.scanFailed) StatusKind.Error else StatusKind.Loading,
                    stringResource(if (library.scanFailed) R.string.ui_music_scan_failed else R.string.ui_music_loading),
                    action = if (library.scanFailed) LabeledAction(stringResource(R.string.ui_music_retry), actions::refresh) else null)
            }
            else if (library.folders.isEmpty()) item("empty") {
                AppStatus(StatusKind.Empty, stringResource(R.string.ui_music_folders_empty),
                    detail = stringResource(R.string.ui_music_folders_empty_detail),
                    action = LabeledAction(stringResource(R.string.ui_music_refresh), actions::refresh))
            } else itemsIndexed(library.folders, key = { _, folder -> folder.path }) { _, folder ->
                AppSurface(Modifier.fillMaxWidth()) {
                    val path = folder.path.trim('/')
                    val name = path.substringAfterLast('/')
                    val count = pluralStringResource(R.plurals.ui_music_track_count, folder.audioCount, folder.audioCount)
                    AppToggle(name.ifEmpty { folder.path }, folder.enabled, { actions.setFolderEnabled(folder.path, it) },
                        detail = if (name == path) count else stringResource(R.string.ui_music_two_parts, path, count))
                }
            }
        }
        if (library.foldersLoaded) Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val chosen = library.folders.filter { it.enabled }.sumOf { it.audioCount }
            // With no music on the phone at all, setup can still finish; more can be added later.
            val nothingChosen = setup && library.folders.isNotEmpty() && chosen == 0
            if (setup && library.folders.isNotEmpty()) AppText(if (nothingChosen) stringResource(R.string.ui_music_folders_choose_one)
                else pluralStringResource(R.plurals.ui_music_songs_chosen, chosen, chosen), role = TextRole.Supporting, tone = TextTone.Secondary)
            AppButton(stringResource(if (setup) R.string.ui_music_continue else R.string.ui_music_rescan),
                if (setup) actions::finishFolderSetup else actions::rescan, Modifier.fillMaxWidth(),
                enabled = library.scan == MusicScanUi.Idle && !nothingChosen)
            AppButton(stringResource(R.string.ui_music_refresh), actions::refresh, Modifier.fillMaxWidth(), kind = ButtonKind.Text,
                enabled = library.scan == MusicScanUi.Idle)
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
    val parity = LocalMusicParity.current
    val browseState = rememberSaveableStateHolder()
    val field = rememberTextFieldState()
    // The presenter debounces/cancels stale queries and uses Refrain's normalized
    // indexed search off the UI thread. Never scan the entire library on a keystroke.
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString().trim() }.collect { actions.setSearchQuery(it) }
    }
    val keyboard = LocalSoftwareKeyboardController.current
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
        title = stringResource(R.string.app_name),
        destinations = if (route == null || roomy && route in splitRoutes) tabs else emptyList(),
        selectedIndex = nav.tab.ordinal,
        onNavigate = { nav.selectTab(MusicTab.entries[it]) },
        accessory = { Column {
            AppMessageBar(stringResource(R.string.ui_music_close))
            if (current != null && playback.connected && route != MusicRoute.Recap) {
                val track = remember(library.tracks, current.id) { library.tracks.firstOrNull { it.id == current.id } }
                val levels = rememberSongLevels(playback, playbackPosition)
                AppArtworkTheme(track?.seedArgb?.let { Color(it) }) {
                    AppMiniPlayer(
                        title = current.title, subtitle = current.artist,
                        artwork = { MusicArtwork(track?.artworkPath ?: localArtworkPath(current.artworkUri), Modifier.fillMaxSize(), title = current.album ?: current.title) },
                        playing = playback.showPause, toggleLabel = stringResource(if (playback.showPause) R.string.ui_music_pause else R.string.ui_music_play),
                        openLabel = stringResource(R.string.ui_music_open_player, current.title),
                        onToggle = actions::togglePlaying, onOpen = { nav.playerOpen = true },
                        previous = LabeledAction(stringResource(R.string.ui_music_previous), actions::previous, playback.connected && playback.canPrevious),
                        next = LabeledAction(stringResource(R.string.ui_music_next), actions::next, playback.connected && playback.canNext),
                        progress = { mediaFraction(playbackPosition(), playback.durationMs) }, interactionKey = playback.interactionKey(),
                        levels = levels, time = { mediaTime(playbackPosition()) },
                    )
                }
            }
        } },
        edgeToEdge = true,
        search = if (route == null || roomy && route in splitRoutes) LabeledAction(stringResource(R.string.ui_music_search_hint), {
            if (nav.route != null) nav.selectTab(nav.tab)
            nav.requestSearch()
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
                    else if (!beside) MusicTabs(library, playback, actions, nav, browseState, field, searchState)
                }
            }
        }
    }
    if (parity == null) nav.trackMenu?.let { request ->
        val track = library.tracks.firstOrNull { it.id == request.id }
        if (track != null) MusicTrackMenu(track, request.id in library.likedIds, playback, actions, request.context) { nav.trackMenu = null }
    }
    AppPlayerSheet(
        open = nav.playerOpen && current != null,
        onClose = nav::closePlayer,
        onBack = nav::back,
        previewBack = !nav.lyricsOpen,
        onCovers = { covered = it },
    ) { sheet ->
        val track = remember(library.tracks, current?.id) { library.tracks.firstOrNull { it.id == current?.id } }
        Box(sheet.fillMaxSize()) {
            AppArtworkTheme(track?.seedArgb?.let { Color(it) }) {
                MusicPlayerPage(library, playback, actions, nav, playbackPosition)
                AppMessageBar(stringResource(R.string.ui_music_close), Modifier.align(Alignment.BottomCenter).safeDrawingPadding().widthIn(max = 560.dp))
                if (nav.playerOpen && nav.queueOpen && current?.isExternal == false) {
                    if (parity != null) MusicParityQueuePanel(playback,library,actions,parity.actions,parity.onMessage) { nav.queueOpen = false }
                    else MusicQueuePanel(playback,library,actions) { nav.queueOpen = false }
                }
            }
        }
    }
    }
}

/** The tabs under one search field. The field stays while they move. */
@Composable
private fun MusicTabs(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation,
    kept: SaveableStateHolder, field: TextFieldState, searchState: MusicSearchUiState) {
    val parity = LocalMusicParity.current
    val keyboard = LocalSoftwareKeyboardController.current
    AppPageTop(Modifier.fillMaxSize(), header = {
        Column {
            AppSearchBar(
                field, stringResource(R.string.ui_music_search_hint), stringResource(R.string.ui_music_back),
                stringResource(R.string.ui_music_clear), onSearch = { keyboard?.hide() },
                openRequest = nav.searchOpenRequest,
                resultCount = searchState.takeIf { it.query == field.text.toString().trim() && it.query.isNotEmpty() && !it.loading }?.count,
                actions = {
                    MusicIconButton(UiSymbol.Settings, stringResource(if (parity != null) R.string.ui_parity_settings else R.string.ui_music_settings)) {
                        nav.open(if (parity != null) MusicRoute.Settings else MusicRoute.Folders)
                    }
                },
            ) { close ->
                val resultKeyboard = LocalSoftwareKeyboardController.current
                Box(Modifier.fillMaxSize()) {
                    MusicSearchResults(searchState, library, playback, actions, nav, field.text.toString(), close, hideKeyboard = { resultKeyboard?.hide() })
                    AppMessageBar(stringResource(R.string.ui_music_close), Modifier.align(Alignment.BottomCenter).imePadding().navigationBarsPadding())
                }
            }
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
    val parity = LocalMusicParity.current
    val album = if (page.route == MusicRoute.Album) remember(library.albums, page.id) { library.albums.firstOrNull { it.id == page.id } } else null
    val list = rememberLazyListState()
    val pictured = page.route == MusicRoute.Album || page.route == MusicRoute.Artist
    val scrolled by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 24 } }
    AppArtworkTheme(album?.seedArgb?.takeIf { Modemade.decisions.coverColors }?.let { Color(it) }) {
        AppSurface(Modifier.fillMaxSize(), SurfaceTone.Page) {
            if (album != null) Box { PlatformMusicPageBackdrop(album.largeArtworkPath ?: album.artworkPath) {
                if (list.firstVisibleItemIndex > 0) null else list.firstVisibleItemScrollOffset
            } }
            AppPageTop(Modifier.fillMaxSize(), fade = !pictured || scrolled, header = {
                Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Modemade.tokens.spacing.page).padding(top = 4.dp, bottom = 8.dp), Arrangement.SpaceBetween) {
                        AppIconButton(UiSymbol.Back, stringResource(R.string.ui_music_back), { nav.closeDetail() }, filled = true)
                        val more = if (parity == null) null else when (page.route) {
                            MusicRoute.Album -> album?.let { albumGroup(it, library, actions, parity.actions, nav) }
                            MusicRoute.Artist -> library.artists.firstOrNull { it.id == page.id }?.let { artistGroup(it, library, actions, parity.actions) }
                            else -> null
                        }
                        if (more != null) AppIconButton(UiSymbol.More, stringResource(R.string.ui_parity_more_options), { nav.groupMenu = more }, filled = true)
                    }
                    MusicProblems(library, playback, actions)
                }
            }) { MusicDetail(page, list, library, playback, actions, nav) }
        }
    }
}

/** What isn't going well, in words, with what to do about it. */
@Composable
private fun MusicProblems(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Modemade.tokens.spacing.page + Modemade.tokens.spacing.textInset)) {
        scanLabel(library.scan)?.let { AppText(it, Modifier.padding(vertical = 6.dp), TextRole.Caption, TextTone.Secondary) }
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
    val parity = LocalMusicParity.current
    if (tab == MusicTab.Library && parity != null) {
        MusicCollectionsScreen(parity.state,parity.actions,
            openPlaylist = { nav.open(MusicRoute.Playlist,it) },
            openGenres = { nav.open(MusicRoute.Genres) },
            openFolder = { nav.open(MusicRoute.Folder,path = it) },
            openStats = { nav.open(MusicRoute.Stats) },openSettings = { nav.open(MusicRoute.Settings) },
            onMessage = parity.onMessage)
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
        MusicTab.Library -> emptyList()
    }.map { stringResource(it) }
    val selectedSort = when (tab) {
        MusicTab.Artists -> library.artistSort.ordinal
        MusicTab.Albums -> library.albumSort.ordinal
        MusicTab.Songs -> library.songSort.ordinal
        MusicTab.Library -> -1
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
    val heading: @Composable (String, Int, String) -> Unit = { title, number, count ->
        PlatformMusicHeading(title, count, number, LabeledAction(stringResource(R.string.ui_music_shuffle), actions::shuffleAll, playback.connected && tracks.isNotEmpty()),
            MusicSortMenu(labels, selectedSort, onSort, sortLine.orEmpty(), if (tab == MusicTab.Albums) library.albumsAsGrid else null, actions::albumsAsGrid))
    }
    if (tracks.isEmpty()) return MusicEmptyLibrary(tab, library, actions) { nav.open(MusicRoute.Folders) }
    val fastScroll = stringResource(R.string.ui_parity_fast_scroll)
    val page = Modemade.tokens.spacing.page
    when (tab) {
        MusicTab.Artists -> {
            val list = rememberLazyListState()
            AppFastScroll(fastScroll, remember(artists, library.artistSort) { artists.map { artistScrollSection(it.name, library.artistSort) } },
                { (list.firstVisibleItemIndex - 1).coerceAtLeast(0) }, { list.scrollToItem(it + 1) }) {
                LazyColumn(state = list, contentPadding = musicPagePadding()) {
                    item("header") { heading(stringResource(R.string.ui_music_artists), artists.size,
                        pluralStringResource(R.plurals.ui_music_artist_count, artists.size, artists.size)) }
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
                AppFastScroll(fastScroll, sections, { (grid.firstVisibleItemIndex - lead).coerceAtLeast(0) }, { grid.scrollToItem(it + lead) }) {
                    LazyVerticalGrid(GridCells.Fixed(covers.columnsIn(maxWidth, LocalDensity.current.fontScale)), state = grid, contentPadding = musicPagePadding(side = covers.edge),
                        horizontalArrangement = Arrangement.spacedBy(covers.gap), verticalArrangement = Arrangement.spacedBy(covers.rowGap)) {
                        if (recent.isNotEmpty()) item("recent", { GridItemSpan(maxLineSpan) }) { AppCoverStrip(recent, Modifier.bleed(covers.edge)) }
                        item("header", { GridItemSpan(maxLineSpan) }) { Box(Modifier.bleed(covers.edge).padding(horizontal = page)) { heading(stringResource(R.string.ui_music_albums), albums.size, count) } }
                        items(albums, key = { it.id }) { album -> MusicAlbumTile(album, album.artist, library, actions, nav) { nav.pick(MusicRoute.Album, album.id) } }
                    }
                }
            } else {
                val list = rememberLazyListState()
                AppFastScroll(fastScroll, sections, { (list.firstVisibleItemIndex - lead).coerceAtLeast(0) }, { list.scrollToItem(it + lead) }) {
                    MusicSwipeList(state = list, contentPadding = musicPagePadding()) {
                        if (recent.isNotEmpty()) item("recent") { AppCoverStrip(recent, Modifier.bleed(page).padding(bottom = 16.dp)) }
                        item("header") { heading(stringResource(R.string.ui_music_albums), albums.size, count) }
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
            val list=rememberLazyListState()
            val indexed = remember(groups) {
                buildList { var index=1; groups.forEach { (label,rows) ->
                    if(label.isNotBlank()) index++
                    rows.forEach { row -> add(index++ to songScrollSection(row,library.songSort)) }
                } }
            }
            AppFastScroll(fastScroll, remember(indexed) { indexed.map { it.second } },{ (indexed.binarySearchBy(list.firstVisibleItemIndex) { it.first }.let { if(it>=0)it else -it-2 }).coerceAtLeast(0) },{ list.scrollToItem(indexed[it].first) }) {
            MusicSwipeList(state=list,contentPadding = musicPagePadding()) {
                item("header") { heading(stringResource(R.string.ui_music_songs), tracks.size,
                    pluralStringResource(R.plurals.ui_music_track_count, tracks.size, tracks.size)) }
                groups.forEachIndexed { index, (label, rows) ->
                    if (label.isNotBlank()) item("section-$index") { PlatformMusicSection(label) }
                    trackRows(rows, library, playback, actions, nav)
                }
            } }
        }
        MusicTab.Library -> MusicSwipeList(contentPadding = musicPagePadding()) {
            item("header") { PlatformMusicHeading(stringResource(R.string.ui_music_library), null) }
            item("collections") {
                AppListGroup {
                    AppListRow(stringResource(R.string.ui_music_liked_tracks),
                        subtitle = pluralStringResource(R.plurals.ui_music_track_count, library.likedTracks.size, library.likedTracks.size),
                        leading = { AppSymbol(UiSymbol.LikeFilled) }, trailing = { AppSymbol(UiSymbol.ChevronRight) },
                        groupPosition = GroupPosition(0,2), onClick = { nav.open(MusicRoute.Liked) })
                    AppListRow(stringResource(R.string.ui_music_folders), leading = { AppSymbol(UiSymbol.Folder) },
                        trailing = { AppSymbol(UiSymbol.ChevronRight) }, groupPosition = GroupPosition(1,2),
                        onClick = { nav.open(MusicRoute.Folders) })
                }
            }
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
    LazyColumn(contentPadding = musicPagePadding()) {
        item {
            if (library.loading || library.scan != MusicScanUi.Idle)
                AppStatus(StatusKind.Loading, scanLabel(library.scan) ?: stringResource(R.string.ui_music_loading))
            else if (library.scanFailed)
                AppStatus(StatusKind.Error, stringResource(R.string.ui_music_scan_failed), action = LabeledAction(stringResource(R.string.ui_music_retry), actions::rescan))
            else PlatformMusicEmpty(name, stringResource(R.string.ui_music_empty_title), stringResource(R.string.ui_music_empty_detail_library),
                LabeledAction(stringResource(R.string.ui_music_empty_action), chooseFolder))
        }
    }
}

internal fun albumCoverKey(id: Long) = "album-$id"

@Composable
private fun MusicAlbumTile(album: MusicAlbumUi, detail: String, library: MusicLibraryUiState, actions: MusicActions, nav: MusicNavigation, open: () -> Unit) {
    val parity = LocalMusicParity.current
    AppMediaTile(album.title, subtitle = detail, onClick = open, titles = Modemade.decisions.coverGrid.titles,
        artwork = { MusicArtwork(album.artworkPath, Modifier.fillMaxSize().pageCover(albumCoverKey(album.id), Modemade.tokens.shapes.artwork), title = album.title) },
        onLongClick = if (parity != null) ({ nav.groupMenu = albumGroup(album, library, actions, parity.actions, nav) }) else null)
}

private fun LazyListScope.artistRows(artists: List<MusicArtistUi>, nav: MusicNavigation,library: MusicLibraryUiState,actions: MusicActions) {
    itemsIndexed(artists, key = { _, a -> "artist-${a.id}" }) { i, artist ->
        val parity = LocalMusicParity.current
        AppListRow(artist.name,
            subtitle = stringResource(R.string.ui_music_two_parts,
                pluralStringResource(R.plurals.ui_music_album_count, artist.albumCount, artist.albumCount),
                pluralStringResource(R.plurals.ui_music_track_count, artist.trackCount, artist.trackCount)),
            artwork = { MusicArtwork(artist.artworkPath, Modifier.fillMaxSize(), UiSymbol.Artists, artist.name) }, artworkShape = ArtworkShape.Circle,
            groupPosition = GroupPosition(i, artists.size), onClick = { nav.pick(MusicRoute.Artist, artist.id) },
            onLongClick = if (parity != null) ({ nav.groupMenu = artistGroup(artist,library,actions,parity.actions) }) else null)
        MusicRowGap(i, artists.size)
    }
}

private fun LazyListScope.albumRows(albums: List<MusicAlbumUi>, nav: MusicNavigation,library: MusicLibraryUiState,actions: MusicActions,extraRow:Boolean=false,
    open: (Long) -> Unit = { nav.open(MusicRoute.Album, it) }) {
    itemsIndexed(albums, key = { _, a -> "album-${a.id}" }) { i, album ->
        val parity = LocalMusicParity.current
        AppListRow(album.title, subtitle = album.artist, artwork = { MusicArtwork(album.artworkPath, Modifier.fillMaxSize().pageCover(albumCoverKey(album.id), Modemade.tokens.shapes.artwork), title = album.title) },
            groupPosition = GroupPosition(i, albums.size + if(extraRow)1 else 0), onClick = { open(album.id) },
            onLongClick = if (parity != null) ({ nav.groupMenu = albumGroup(album,library,actions,parity.actions,nav) }) else null)
        MusicRowGap(i, albums.size + if(extraRow)1 else 0)
    }
}

private fun LazyListScope.trackRows(tracks: List<MusicTrackUi>, library: MusicLibraryUiState, playback: PlaybackState,
    actions: MusicActions, nav: MusicNavigation, context: MusicTrackContext = MusicTrackContext.AllSongs, albumArtist: String? = null) {
    val albumContext = context as? MusicTrackContext.Album
    itemsIndexed(tracks, key = { _, t -> "track-${t.id}" }) { i, track ->
        val current = playback.current?.id == track.id
        val liked = track.id in library.likedIds
        val status = if (current) stringResource(if (playback.buffering) R.string.ui_music_buffering else if (playback.playing) R.string.ui_music_playing else R.string.ui_music_paused) else null
        val state = listOfNotNull(status, if (liked) stringResource(R.string.ui_music_liked) else null).joinToString(", ").ifBlank { null }
        AppListRow(track.title, subtitle = if (albumContext != null) track.artist.takeUnless { it.isBlank() || it == albumArtist } else stringResource(R.string.ui_music_two_parts, track.artist, track.album),
            leading = if (albumContext != null) { {
                Box(Modifier.widthIn(min = 24.dp), contentAlignment = Alignment.Center) { AppRowNumber(track.trackNo ?: (i + 1), current, current && playback.playing) }
            } } else null,
            artwork = if (albumContext == null) { { MusicArtwork(track.artworkPath, Modifier.fillMaxSize(), title = track.album) } } else null,
            artworkSize = 48.dp, current = current, playing = current && playback.playing, liked = liked,
            stateDescription = state, trailingText = if (track.durationMs > 0L) mediaTime(track.durationMs) else null,
            groupPosition = GroupPosition(i, tracks.size), interactionKey = track.id,
            onClick = if (playback.connected) ({ actions.playInContext(track.id, context) }) else null,
            onLongClick = { nav.trackMenu = MusicTrackMenuRequest(track.id, context) },
            swipeStart = LabeledAction(stringResource(if (liked) R.string.ui_music_unlike else R.string.ui_music_like), { actions.setLiked(track.id, !liked) },
                icon = { AppSymbol(if (liked) UiSymbol.Like else UiSymbol.LikeFilled) }),
            swipeEnd = if (playback.connected && !playback.externalPlaying) LabeledAction(stringResource(R.string.ui_music_queue_add),
                { actions.enqueue(track.id, false) }, icon = { AppSymbol(UiSymbol.Queue) }) else null,
        )
        MusicRowGap(i, tracks.size)
    }
}

@Composable
private fun MusicDetail(page: MusicPage, list: LazyListState, library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation) {
    val parity = LocalMusicParity.current
    val moreTrack: (MusicTrackUi, ()->Unit)->Unit = { track,play -> nav.parityTrackMenu = ParityTrackMenuRequest(track.id,play) }
    when (page.route) {
        MusicRoute.Playlist -> if (parity != null) MusicPlaylistDetailScreen(page.id,parity.state,library,playback,actions,parity.actions,
            onDeleted = nav::closeDetail,onMessage = parity.onMessage,onMoreTrack = moreTrack)
        MusicRoute.Genres -> if (parity != null) MusicGenresScreen(parity.state.collections) { nav.open(MusicRoute.Genre,it) }
        MusicRoute.Genre -> if (parity != null) MusicGenreDetailScreen(page.id,parity.state.genre,library,playback,actions,parity.actions,moreTrack)
        MusicRoute.Folder -> if (parity != null) MusicFolderDetailScreen(page.path,parity.state.folder,library,playback,actions,parity.actions,
            openFolder = { nav.open(MusicRoute.Folder,path = it) },onMoreTrack = moreTrack)
        MusicRoute.Stats -> if (parity != null) MusicStatisticsScreen(parity.routeStatistics(),library,playback,actions,parity.actions,
            openAlbum = { nav.open(MusicRoute.Album,it) },openArtist = { nav.open(MusicRoute.Artist,it) },
            openRecap = { nav.open(MusicRoute.Recap,it.toLong()) })
        MusicRoute.Recap -> if (parity != null) MusicRecapScreen(parity.routeStatistics(),page.id.toInt(),library,playback,actions,parity.actions,parity.onMessage,openAlbum={nav.open(MusicRoute.Album,it)},openArtist={nav.open(MusicRoute.Artist,it)},close={ nav.closeDetail() })
        MusicRoute.Settings -> if (parity != null) MusicSettingsScreen(parity.state,playback,parity.actions,actions,
            openFolders = { nav.open(MusicRoute.Folders) },openNotices = { nav.open(MusicRoute.Notices) },onMessage = parity.onMessage)
        MusicRoute.Notices -> LazyColumn(Modifier.fillMaxSize(),contentPadding = musicPagePadding(16.dp, 16.dp)) {
            item("title") { PlatformMusicHeading(stringResource(R.string.ui_parity_licenses),null) }
            item("licenses") { MusicNoticesContent() }
        }
        MusicRoute.ArtistLiked -> if (parity != null) {
            val artistId = page.id
            val artist = library.artists.firstOrNull { it.id == artistId }
            val rows by remember(parity.actions,artistId) { parity.actions.artistLikedTracks(artistId) }.collectAsStateWithLifecycle(initialValue = emptyList())
            CollectionDetail(stringResource(R.string.ui_parity_artist_liked,artist?.name.orEmpty()),rows,library,playback,actions,
                playAll = { parity.actions.playArtistLiked(artistId,it) },queueAll = { parity.actions.enqueueArtistLiked(artistId) },
                playTrack = { parity.actions.playArtistLikedTrack(artistId,it.id) },onMoreTrack = moreTrack)
        }
        MusicRoute.Folders -> MusicFolderList(library, actions, false)
        MusicRoute.Album -> {
            val album = remember(library.albums, page.id) { library.albums.firstOrNull { it.id == page.id } }
            val tracks = library.albumTracks[page.id].orEmpty()
            if (album == null) AppStatus(StatusKind.Empty, stringResource(R.string.ui_music_empty_detail))
            else MusicSwipeList(Modifier.fillMaxSize(), list, contentPadding = musicPagePadding()) {
                item("album-hero") {
                    PlatformMusicDetailHero(MusicHero(album.title, album.artist, album.largeArtworkPath ?: album.artworkPath, tracks.size, album.durationMs,
                        year = album.year, quality = albumQuality(tracks), coverKey = albumCoverKey(album.id), onByline = { nav.open(MusicRoute.Artist, album.artistId) }),
                        LabeledAction(stringResource(R.string.ui_music_play), { actions.playAlbum(album.id) }, playback.connected && tracks.isNotEmpty(), { AppSymbol(UiSymbol.Play) }),
                        LabeledAction(stringResource(R.string.ui_music_shuffle), { actions.playAlbum(album.id, true) }, playback.connected && tracks.isNotEmpty(), { AppSymbol(UiSymbol.Shuffle) }))
                }
                val discs = tracks.groupBy { it.discNo ?: 1 }
                discs.forEach { (disc,rows) ->
                    if(discs.size>1) item("disc-$disc") { PlatformMusicSection(stringResource(R.string.ui_parity_disc,disc)) }
                    trackRows(rows, library, playback, actions, nav, MusicTrackContext.Album(album.id), album.artist)
                }
                item("album-foot") { PlatformMusicListFoot(tracks.size, album.durationMs) }
            }
        }
        MusicRoute.Artist -> {
            val artist = remember(library.artists, page.id) { library.artists.firstOrNull { it.id == page.id } }
            val tracks = library.artistTracks[page.id].orEmpty()
            val albums = remember(library.albums,page.id) {
                library.albums.filter { it.artistId==page.id }.orderedArtistAlbums(ArtistAlbumOrder.Newest)
            }
            val liked = if(parity!=null) {
                val likedFlow=remember(parity.actions,page.id) { parity.actions.artistLikedTracks(page.id) }
                likedFlow.collectAsStateWithLifecycle(initialValue=emptyList()).value
            } else emptyList()
            if (artist == null) AppStatus(StatusKind.Empty, stringResource(R.string.ui_music_empty_detail))
            else MusicSwipeList(Modifier.fillMaxSize(), list, contentPadding = musicPagePadding()) {
                item("artist-hero") {
                    PlatformMusicDetailHero(MusicHero(artist.name, pluralStringResource(R.plurals.ui_music_album_count, albums.size, albums.size),
                        artist.artworkPath, tracks.size, tracks.sumOf { it.durationMs }, artist = true),
                        LabeledAction(stringResource(R.string.ui_music_play), { actions.playArtist(artist.id) }, playback.connected && tracks.isNotEmpty(), { AppSymbol(UiSymbol.Play) }),
                        LabeledAction(stringResource(R.string.ui_music_shuffle), { actions.playArtist(artist.id, true) }, playback.connected && tracks.isNotEmpty(), { AppSymbol(UiSymbol.Shuffle) }))
                }
                if (parity != null && liked.isNotEmpty()) {
                    val preview=liked.take(3)
                    val seeAll=liked.size>3
                    val count=preview.size+if(seeAll)1 else 0
                    item("liked-title") { PlatformMusicSection(stringResource(R.string.ui_music_liked_tracks)) }
                    itemsIndexed(preview,key={_,track->"artist-liked-${track.id}"}) { i,track ->
                        val play={parity.actions.playArtistLikedTrack(artist.id,track.id)}
                        CollectionTrackRow(track,library,playback,actions,i,count,play,{moreTrack(track,play)},"artist-liked-${track.id}")
                        MusicRowGap(i,count)
                    }
                    if(seeAll) item("liked-all") {
                        AppListRow(stringResource(R.string.ui_parity_artist_liked,artist.name),
                            subtitle=pluralStringResource(R.plurals.ui_music_track_count,liked.size,liked.size),
                            groupPosition=GroupPosition(count-1,count),trailing={AppSymbol(UiSymbol.ChevronRight)},
                            onClick={nav.open(MusicRoute.ArtistLiked,artist.id)})
                    }
                }
                if (albums.isNotEmpty()) {
                    item("albums-heading") { PlatformMusicSection(stringResource(R.string.ui_music_albums)) }
                    albumRows(albums.take(4),nav,library,actions,extraRow=albums.size>4)
                    if(albums.size>4) item("albums-all") {
                        AppListRow(stringResource(R.string.ui_parity_all_albums),subtitle=pluralStringResource(R.plurals.ui_music_album_count,albums.size,albums.size),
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
                        val labels = listOf(R.string.ui_parity_newest, R.string.ui_parity_oldest, R.string.ui_music_sort_title).map { stringResource(it) }
                        Box(Modifier.bleed(covers.edge).padding(horizontal = Modemade.tokens.spacing.page)) {
                            PlatformMusicHeading(artist?.name ?: stringResource(R.string.ui_music_albums), pluralStringResource(R.plurals.ui_music_album_count, albums.size, albums.size),
                                albums.size, sort = MusicSortMenu(labels, order.ordinal, { order = ArtistAlbumOrder.entries[it] }, labels[order.ordinal]))
                        }
                    }
                    items(albums, key = { it.id }) { album -> MusicAlbumTile(album, album.year?.toString() ?: album.artist, library, actions, nav) { nav.open(MusicRoute.Album, album.id) } }
                }
            }
        }
        MusicRoute.Liked -> {
            val rows = library.likedTracks
            MusicSwipeList(Modifier.fillMaxSize(), contentPadding = musicPagePadding()) {
                item("liked-header") { PlatformMusicHeading(stringResource(R.string.ui_music_liked_tracks),
                    pluralStringResource(R.plurals.ui_music_track_count, rows.size, rows.size)) }
                trackRows(rows, library, playback, actions, nav, MusicTrackContext.Liked)
                if (rows.isEmpty()) item("empty") { AppStatus(StatusKind.Empty, stringResource(R.string.ui_music_empty_liked)) }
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


internal fun albumGroup(album: MusicAlbumUi,library: MusicLibraryUiState,basic: MusicActions,actions: MusicParityActions,nav:MusicNavigation) =
    MusicGroupTarget(album.title,library.albumTracks[album.id].orEmpty().map { it.id },
        { shuffle -> basic.playAlbum(album.id,shuffle) },{ next -> actions.enqueueAlbum(album.id,next) },
        openArtist=if(library.artists.any{it.id==album.artistId}) ({nav.open(MusicRoute.Artist,album.artistId)}) else null)
internal fun artistGroup(artist: MusicArtistUi,library: MusicLibraryUiState,basic: MusicActions,actions: MusicParityActions) =
    MusicGroupTarget(artist.name,library.artistTracks[artist.id].orEmpty().map { it.id },
        { shuffle -> basic.playArtist(artist.id,shuffle) },{ next -> actions.enqueueArtist(artist.id,next) })
