package com.gregmking.modemade.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { FoundationScreen() }
    }
}

// Intentionally neutral; replace with the shared design system once its contracts exist.
@Composable
private fun FoundationScreen() {
    val dark = isSystemInDarkTheme()
    val background = if (dark) Color(0xFF121212) else Color.White
    val foreground = if (dark) Color.White else Color.Black

    Box(Modifier.fillMaxSize().background(background).safeDrawingPadding()) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BasicText(
                text = stringResource(R.string.foundation_title),
                style = TextStyle(color = foreground, fontSize = 28.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier.semantics { heading() },
            )
            BasicText(
                text = stringResource(R.string.foundation_variant),
                style = TextStyle(color = foreground, fontSize = 18.sp),
            )
            BasicText(
                text = stringResource(R.string.foundation_description),
                style = TextStyle(color = foreground, fontSize = 16.sp),
            )
        }
    }
}
