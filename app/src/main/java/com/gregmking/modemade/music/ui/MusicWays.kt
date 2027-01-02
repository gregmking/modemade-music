package com.gregmking.modemade.music.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol

/** What a skin of this app does in its own way where the layout stays the same. Each has one, as [PlatformWays]. */
internal class MusicWays(
    /** A list of songs says how long each is. An album's always does. */
    val lengthsInLists: Boolean = true,
    /** Songs in the order of the alphabet have a heading for each letter. */
    val letterHeadings: Boolean = true,
    /** The covers of artists, albums and playlists in a list. */
    val rowCover: Dp = 56.dp,
    /** A setting that opens a page has a sign for it at its end. */
    val leadsOn: Boolean = true,
    /** Whether a setting has an icon before its name. */
    val settingIcons: Boolean = false,
    /** The theme has a heading over it in the settings. */
    val themeHeading: Boolean = true,
    /** The mini player has a button for what plays next. */
    val queueInMini: Boolean = false,
    /** What else can be done with a playlist opens from the bar over it, and not from a button in the page. */
    val moreInBar: Boolean = false,
    /** The rest of a list opens with a button, where its rows stand on the page and not in a card. */
    val moreIsButton: Boolean = false,
)

/** What stands at the end of a setting that opens a page. */
internal val leadsOn: UiSlot? = if (PlatformWays.leadsOn) ({ AppSymbol(UiSymbol.ChevronRight) }) else null
