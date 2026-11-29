package com.droxm.reader.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droxm.reader.ReaderViewModel
import com.droxm.reader.data.Book
import com.droxm.reader.data.Group
import com.droxm.reader.data.NaturalOrder
import com.droxm.reader.data.Progress
import com.droxm.reader.data.Shelf
import com.droxm.reader.data.SortMode
import com.droxm.reader.pdf.Covers
import kotlinx.coroutines.delay

private sealed interface LibraryDialog {
    data object NewShelf : LibraryDialog
    data object Sort : LibraryDialog
    data object Theme : LibraryDialog
    data class BookMenu(val book: Book) : LibraryDialog
    data class RenameBook(val book: Book) : LibraryDialog
    data class MoveBook(val book: Book) : LibraryDialog
    data class RenameShelf(val shelf: Shelf) : LibraryDialog
    data class NewGroup(val book: Book) : LibraryDialog
    data class PickGroup(val book: Book) : LibraryDialog
    data class RenameGroup(val group: Group) : LibraryDialog
    data class ColorGroup(val group: Group) : LibraryDialog
    data class AddBooks(val group: Group) : LibraryDialog
    data class DissolveGroup(val group: Group) : LibraryDialog
}

/** Lo que se apoya en una tabla: un libro suelto o un grupo. */
private sealed interface ShelfItem {
    data class Single(val book: Book) : ShelfItem
    data class Folder(val group: Group, val books: List<Book>) : ShelfItem
}

private enum class BookAction(val label: String) {
    RENAME("Cambiar nombre"),
    NEW_GROUP("Crear grupo"),
    TO_GROUP("Agregar a un grupo"),
    LEAVE_GROUP("Sacar del grupo"),
    TO_SHELF("Mover a otro estante"),
}

private sealed interface ShelfRow {
    val id: String

    data class Header(val name: String, val shelf: Shelf?, val count: Int) : ShelfRow {
        override val id get() = "h:$name"
    }

    data class Items(override val id: String, val items: List<ShelfItem>) : ShelfRow
}

@Composable
fun LibraryScreen(model: ReaderViewModel) {
    var dialog by remember { mutableStateOf<LibraryDialog?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) model.chooseFolder(uri)
    }
    val chooseFolder = { picker.launch(model.folder) }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(model, chooseFolder) { dialog = it }
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val content = model.content
            when {
                model.folder == null -> EmptyState(
                    "Elegí la carpeta donde vas a guardar tus PDFs.",
                    "Elegir carpeta", chooseFolder,
                )
                model.folderError -> EmptyState(
                    "No se pudo leer la carpeta. Puede que se haya movido o borrado.",
                    "Elegir otra carpeta", chooseFolder,
                )
                content == null -> Unit
                content.books.isEmpty() && content.shelves.isEmpty() && content.groups.isEmpty() -> EmptyState(
                    "La carpeta está vacía. Copiá tus PDFs ahí y volvé a la app.",
                    "Actualizar", model::refresh,
                )
                else -> Bookcase(model) { dialog = it }
            }
        }
        Message(model, Modifier.align(Alignment.BottomCenter))
    }

    val content = model.content
    val openGroup = content?.groups?.firstOrNull { it.path == model.openGroupPath }
    if (content != null && openGroup != null) {
        val books = remember(content, openGroup, model.sort, model.progress) {
            content.books.filter { it.parent == openGroup.uri }
                .sortedWith(bookOrder(model.sort, model.progress))
        }
        GroupWindow(
            model, openGroup, books,
            onDismiss = { model.openGroupPath = null },
            onAdd = { dialog = LibraryDialog.AddBooks(openGroup) },
            onRename = { dialog = LibraryDialog.RenameGroup(openGroup) },
            onColor = { dialog = LibraryDialog.ColorGroup(openGroup) },
            onDissolve = { dialog = LibraryDialog.DissolveGroup(openGroup) },
            onBookMenu = { dialog = LibraryDialog.BookMenu(it) },
        )
    }

    Dialogs(model, dialog) { dialog = it }
}

@Composable
private fun TopBar(model: ReaderViewModel, chooseFolder: () -> Unit, show: (LibraryDialog) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Droxm Reader", Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Box {
            TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 24.sp) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                @Composable
                fun item(text: String, enabled: Boolean = true, action: () -> Unit) = DropdownMenuItem(
                    text = { Text(text) },
                    enabled = enabled,
                    onClick = { menu = false; action() },
                )
                val ready = model.folder != null && !model.folderError
                item("Nuevo estante", ready) { show(LibraryDialog.NewShelf) }
                item("Ordenar") { show(LibraryDialog.Sort) }
                item("Tema") { show(LibraryDialog.Theme) }
                item("Actualizar", ready) { model.refresh() }
                item("Cambiar carpeta") { chooseFolder() }
            }
        }
    }
}

private fun bookOrder(sort: SortMode, progress: Map<String, Progress>): Comparator<Book> {
    val byName = compareBy<Book, String>(NaturalOrder) { it.title }
    return when (sort) {
        SortMode.NAME -> byName
        SortMode.NEWEST -> compareByDescending<Book> { it.modified }.then(byName)
        SortMode.RECENT -> compareByDescending<Book> { progress[it.path]?.openedAt ?: 0L }.then(byName)
    }
}

@Composable
private fun Bookcase(model: ReaderViewModel, show: (LibraryDialog) -> Unit) {
    val content = model.content ?: return
    var collapsed by rememberSaveable { mutableStateOf(emptyList<String>()) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = (maxWidth / 120.dp).toInt().coerceAtLeast(3)
        // En "Leídos hace poco" el orden depende del progreso.
        val progress = model.progress
        val sort = model.sort
        val rows = remember(content, sort, progress, columns, collapsed) {
            val order = bookOrder(sort, progress)
            val byShelf = content.books.groupBy { it.shelf }
            val byFolder = content.books.groupBy { it.parent }
            val groups = content.groups.sortedWith(compareBy(NaturalOrder) { it.name }).groupBy { it.shelf }
            buildList<ShelfRow> {
                fun addShelf(name: String, shelf: Shelf?) {
                    val books = byShelf[name].orEmpty()
                    add(ShelfRow.Header(name, shelf, books.size))
                    if (name in collapsed) return
                    // Primero los grupos y después los libros sueltos.
                    val folders = groups[name].orEmpty().map { group ->
                        ShelfItem.Folder(group, byFolder[group.uri].orEmpty().sortedWith(order))
                    }
                    val singles = books.filter { it.group.isEmpty() }.sortedWith(order)
                        .map { ShelfItem.Single(it) }
                    val onShelf: List<ShelfItem> = folders + singles
                    if (onShelf.isEmpty()) add(ShelfRow.Items("r:$name:0", emptyList()))
                    onShelf.chunked(columns).forEachIndexed { index, chunk ->
                        add(ShelfRow.Items("r:$name:$index", chunk))
                    }
                }
                if ("" in byShelf || "" in groups) addShelf("", null)
                content.shelves.forEach { addShelf(it.name, it) }
            }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(rows, key = { it.id }) { row ->
                when (row) {
                    is ShelfRow.Header -> Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                collapsed = if (row.name in collapsed) collapsed - row.name
                                else collapsed + row.name
                            }
                            .padding(start = 16.dp, end = 4.dp, top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val arrow = if (row.name in collapsed) "▸" else "▾"
                        Text(
                            "$arrow  ${row.name.ifEmpty { "Sueltos" }}  (${row.count})",
                            Modifier.weight(1f).padding(vertical = 12.dp),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        row.shelf?.let { shelf ->
                            TextButton(onClick = { show(LibraryDialog.RenameShelf(shelf)) }) {
                                Text("Renombrar")
                            }
                        }
                    }

                    is ShelfRow.Items -> ShelfBoard(model, row.items, columns, show)
                }
            }
        }
    }
}

/** Una fila de libros apoyada sobre una tabla de madera. */
@Composable
private fun ShelfBoard(
    model: ReaderViewModel,
    items: List<ShelfItem>,
    columns: Int,
    show: (LibraryDialog) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (items.isEmpty()) {
                Text("Estante vacío", Modifier.weight(1f).padding(vertical = 24.dp), textAlign = TextAlign.Center)
            } else {
                items.forEach { item ->
                    when (item) {
                        is ShelfItem.Single -> BookCover(
                            item.book, model.progress[item.book.path], Modifier.weight(1f),
                            onClick = { model.open(item.book) },
                            onLongClick = { show(LibraryDialog.BookMenu(item.book)) },
                        )
                        is ShelfItem.Folder -> GroupTile(
                            item.group, item.books, model.colorOf(item.group), Modifier.weight(1f),
                            onClick = { model.openGroupPath = item.group.path },
                        )
                    }
                }
                repeat(columns - items.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(12.dp)
                .shadow(6.dp, RoundedCornerShape(2.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFC79563), Color(0xFF7A4E2D)))),
        )
    }
}

@Composable
fun rememberCover(book: Book): Bitmap? {
    val context = LocalContext.current.applicationContext
    val cover by produceState<Bitmap?>(null, book.uri, book.size, book.modified) {
        value = Covers.load(context, book)
    }
    return cover
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookCover(
    book: Book,
    progress: Progress?,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cover = rememberCover(book)
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Text(
            book.title,
            Modifier.fillMaxWidth().padding(bottom = 4.dp),
            fontSize = 12.sp,
            lineHeight = 14.sp,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .shadow(4.dp, RoundedCornerShape(3.dp))
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            if (cover == null) {
                Text("PDF", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
            } else {
                Image(
                    cover.asImageBitmap(), contentDescription = book.title,
                    Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                )
            }
            if (progress != null && progress.total > 0) {
                LinearProgressIndicator(
                    progress = { (progress.page + 1f) / progress.total },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun EmptyState(text: String, button: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onClick) { Text(button) }
    }
}

@Composable
fun Message(model: ReaderViewModel, modifier: Modifier) {
    val text = model.message ?: return
    LaunchedEffect(text) {
        delay(4000)
        model.message = null
    }
    Snackbar(modifier.padding(16.dp)) { Text(text) }
}

@Composable
private fun Dialogs(model: ReaderViewModel, dialog: LibraryDialog?, show: (LibraryDialog?) -> Unit) {
    // Un diálogo puede abrir otro: solo se cierra si sigue siendo el actual.
    val close = { show(null) }
    when (dialog) {
        null -> Unit
        LibraryDialog.NewShelf -> TextDialog("Nuevo estante", "", "Crear", close) { model.createShelf(it) }
        LibraryDialog.Sort -> OptionsDialog(
            "Ordenar por", SortMode.entries, { it.label }, close, selected = model.sort,
        ) { model.chooseSort(it) }
        LibraryDialog.Theme -> ThemeDialog(model.theme, close, model::chooseTheme)
        is LibraryDialog.BookMenu -> {
            val book = dialog.book
            val hasGroups = model.content?.groups.orEmpty()
                .any { it.shelf == book.shelf && it.uri != book.parent }
            val options = buildList {
                add(BookAction.RENAME)
                if (book.group.isEmpty()) add(BookAction.NEW_GROUP)
                if (hasGroups) add(BookAction.TO_GROUP)
                if (book.group.isNotEmpty()) add(BookAction.LEAVE_GROUP)
                add(BookAction.TO_SHELF)
            }
            OptionsDialog(book.title, options, { it.label }, close) {
                when (it) {
                    BookAction.RENAME -> show(LibraryDialog.RenameBook(book))
                    BookAction.NEW_GROUP -> show(LibraryDialog.NewGroup(book))
                    BookAction.TO_GROUP -> show(LibraryDialog.PickGroup(book))
                    BookAction.LEAVE_GROUP -> model.moveToShelf(book, book.shelf)
                    BookAction.TO_SHELF -> show(LibraryDialog.MoveBook(book))
                }
            }
        }
        is LibraryDialog.NewGroup -> TextDialog("Crear grupo", "Nuevo grupo", "Crear", close) {
            model.createGroup(dialog.book, it)
        }
        is LibraryDialog.PickGroup -> OptionsDialog(
            "Agregar a un grupo",
            model.content?.groups.orEmpty()
                .filter { it.shelf == dialog.book.shelf && it.uri != dialog.book.parent },
            { it.name }, close,
        ) { model.addToGroup(listOf(dialog.book), it) }
        is LibraryDialog.RenameGroup -> TextDialog("Renombrar grupo", dialog.group.name, "Guardar", close) {
            model.renameGroup(dialog.group, it)
        }
        is LibraryDialog.ColorGroup -> GroupColorDialog(model.colorOf(dialog.group), close) {
            model.colorGroup(dialog.group, it)
        }
        is LibraryDialog.AddBooks -> BookPickerDialog(dialog.group, model.content?.books.orEmpty(), close) {
            model.addToGroup(it, dialog.group)
        }
        is LibraryDialog.DissolveGroup -> AlertDialog(
            onDismissRequest = close,
            title = { Text("¿Desarmar ${dialog.group.name}?") },
            text = { Text("Los PDFs vuelven al estante. No se borra ninguno.") },
            confirmButton = {
                TextButton(onClick = { close(); model.dissolveGroup(dialog.group) }) { Text("Desarmar") }
            },
            dismissButton = { TextButton(onClick = close) { Text("Cancelar") } },
        )
        is LibraryDialog.RenameBook -> TextDialog("Cambiar nombre", dialog.book.title, "Guardar", close) {
            model.renameBook(dialog.book, it)
        }
        is LibraryDialog.MoveBook -> {
            val targets = (listOf("") + model.content?.shelves.orEmpty().map { it.name }) - dialog.book.shelf
            if (targets.isEmpty()) {
                LaunchedEffect(Unit) {
                    model.message = "Primero creá un estante desde el menú"
                    close()
                }
            } else {
                OptionsDialog("Mover a", targets, { it.ifEmpty { "Sueltos" } }, close) {
                    model.moveToShelf(dialog.book, it)
                }
            }
        }
        is LibraryDialog.RenameShelf -> TextDialog("Renombrar estante", dialog.shelf.name, "Guardar", close) {
            model.renameShelf(dialog.shelf, it)
        }
    }
}
