package com.tahiedit.app.ui.editor

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.tahiedit.app.engine.OverlayRenderer
import com.tahiedit.app.engine.TimelineFx
import com.tahiedit.app.model.Project
import com.tahiedit.app.model.StickerOverlay
import com.tahiedit.app.model.TextOverlay
import kotlin.math.abs
import kotlin.math.min

@Composable
fun PreviewArea(vm: EditorViewModel, project: Project, modifier: Modifier = Modifier) {
    val position by vm.preview.position.collectAsState()
    val selection by vm.selection.collectAsState()
    val error by vm.preview.error.collectAsState()

    BoxWithConstraints(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        val ratio = project.aspect.ratio
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        val (fw, fh) = if (maxW / maxH > ratio) (maxH * ratio) to maxH else maxW to (maxW / ratio)
        val density = LocalDensity.current
        val fwDp = with(density) { fw.toDp() }
        val fhDp = with(density) { fh.toDp() }

        Box(Modifier.size(fwDp, fhDp).clipToBounds().background(Color.Black)) {
            if (project.clips.isEmpty()) {
                Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.AddPhotoAlternate, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(42.dp))
                    Text("Ajoutez des vidéos ou des photos avec le bouton +", color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center)
                }
            } else {
                val fx = remember(project.clips, project.audio, project.smartFx) { TimelineFx(project) }
                val f = fx.at(position)
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = f.scale; scaleY = f.scale
                        translationX = f.tx * fw; translationY = f.ty * fh
                        rotationZ = f.rotation
                    },
                ) { VideoSurface(vm) }

                Overlays(vm, project, position, selection, fw, fh)

                if (f.overlayAlpha > 0f) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF000000.toInt() or f.overlayRgb).copy(alpha = f.overlayAlpha)))
                }
            }
            error?.let {
                Text(
                    it, color = Color.White, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.TopCenter).padding(8.dp)
                        .background(Color(0xCCB00020), RoundedCornerShape(8.dp)).padding(8.dp),
                )
            }
        }
    }
}

@Composable
private fun VideoSurface(vm: EditorViewModel) {
    val engine = vm.preview
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    var surface: Surface? = null
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        surface = Surface(st)
                        engine.setSurface(surface, width, height)
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                        engine.setSurface(surface, width, height)
                    }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        engine.setSurface(null, 1, 1)
                        surface?.release()
                        surface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
        },
    )
}

private data class Placed(val id: String, val isText: Boolean, val cx: Float, val cy: Float, val w: Float, val h: Float)

@Composable
private fun Overlays(vm: EditorViewModel, project: Project, position: Long, selection: Selection, fw: Float, fh: Float) {
    val context = LocalContext.current
    val placed = remember { ArrayList<Placed>() }
    placed.clear()
    val w = fw.toInt().coerceAtLeast(1)
    val h = fh.toInt().coerceAtLeast(1)
    val selectedId = when (selection) {
        is Selection.TextSel -> selection.id
        is Selection.StickerSel -> selection.id
        else -> null
    }

    Box(Modifier.fillMaxSize()) {
        for (s in project.stickers) key(s.id) {
            val st = OverlayRenderer.animState(s.startMs, s.endMs, s.anim, s.anim, position)
            val showSelected = s.id == selectedId && position in s.startMs..s.endMs
            val bmp = remember(s.emoji, s.imagePath, s.sizeRel, h) { OverlayRenderer.renderSticker(context, s, h) }
            if ((st.visible || showSelected) && bmp != null) {
                OverlayImage(bmp, s.x + st.dx, s.y + st.dy, s.scale * st.scale, s.rotation, if (showSelected) 1f else st.alpha, fw, fh, s.id == selectedId)
                placed.add(Placed(s.id, false, s.x * fw, s.y * fh, bmp.width * s.scale, bmp.height * s.scale))
            }
        }
        for (t in project.texts.sortedBy { if (it.isSubtitle) 1 else 0 }) key(t.id) {
            val st = OverlayRenderer.animState(t.startMs, t.endMs, t.animIn, t.animOut, position)
            val showSelected = t.id == selectedId && position in t.startMs..t.endMs
            if (st.visible || showSelected) {
                val chars = if (showSelected) t.text.length else (t.text.length * st.reveal).toInt()
                val bmp = remember(t.copy(id = "", startMs = 0, endMs = 0, x = 0f, y = 0f, scale = 1f, rotation = 0f), w, h, chars) {
                    OverlayRenderer.renderText(t, w, h, chars)
                }
                OverlayImage(
                    bmp, t.x + if (showSelected) 0f else st.dx, t.y + if (showSelected) 0f else st.dy,
                    t.scale * if (showSelected) 1f else st.scale, t.rotation, if (showSelected) 1f else st.alpha, fw, fh, t.id == selectedId,
                )
                placed.add(Placed(t.id, true, t.x * fw, t.y * fh, bmp.width * t.scale, bmp.height * t.scale))
            }
        }

        // Gesture layer: tap to select, drag / pinch / rotate the selected text or sticker.
        val currentSel by rememberUpdatedState(selection)
        val currentPlaced by rememberUpdatedState(placed.toList())
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { p ->
                        val hit = currentPlaced.lastOrNull { abs(p.x - it.cx) <= it.w / 2 + 20 && abs(p.y - it.cy) <= it.h / 2 + 20 }
                        when {
                            hit == null -> {
                                if (currentSel is Selection.TextSel || currentSel is Selection.StickerSel) vm.select(Selection.None)
                                else vm.preview.togglePlay()
                            }
                            hit.isText -> vm.select(Selection.TextSel(hit.id))
                            else -> vm.select(Selection.StickerSel(hit.id))
                        }
                    }, onDoubleTap = { p ->
                        val hit = currentPlaced.lastOrNull { it.isText && abs(p.x - it.cx) <= it.w / 2 && abs(p.y - it.cy) <= it.h / 2 }
                        if (hit != null) { vm.select(Selection.TextSel(hit.id)); vm.requestTextEdit() }
                    })
                }
                .pointerInput(Unit) {
                    var started = false
                    detectTransformGestures { _, pan: Offset, zoom, rotation ->
                        val sel = currentSel
                        if (sel !is Selection.TextSel && sel !is Selection.StickerSel) return@detectTransformGestures
                        if (!started) { vm.checkpoint(); started = true }
                        val dx = pan.x / fw
                        val dy = pan.y / fh
                        if (sel is Selection.TextSel) vm.updateText(sel.id, record = false) {
                            it.copy(
                                x = (it.x + dx).coerceIn(0f, 1f), y = (it.y + dy).coerceIn(0f, 1f),
                                scale = (it.scale * zoom).coerceIn(0.2f, 6f), rotation = snapAngle(it.rotation + rotation),
                            )
                        } else if (sel is Selection.StickerSel) vm.updateSticker(sel.id, record = false) {
                            it.copy(
                                x = (it.x + dx).coerceIn(0f, 1f), y = (it.y + dy).coerceIn(0f, 1f),
                                scale = (it.scale * zoom).coerceIn(0.2f, 8f), rotation = snapAngle(it.rotation + rotation),
                            )
                        }
                    }
                },
        )
    }
}

private fun snapAngle(a: Float): Float {
    val n = ((a % 360) + 360) % 360
    for (target in floatArrayOf(0f, 90f, 180f, 270f, 360f)) if (abs(n - target) < 3f) return target % 360
    return n
}

@Composable
private fun OverlayImage(
    bmp: android.graphics.Bitmap, x: Float, y: Float, scale: Float, rotation: Float, alpha: Float,
    fw: Float, fh: Float, selected: Boolean,
) {
    val image = remember(bmp) { bmp.asImageBitmap() }
    val density = LocalDensity.current
    Box(
        Modifier
            .size(with(density) { bmp.width.toDp() }, with(density) { bmp.height.toDp() })
            .graphicsLayer {
                translationX = x * fw - size.width / 2
                translationY = y * fh - size.height / 2
                scaleX = scale; scaleY = scale
                rotationZ = rotation
                this.alpha = alpha
            }
            .then(if (selected) Modifier.border(1.5.dp / min(scale.coerceAtLeast(0.3f), 3f), Color.White, RoundedCornerShape(4.dp)) else Modifier),
    ) {
        Image(image, null, Modifier.fillMaxSize())
    }
}

@Composable
fun KeepScreenOn() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = (context as? android.app.Activity)?.window
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

@Suppress("unused")
private fun TextOverlay.isActiveAt(t: Long) = t in startMs until endMs

@Suppress("unused")
private fun StickerOverlay.isActiveAt(t: Long) = t in startMs until endMs
