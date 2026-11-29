package com.droxm.reader.ui

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.droxm.reader.Reading
import com.droxm.reader.ReaderViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

private data class PageImage(val index: Int, val bitmap: Bitmap?)

@Composable
fun ReaderScreen(model: ReaderViewModel, reading: Reading) {
    var controls by rememberSaveable { mutableStateOf(false) }
    BackHandler { model.closeBook() }
    ImmersiveMode(showBars = controls)

    Box(Modifier.fillMaxSize().background(model.theme.paper)) {
        PageView(model, reading) { controls = !controls }
        if (controls) {
            TopControls(model, reading, Modifier.align(Alignment.TopCenter))
            BottomControls(model, reading, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** Pantalla encendida mientras se lee, y barras del sistema solo junto a los controles. */
@Composable
private fun ImmersiveMode(showBars: Boolean) {
    val view = LocalView.current
    val window = (view.context as Activity).window
    val insets = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    SideEffect {
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (showBars) insets.show(WindowInsetsCompat.Type.systemBars())
        else insets.hide(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            insets.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
private fun PageView(model: ReaderViewModel, reading: Reading, onCenterTap: () -> Unit) {
    val page = model.page
    val document = reading.document

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        // 1,5x la pantalla: se mantiene nítido con un poco de zoom sin gastar de más.
        val width = (constraints.maxWidth * 1.5f).roundToInt().coerceIn(1, 2400)
        val height = (constraints.maxHeight * 1.5f).roundToInt().coerceIn(1, 3200)

        var shown by remember(document) { mutableStateOf<PageImage?>(null) }
        LaunchedEffect(document, page, width, height) {
            try {
                val bitmap = document.render(page, width, height) ?: return@LaunchedEffect
                shown = PageImage(page, bitmap)
                // Se adelantan las vecinas para que el cambio sea instantáneo.
                document.render(page - 1, width, height)
                document.render(page + 1, width, height)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                shown = PageImage(page, null)
            } catch (e: OutOfMemoryError) {
                shown = PageImage(page, null)
            }
        }

        // El zoom vuelve a 1 al cambiar de página.
        var scale by remember(page) { mutableFloatStateOf(1f) }
        var offset by remember(page) { mutableStateOf(Offset.Zero) }

        Box(
            Modifier.fillMaxSize()
                .pointerInput(page) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 4f)
                        val fromCenter = centroid - Offset(size.width / 2f, size.height / 2f)
                        val moved = (offset - fromCenter) * (newScale / scale) + fromCenter + pan
                        val maxX = size.width * (newScale - 1f) / 2f
                        val maxY = size.height * (newScale - 1f) / 2f
                        scale = newScale
                        offset = Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
                    }
                }
                .pointerInput(Unit) {
                    // Tercio izquierdo: anterior. Tercio derecho: siguiente. Centro: controles.
                    detectTapGestures { tap ->
                        when {
                            tap.x < size.width / 3f -> model.turnPage(-1)
                            tap.x > size.width * 2f / 3f -> model.turnPage(1)
                            else -> onCenterTap()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val image = shown
            val bitmap = image?.bitmap
            when {
                bitmap != null -> Image(
                    bitmap.asImageBitmap(),
                    contentDescription = "Página ${image.index + 1}",
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                    contentScale = ContentScale.Fit,
                    colorFilter = model.theme.pageFilter,
                )
                image != null -> Text("No se pudo mostrar la página ${image.index + 1}")
                else -> CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun TopControls(model: ReaderViewModel, reading: Reading, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    var themes by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().background(model.theme.paper.copy(alpha = 0.96f)).statusBarsPadding(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = model::closeBook) { Text("←", fontSize = 24.sp) }
        Text(reading.book.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box {
            TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 24.sp) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Tema") }, onClick = { menu = false; themes = true })
                DropdownMenuItem(
                    text = { Text(if (model.volumeKeys) "✓ Pasar con volumen" else "Pasar con volumen") },
                    onClick = { menu = false; model.toggleVolumeKeys() },
                )
            }
        }
    }
    if (themes) ThemeDialog(model.theme, { themes = false }, model::chooseTheme)
}

@Composable
private fun BottomControls(model: ReaderViewModel, reading: Reading, modifier: Modifier) {
    val total = reading.document.pageCount
    var dragging by remember { mutableStateOf<Float?>(null) }
    var jump by remember { mutableStateOf(false) }
    val shownPage = dragging?.roundToInt() ?: model.page

    Column(
        modifier.fillMaxWidth().background(model.theme.paper.copy(alpha = 0.96f))
            .navigationBarsPadding().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (total > 1) {
            Slider(
                value = dragging ?: model.page.toFloat(),
                onValueChange = { dragging = it },
                onValueChangeFinished = {
                    dragging?.let { model.goToPage(it.roundToInt()) }
                    dragging = null
                },
                valueRange = 0f..(total - 1).toFloat(),
            )
        }
        TextButton(onClick = { jump = true }) { Text("Página ${shownPage + 1} de $total") }
    }
    if (jump) {
        TextDialog("Ir a la página", "", "Ir", { jump = false }, KeyboardType.Number) { text ->
            text.trim().toIntOrNull()?.let { model.goToPage(it - 1) }
        }
    }
}
