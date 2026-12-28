package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.gregmking.modemade.design.api.AppSurface
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.SurfaceTone
import com.gregmking.modemade.design.api.UiSymbol
import java.io.File

/** Local cache file only; never turn media metadata into a network image request. */
@Composable
internal fun MusicArtwork(path: String?, modifier: Modifier = Modifier, symbol: UiSymbol = UiSymbol.Albums) {
    val context = LocalContext.current
    val request = remember(path, context) {
        path?.takeIf { it.isNotBlank() }?.let {
            ImageRequest.Builder(context).data(File(it)).build()
        }
    }
    val placeholder: @Composable () -> Unit = {
        AppSurface(Modifier.fillMaxSize(), SurfaceTone.Raised) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AppSymbol(symbol, modifier = Modifier.size(32.dp))
            }
        }
    }
    Box(modifier) {
        placeholder()
        if (request != null) AsyncImage(
            model = request,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}
