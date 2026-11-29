package com.droxm.reader.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.droxm.reader.ReaderViewModel
import com.droxm.reader.data.Book
import com.droxm.reader.data.Group
import com.droxm.reader.data.NaturalOrder

/** Colores de grupo. Todos admiten texto blanco encima. */
private val groupPalette: List<Pair<String, Int>> = listOf(
    "Madera" to 0xFF8A5A36.toInt(),
    "Rojo" to 0xFFB23A3A.toInt(),
    "Rosa" to 0xFFC2466E.toInt(),
    "Violeta" to 0xFF6B4C9A.toInt(),
    "Azul" to 0xFF35609F.toInt(),
    "Turquesa" to 0xFF227A78.toInt(),
    "Verde" to 0xFF3F7A50.toInt(),
    "Grafito" to 0xFF4A4D55.toInt(),
)

fun ReaderViewModel.colorOf(group: Group) = Color(groupColors[group.path] ?: groupPalette.first().second)

/** Carpeta sobre el estante, con las miniaturas de sus primeros 4 PDFs. */
@Composable
fun GroupTile(group: Group, books: List<Book>, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick)) {
        Text(
            group.name,
            Modifier.fillMaxWidth().padding(bottom = 4.dp),
            fontSize = 12.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Column(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .shadow(4.dp, RoundedCornerShape(8.dp))
                .background(color, RoundedCornerShape(8.dp))
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(2) { row ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(2) { column ->
                        MiniCover(books.getOrNull(row * 2 + column), Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniCover(book: Book?, modifier: Modifier) {
    Box(
        modifier.fillMaxSize().clip(RoundedCornerShape(3.dp))
            .background(Color.White.copy(alpha = if (book == null) 0.12f else 0.35f)),
    ) {
        if (book != null) {
            rememberCover(book)?.let {
                Image(
                    it.asImageBitmap(), contentDescription = null,
                    Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

/** Menú desplegado de un grupo: sus libros, con "+" y "⋮" arriba a la derecha. */
@Composable
fun GroupWindow(
    model: ReaderViewModel,
    group: Group,
    books: List<Book>,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onRename: () -> Unit,
    onColor: () -> Unit,
    onDissolve: () -> Unit,
    onBookMenu: (Book) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp)) {
            Column {
                Row(
                    Modifier.fillMaxWidth().background(model.colorOf(group))
                        .padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        group.name, Modifier.weight(1f), color = Color.White,
                        fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = onAdd, enabled = !model.busy) {
                        Text("+", color = Color.White, fontSize = 28.sp)
                    }
                    Box {
                        TextButton(onClick = { menu = true }, enabled = !model.busy) {
                            Text("⋮", color = Color.White, fontSize = 24.sp)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            listOf(
                                "Cambiar nombre" to onRename,
                                "Cambiar color" to onColor,
                                "Desarmar grupo" to onDissolve,
                            ).forEach { (text, action) ->
                                DropdownMenuItem(text = { Text(text) }, onClick = { menu = false; action() })
                            }
                        }
                    }
                }
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (books.isEmpty()) {
                    Text(
                        "Grupo vacío. Tocá + para agregar PDFs.",
                        Modifier.fillMaxWidth().padding(32.dp),
                        textAlign = TextAlign.Center,
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.heightIn(max = 440.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(books, key = { it.path }) { book ->
                            BookCover(
                                book, model.progress[book.path], Modifier,
                                onClick = { model.open(book) },
                                onLongClick = { onBookMenu(book) },
                            )
                        }
                    }
                }
                Message(model, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Selección múltiple de PDFs para sumar a un grupo. */
@Composable
fun BookPickerDialog(
    group: Group,
    allBooks: List<Book>,
    onDismiss: () -> Unit,
    onConfirm: (List<Book>) -> Unit,
) {
    // Primero los del mismo estante.
    val candidates = remember(group, allBooks) {
        allBooks.filterNot { it.parent == group.uri }
            .sortedWith(compareBy<Book> { it.shelf != group.shelf }.thenBy(NaturalOrder) { it.title })
    }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val chosen = candidates.filter { it.path in selected }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agregar a ${group.name}") },
        text = {
            if (candidates.isEmpty()) {
                Text("No hay más PDFs para agregar.")
            } else {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(candidates, key = { it.path }) { book ->
                        val checked = book.path in selected
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    selected = if (checked) selected - book.path else selected + book.path
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(book.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val shelf = book.shelf.ifEmpty { "Sueltos" }
                                Text(
                                    if (book.group.isEmpty()) shelf else "$shelf › ${book.group}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.isNotEmpty(), onClick = { onDismiss(); onConfirm(chosen) }) {
                Text("Agregar (${chosen.size})")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun GroupColorDialog(current: Color, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Color del grupo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                groupPalette.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        row.forEach { (name, value) ->
                            val color = Color(value)
                            Box(
                                Modifier.size(48.dp)
                                    .background(color, CircleShape)
                                    .border(
                                        if (color == current) 4.dp else 0.dp,
                                        if (color == current) MaterialTheme.colorScheme.onSurface else color,
                                        CircleShape,
                                    )
                                    .clickable(onClickLabel = name) { onDismiss(); onPick(value) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
