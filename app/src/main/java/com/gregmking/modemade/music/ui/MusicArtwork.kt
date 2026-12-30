package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.gregmking.modemade.design.api.AppMadeUpCover
import com.gregmking.modemade.design.api.AppSurface
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.SurfaceTone
import com.gregmking.modemade.design.api.UiSymbol
import java.io.File

/**
 * Local cache file only; never turn media metadata into a network image request. With no picture, a cover
 * is made up from [title], always the same for the same title; without a title it's [symbol].
 */
@Composable
internal fun MusicArtwork(path: String?, modifier: Modifier = Modifier, symbol: UiSymbol = UiSymbol.Albums, title: String? = null) {
    val context = LocalContext.current
    val request = remember(path, context) {
        path?.takeIf { it.isNotBlank() }?.let {
            // A cover read from the file fades in; one still in memory is there at once.
            ImageRequest.Builder(context).data(File(it)).crossfade(180).build()
        }
    }
    var missing by remember(request) { mutableStateOf(request == null) }
    Box(modifier) {
        when {
            missing && !title.isNullOrBlank() -> AppMadeUpCover(title, Modifier.fillMaxSize())
            else -> AppSurface(Modifier.fillMaxSize(), SurfaceTone.Raised) {
                if (missing) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AppSymbol(symbol, modifier = Modifier.size(32.dp)) }
            }
        }
        if (request != null) AsyncImage(
            model = request,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            onError = { missing = true },
        )
    }
}
