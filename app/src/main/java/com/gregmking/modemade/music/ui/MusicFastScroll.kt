package com.gregmking.modemade.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Large libraries have a distinct accessible, draggable index; actual lists retain their scroll state. */
@Composable
internal fun MusicFastScroll(labels: List<String>, current: ()->Int, scroll: suspend (Int)->Unit, content: @Composable ()->Unit) {
    if(labels.size<40){content();return}
    val scope=rememberCoroutineScope()
    val latestScroll by rememberUpdatedState(scroll)
    val latestLabels by rememberUpdatedState(labels)
    var dragging by remember { mutableStateOf<Int?>(null) }
    val colors=Modemade.tokens.colors
    val index=(dragging ?: current()).coerceIn(0,labels.lastIndex)
    val section=labels[index].firstOrNull()?.uppercase() ?: "#"
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxHeight()){content()}
        BoxWithConstraints(Modifier.width(48.dp).fillMaxHeight().padding(vertical=12.dp),contentAlignment=Alignment.TopCenter) {
            val thumbHeight=48.dp
            val offset=(maxHeight-thumbHeight).coerceAtLeast(0.dp)*(index.toFloat()/labels.lastIndex)
            val label=stringResource(R.string.ui_parity_fast_scroll)
            Box(Modifier.fillMaxSize().semantics {
                contentDescription=label
                stateDescription=labels[index]
                progressBarRangeInfo=ProgressBarRangeInfo(index.toFloat(),0f..labels.lastIndex.toFloat(),labels.size-2)
                setProgress { value -> scope.launch { latestScroll(value.roundToInt().coerceIn(0,latestLabels.lastIndex)) };true }
            }.pointerInput(labels.size) {
                awaitEachGesture {
                    val down=awaitFirstDown();down.consume()
                    fun target(y:Float)=(y/size.height.coerceAtLeast(1)*latestLabels.lastIndex).roundToInt().coerceIn(0,latestLabels.lastIndex)
                    var job: kotlinx.coroutines.Job? = null
                    fun jump(y:Float){ val next=target(y); if(dragging!=next){dragging=next;job?.cancel();job=scope.launch{latestScroll(next)}} }
                    jump(down.position.y)
                    try { var pressed=true; while(pressed) { val event=awaitPointerEvent(); val change=event.changes.firstOrNull{it.id==down.id} ?: break
                        jump(change.position.y);change.consume();pressed=change.pressed
                    } } finally { dragging=null }
                }
            })
            Box(Modifier.offset(y=offset).width(40.dp).height(thumbHeight).clip(RoundedCornerShape(20.dp)).background(colors.raised),
                contentAlignment=Alignment.Center){AppText(section,role=TextRole.Caption,tone=TextTone.Secondary,maxLines=1)}
        }
    }
}
