package com.tahiedit.app.ui.editor

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.tahiedit.app.model.AudioKind
import com.tahiedit.app.model.Clip
import com.tahiedit.app.model.Project
import com.tahiedit.app.model.TransitionType
import com.tahiedit.app.ui.components.formatTime
import com.tahiedit.app.ui.theme.LocalEditorColors
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Assigns overlapping items to stacked lanes. */
private fun <T> lanes(items: List<T>, start: (T) -> Long, end: (T) -> Long): List<Pair<T, Int>> {
    val laneEnds = ArrayList<Long>()
    return items.sortedBy(start).map { item ->
        var lane = laneEnds.indexOfFirst { it <= start(item) }
        if (lane < 0) { laneEnds.add(end(item)); lane = laneEnds.lastIndex } else laneEnds[lane] = end(item)
        item to lane
    }
}

@Composable
fun Timeline(
    vm: EditorViewModel,
    project: Project,
    modifier: Modifier = Modifier,
    onAddMedia: () -> Unit,
    onOpenTransition: (String) -> Unit,
) {
    val colors = LocalEditorColors.current
    val density = LocalDensity.current
    val position by vm.preview.position.collectAsState()
    val selection by vm.selection.collectAsState()
    var pxPerSec by remember { mutableFloatStateOf(with(density) { 64.dp.toPx() }) }
    val pxPerMs = pxPerSec / 1000f
    val scroll = rememberScrollState()
    val userScroll = remember { mutableStateOf(false) }
    val total = project.durationMs

    LaunchedEffect(scroll) {
        scroll.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) {
                userScroll.value = true
                vm.preview.setScrubbing(true)
            }
        }
    }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.isScrollInProgress }.collect { inProgress ->
            if (!inProgress && userScroll.value) {
                userScroll.value = false
                vm.preview.setScrubbing(false)
            }
        }
    }
    val pxPerMsState by rememberUpdatedState(pxPerMs)
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.value }.collect { v -> if (userScroll.value) vm.preview.seekTo((v / pxPerMsState).toLong()) }
    }
    LaunchedEffect(position, pxPerMs, total) {
        if (!userScroll.value) scroll.scrollTo((position * pxPerMs).roundToInt())
    }

    BoxWithConstraints(
        modifier.background(colors.canvas)
            .pointerInput(Unit) {
                // Two-finger pinch zooms the timeline.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            val z = event.calculateZoom()
                            if (z != 1f) {
                                pxPerSec = (pxPerSec * z).coerceIn(with(density) { 6.dp.toPx() }, with(density) { 600.dp.toPx() })
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        val halfPx = constraints.maxWidth / 2f
        val contentPx = total * pxPerMs + halfPx * 2 + with(density) { 64.dp.toPx() }
        val contentDp = with(density) { contentPx.toDp() }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.horizontalScroll(scroll).width(contentDp)) {
                Ruler(total, pxPerMs, halfPx, project.timelineBeats())
                Spacer(Modifier.height(4.dp))
                VideoTrack(vm, project, selection, pxPerMs, halfPx, onAddMedia, onOpenTransition)
                Spacer(Modifier.height(6.dp))
                // Texts
                val textLanes = lanes(project.texts, { it.startMs }, { it.endMs })
                val textLaneCount = (textLanes.maxOfOrNull { it.second } ?: -1) + 1
                for (lane in 0 until textLaneCount) {
                    Box(Modifier.height(30.dp).fillMaxWidth()) {
                        textLanes.filter { it.second == lane }.forEach { (t, _) ->
                            key(t.id) {
                                OverlayBlock(
                                    vm, Selection.TextSel(t.id), selection, t.startMs, t.endMs, pxPerMs, halfPx,
                                    if (t.isSubtitle) colors.text.copy(alpha = 0.75f) else colors.text,
                                    (if (t.isSubtitle) "💬 " else "T  ") + t.text.replace('\n', ' '),
                                    keyframes = t.keyframes.map { it.timeMs },
                                )
                            }
                        }
                    }
                }
                val stickerLanes = lanes(project.stickers, { it.startMs }, { it.endMs })
                val stickerLaneCount = (stickerLanes.maxOfOrNull { it.second } ?: -1) + 1
                for (lane in 0 until stickerLaneCount) {
                    Box(Modifier.height(30.dp).fillMaxWidth()) {
                        stickerLanes.filter { it.second == lane }.forEach { (s, _) ->
                            key(s.id) {
                                OverlayBlock(
                                    vm, Selection.StickerSel(s.id), selection, s.startMs, s.endMs, pxPerMs, halfPx, colors.sticker,
                                    if (s.imagePath != null) "🖼  Image" else s.emoji,
                                    keyframes = s.keyframes.map { it.timeMs },
                                )
                            }
                        }
                    }
                }
                val audioLanes = project.audio.map { it.lane }.distinct().sorted()
                for (lane in audioLanes) {
                    Box(Modifier.height(34.dp).fillMaxWidth()) {
                        project.audio.filter { it.lane == lane }.forEach { a ->
                            key(a.id) {
                                val c = when (a.kind) {
                                    AudioKind.MUSIC -> colors.audio
                                    AudioKind.VOICE, AudioKind.TTS -> colors.voice
                                    AudioKind.SFX -> colors.sfx
                                }
                                OverlayBlock(
                                    vm, Selection.AudioSel(a.id), selection, a.startMs, a.endMs, pxPerMs, halfPx, c,
                                    "♪ " + a.name, beats = a.timelineBeats(), volume = a.volume,
                                    waveUri = a.uri, waveFromMs = a.trimStartMs,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        // Track header: mute the original sound of all clips.
        Column(
            Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 26.dp).zIndex(6f)
                .size(46.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable { vm.toggleMuteClips() },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Icon(
                if (project.muteClips) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                if (project.muteClips) "Rétablir le son des clips" else "Couper le son des clips",
                tint = if (project.muteClips) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
            Text(if (project.muteClips) "Muet" else "Son", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface)
        }

        // Playhead
        Box(
            Modifier.align(Alignment.TopCenter).width(2.dp).fillMaxHeight().background(colors.playhead).zIndex(5f),
        )
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = (-2).dp).size(10.dp).clip(CircleShape).background(colors.playhead).zIndex(5f),
        )
        Text(
            formatTime(position, true) + " / " + formatTime(total),
            color = Color.White, fontSize = 10.sp,
            modifier = Modifier.align(Alignment.TopStart).padding(4.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun Ruler(total: Long, pxPerMs: Float, halfPx: Float, beats: List<Long>) {
    val measurer = rememberTextMeasurer()
    val muted = LocalEditorColors.current.muted
    val beatColor = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.fillMaxWidth().height(18.dp)) {
        // Pick a label step that keeps at least ~70 px between labels.
        val steps = longArrayOf(100, 250, 500, 1000, 2000, 5000, 10_000, 30_000, 60_000, 120_000, 300_000)
        val step = steps.firstOrNull { it * pxPerMs >= 70f } ?: 600_000
        var t = 0L
        while (t <= total + step) {
            val x = halfPx + t * pxPerMs
            drawLine(muted, Offset(x, size.height * 0.55f), Offset(x, size.height), strokeWidth = 1.5f)
            val label = if (step < 1000) formatTime(t, true) else formatTime(t)
            drawText(measurer, label, Offset(x + 3, 0f), style = TextStyle(color = muted, fontSize = 9.sp))
            val sub = step / 5
            for (k in 1..4) {
                val sx = halfPx + (t + sub * k) * pxPerMs
                drawLine(muted.copy(alpha = 0.5f), Offset(sx, size.height * 0.8f), Offset(sx, size.height), strokeWidth = 1f)
            }
            t += step
        }
        beats.forEach { b ->
            drawCircle(beatColor, radius = 2.5f * density, center = Offset(halfPx + b * pxPerMs, size.height - 3f * density))
        }
    }
}

@Composable
private fun VideoTrack(
    vm: EditorViewModel,
    project: Project,
    selection: Selection,
    pxPerMs: Float,
    halfPx: Float,
    onAddMedia: () -> Unit,
    onOpenTransition: (String) -> Unit,
) {
    val density = LocalDensity.current
    val colors = LocalEditorColors.current
    val starts = project.clipStarts()
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragDx by remember { mutableFloatStateOf(0f) }
    val currentProject by rememberUpdatedState(project)
    val currentPx by rememberUpdatedState(pxPerMs)

    Box(Modifier.height(58.dp).fillMaxWidth()) {
        project.clips.forEachIndexed { i, clip ->
            key(clip.id) {
                val x = halfPx + starts[i] * pxPerMs
                val w = clip.durationMs * pxPerMs
                val selected = selection == Selection.ClipSel(clip.id)
                val dragging = dragId == clip.id
                Box(
                    Modifier
                        .offset { IntOffset((x + if (dragging) dragDx else 0f).roundToInt(), 0) }
                        .width(with(density) { w.toDp() })
                        .height(54.dp)
                        .zIndex(if (dragging) 3f else if (selected) 2f else 1f)
                        .graphicsLayer { if (dragging) { scaleY = 1.08f; alpha = 0.9f } }
                        .padding(horizontal = 1.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.track)
                        .pointerInput(clip.id) {
                            detectTapGestures(onTap = {
                                val me = Selection.ClipSel(clip.id)
                                vm.select(if (vm.selection.value == me) Selection.None else me)
                            })
                        }
                        .pointerInput(clip.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragId = clip.id; dragDx = 0f; vm.select(Selection.ClipSel(clip.id)) },
                                onDrag = { change, amount -> change.consume(); dragDx += amount.x },
                                onDragEnd = {
                                    val p = currentProject
                                    val from = p.clips.indexOfFirst { it.id == clip.id }
                                    if (from >= 0) {
                                        val st = p.clipStarts()
                                        val center = st[from] + p.clips[from].durationMs / 2 + (dragDx / currentPx).toLong()
                                        var to = st.indexOfLast { it <= center }.coerceIn(0, p.clips.lastIndex)
                                        if (to < 0) to = 0
                                        vm.moveClip(from, to)
                                    }
                                    dragId = null; dragDx = 0f
                                },
                                onDragCancel = { dragId = null; dragDx = 0f },
                            )
                        },
                ) {
                    ClipThumbnails(clip, w, pxPerMs)
                    if (selected) Box(Modifier.fillMaxSize().border(2.dp, Color.White, RoundedCornerShape(8.dp)))
                    if (selected) KeyframeMarks(clip.keyframes.map { it.timeMs }, pxPerMs)
                    Row(
                        Modifier.align(Alignment.BottomStart).padding(3.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (clip.volume == 0f || clip.cleanAudioPath != null) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeOff, null, tint = Color.White, modifier = Modifier.size(10.dp))
                        }
                        Text(
                            (if (clip.speed != 1f) "${clip.speed}x · " else "") + formatTime(clip.durationMs, true),
                            color = Color.White, fontSize = 9.sp, maxLines = 1,
                        )
                    }
                    if (selected) {
                        TrimHandle(Modifier.align(Alignment.CenterStart)) { d, first ->
                            if (first) vm.checkpoint()
                            vm.trimClip(clip.id, (d / currentPx).toLong(), 0)
                        }
                        TrimHandle(Modifier.align(Alignment.CenterEnd)) { d, first ->
                            if (first) vm.checkpoint()
                            vm.trimClip(clip.id, 0, (d / currentPx).toLong())
                        }
                    }
                }
                // Transition button at the cut with the next clip.
                if (i < project.clips.lastIndex) {
                    val cx = halfPx + (starts[i] + clip.durationMs) * pxPerMs
                    val hasT = clip.transitionOut.type != TransitionType.NONE
                    Box(
                        Modifier
                            .offset { IntOffset((cx - with(density) { 11.dp.toPx() }).roundToInt(), with(density) { 16.dp.toPx() }.roundToInt()) }
                            .size(22.dp).zIndex(4f).clip(RoundedCornerShape(6.dp))
                            .background(if (hasT) MaterialTheme.colorScheme.primary else Color.White)
                            .clickable { onOpenTransition(clip.id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (hasT) Icons.Rounded.UnfoldMore else Icons.Rounded.SwapHoriz, "Transition",
                            tint = if (hasT) Color.White else Color.Black, modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = if (hasT) 90f else 0f },
                        )
                    }
                }
            }
        }
        // Add media at the end.
        val endX = halfPx + project.durationMs * pxPerMs + with(density) { 10.dp.toPx() }
        Box(
            Modifier.offset { IntOffset(endX.roundToInt(), with(density) { 7.dp.toPx() }.roundToInt()) }
                .size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).clickable(onClick = onAddMedia),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Add, "Ajouter des médias", tint = Color.Black) }
    }
}

@Composable
private fun ClipThumbnails(clip: Clip, widthPx: Float, pxPerMs: Float) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val tilePx = with(density) { 48.dp.toPx() }
    val n = ceil(widthPx / tilePx).toInt().coerceIn(1, 60)
    val tileW = widthPx / n
    Row(Modifier.fillMaxSize()) {
        for (k in 0 until n) {
            val localMs = ((k * tileW + tileW / 2) / pxPerMs).toLong()
            // Quantise to 0.5 s so thumbnails are reused from the cache.
            val srcMs = (clip.sourceTimeAt(localMs) / 500) * 500
            val req = remember(clip.uri, srcMs, clip.isImage) {
                ImageRequest.Builder(context).data(Uri.parse(clip.uri)).size(160).apply {
                    if (!clip.isImage) videoFrameMillis(srcMs)
                }.build()
            }
            AsyncImage(
                model = req, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.width(with(density) { tileW.toDp() }).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun TrimHandle(modifier: Modifier, onStart: () -> Unit = {}, onDrag: (Float, Boolean) -> Unit) {
    var first by remember { mutableStateOf(true) }
    val currentStart by rememberUpdatedState(onStart)
    val currentDrag by rememberUpdatedState(onDrag)
    Box(
        modifier.width(16.dp).fillMaxHeight().background(Color.White)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { first = true; currentStart() },
                    onHorizontalDrag = { change, d ->
                        change.consume()
                        currentDrag(d, first)
                        first = false
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(3.dp).height(18.dp).clip(RoundedCornerShape(2.dp)).background(Color.Black.copy(alpha = 0.6f)))
    }
}

@Composable
private fun OverlayBlock(
    vm: EditorViewModel,
    sel: Selection,
    current: Selection,
    startMs: Long,
    endMs: Long,
    pxPerMs: Float,
    halfPx: Float,
    color: Color,
    label: String,
    beats: List<Long> = emptyList(),
    volume: Float = 1f,
    keyframes: List<Long> = emptyList(),
    waveUri: String? = null,
    waveFromMs: Long = 0,
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val selected = current == sel
    val currentPx by rememberUpdatedState(pxPerMs)
    val curStart by rememberUpdatedState(startMs)
    val curEnd by rememberUpdatedState(endMs)
    val x = halfPx + startMs * pxPerMs
    val w = ((endMs - startMs) * pxPerMs).coerceAtLeast(with(density) { 8.dp.toPx() })
    val snapPx = with(density) { 10.dp.toPx() }
    val id = when (sel) {
        is Selection.TextSel -> sel.id
        is Selection.StickerSel -> sel.id
        is Selection.AudioSel -> sel.id
        else -> ""
    }
    val peaks by produceState<FloatArray?>(null, waveUri) {
        value = if (waveUri != null) com.tahiedit.app.media.Waveforms.peaks(context, waveUri) else null
    }

    /** Drag helper: computes the new range from the gesture origin, with magnetic snapping. */
    class DragState { var s0 = 0L; var e0 = 0L; var acc = 0f; var snapped: Long? = null }
    val drag = remember { DragState() }
    fun snap(t: Long): Long {
        val tol = (snapPx / currentPx).toLong()
        val target = vm.snapPoints(id).minByOrNull { kotlin.math.abs(it - t) }
        return if (target != null && kotlin.math.abs(target - t) <= tol) target else t
    }
    fun feedback(value: Long?) {
        if (value != null && value != drag.snapped) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        drag.snapped = value
    }
    val total = vm.project.value?.durationMs ?: 0L

    Box(
        Modifier
            .offset { IntOffset(x.roundToInt(), with(density) { 2.dp.toPx() }.roundToInt()) }
            .width(with(density) { w.toDp() })
            .fillMaxHeight()
            .padding(vertical = 2.dp, horizontal = 0.5.dp)
            .zIndex(if (selected) 2f else 1f)
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = if (selected) 1f else 0.8f))
            .pointerInput(sel) { detectTapGestures(onTap = { vm.select(if (vm.selection.value == sel) Selection.None else sel) }) }
            .pointerInput(sel, selected) {
                if (!selected) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { vm.checkpoint(); drag.s0 = curStart; drag.e0 = curEnd; drag.acc = 0f; drag.snapped = null },
                    onHorizontalDrag = { change, d ->
                        change.consume()
                        drag.acc += d
                        val len = drag.e0 - drag.s0
                        var ns = (drag.s0 + (drag.acc / currentPx).toLong()).coerceAtLeast(0)
                        val bySnapStart = snap(ns)
                        val bySnapEnd = snap(ns + len) - len
                        ns = when {
                            bySnapStart != ns -> { feedback(bySnapStart); bySnapStart }
                            bySnapEnd != ns -> { feedback(bySnapEnd + len); bySnapEnd }
                            else -> { feedback(null); ns }
                        }.coerceAtLeast(0)
                        if (sel !is Selection.AudioSel) ns = ns.coerceAtMost((total - len).coerceAtLeast(0))
                        vm.setRange(sel, ns, ns + len)
                    },
                )
            },
    ) {
        val pk = peaks
        if (pk != null && pk.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize()) {
                val stepPx = 3f * this.density
                var px = 0f
                val mid = size.height / 2
                while (px < size.width) {
                    val ms = waveFromMs + (px / pxPerMs).toLong()
                    val v = pk.getOrElse((ms / com.tahiedit.app.media.Waveforms.BUCKET_MS).toInt()) { 0f } * volume.coerceAtMost(1.5f)
                    val hh = (v * size.height * 0.45f).coerceAtLeast(1f)
                    drawLine(Color.White.copy(alpha = 0.45f), Offset(px, mid - hh), Offset(px, mid + hh), 1.2f * this.density)
                    px += stepPx
                }
            }
        }
        if (beats.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize()) {
                beats.forEach { b ->
                    val bx = (b - startMs) * pxPerMs
                    if (bx in 0f..size.width) drawLine(Color.White.copy(alpha = 0.7f), Offset(bx, size.height * 0.7f), Offset(bx, size.height), 1.5f)
                }
            }
        }
        Text(
            label, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = if (selected) 18.dp else 6.dp),
        )
        if (selected) {
            KeyframeMarks(keyframes, pxPerMs)
            TrimHandle(Modifier.align(Alignment.CenterStart), onStart = { vm.checkpoint(); drag.s0 = curStart; drag.e0 = curEnd; drag.acc = 0f; drag.snapped = null }) { d, _ ->
                drag.acc += d
                val raw = drag.s0 + (drag.acc / currentPx).toLong()
                val sn = snap(raw); feedback(if (sn != raw) sn else null)
                vm.setRange(sel, sn.coerceIn(0, drag.e0 - 200), drag.e0)
            }
            TrimHandle(Modifier.align(Alignment.CenterEnd), onStart = { vm.checkpoint(); drag.s0 = curStart; drag.e0 = curEnd; drag.acc = 0f; drag.snapped = null }) { d, _ ->
                drag.acc += d
                val raw = drag.e0 + (drag.acc / currentPx).toLong()
                val sn = snap(raw); feedback(if (sn != raw) sn else null)
                val maxEnd = if (sel is Selection.AudioSel) Long.MAX_VALUE else total.coerceAtLeast(drag.s0 + 200)
                vm.setRange(sel, drag.s0, sn.coerceIn(drag.s0 + 200, maxEnd))
            }
        }
    }
}

/** Diamonds marking keyframes inside a selected block (times relative to the block start). */
@Composable
private fun KeyframeMarks(times: List<Long>, pxPerMs: Float) {
    if (times.isEmpty()) return
    val c = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.fillMaxSize()) {
        times.forEach { t ->
            val cx = t * pxPerMs
            val r = 5f * density
            val cy = size.height / 2
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
            }
            drawPath(path, c)
            drawPath(path, Color.Black, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f * density))
        }
    }
}
