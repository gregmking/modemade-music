package com.gregmking.modemade.music.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.LocalPageTop
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole

/** The bar over a page. It takes over the page's name once the name has scrolled under it. */
internal class MusicPageBar {
    var title by mutableStateOf("")
    var passed by mutableStateOf(false)
    /** Opens what else can be done with the page, where the page leaves that to the bar. */
    var more by mutableStateOf<(() -> Unit)?>(null)

    /** The page's own heading is what a screen reader finds, so this one is only seen. */
    @Composable
    fun Title(modifier: Modifier) {
        val shown = animateFloatAsState(if (passed) 1f else 0f, Modemade.tokens.motion.fadeSpec, label = "bar-title")
        AppText(title, modifier.graphicsLayer { alpha = shown.value }.clearAndSetSemantics {}, TextRole.Title, maxLines = 1)
    }
}

internal val LocalMusicPageBar = staticCompositionLocalOf<MusicPageBar?> { null }

/** Marks the heading that the bar repeats. */
@Composable
internal fun Modifier.namesPage(title: String): Modifier {
    val bar = LocalMusicPageBar.current ?: return this
    val under = with(LocalDensity.current) { LocalPageTop.current.toPx() }
    SideEffect { bar.title = title }
    DisposableEffect(bar) {
        bar.passed = false
        // A list lets go of its first item once that's out of sight.
        onDispose { bar.passed = true }
    }
    return onGloballyPositioned { bar.passed = it.positionInRoot().y + it.size.height < under }
}
