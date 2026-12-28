package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppRowStack

/** A list whose rows can be swiped, so that a skin can have their neighbours respond. */
@Composable
internal fun MusicSwipeList(modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp), verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: LazyListScope.() -> Unit) = AppRowStack {
    LazyColumn(modifier, state, contentPadding, verticalArrangement = verticalArrangement, content = content)
}
