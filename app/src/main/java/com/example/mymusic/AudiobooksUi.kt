package com.example.mymusic

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

private val bookGold = bookAccent

@Composable internal fun chapterName(track: Track, index: Int): String {
    val number = chapterNumbers(track)
    return "${l("Chapter")} ${number.chapter ?: index + 1}" + (number.part?.let { " · ${l("Part")} $it" } ?: "")
}

@Composable fun AudiobooksScreen(books: List<Audiobook>, details: Map<String, BookDetails>, artwork: Map<String, String>, bookmarks: BookBookmarks,
    archive: BookArchive,
    selectedKey: String?, onSelect: (String?) -> Unit,
    onPlay: (Audiobook, Track, Long) -> Unit, onRefresh: suspend () -> Unit, modifier: Modifier = Modifier, inputEnabled: Boolean = true, playingId: Long? = null) {
    val saved by remember(bookmarks) { bookmarks.changes }.collectAsStateWithLifecycle(emptyMap())
    val finished by remember(archive) { archive.changes }.collectAsStateWithLifecycle(emptyList())
    val selected = books.firstOrNull { it.key == selectedKey }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BackHandler(selected != null && inputEnabled) { onSelect(null) }
    BackHandler(selected == null && searchOpen && inputEnabled) { searchOpen = false; query = "" }
    val continueBook: (Audiobook) -> Unit = { book ->
        val resume = bookResume(book, bookmarks.get(book.key))
        onPlay(book, resume.track, resume.positionMs)
    }
    AnimatedContent(selected?.key, modifier.fillMaxSize(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "bookshelf") { key ->
        val book = books.firstOrNull { it.key == key }
        if (book != null) {
            val info = details[book.key]
            val bookmark = saved[book.key]
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                item("book_header") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onSelect(null) }) { Icon(Icons.Default.ArrowBack, l("Back"), tint = bookGold) }
                        Text(l("Your bookshelf"), color = muted, fontSize = 13.sp)
                    }
                    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(bookGold.copy(alpha = .10f), Color.Transparent)))
                        .padding(horizontal = 24.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        BookCover(book, info, artwork, Modifier.width(150.dp).height(210.dp), moving = book.chapters.any { it.id == playingId })
                        Spacer(Modifier.height(22.dp))
                        Text(info?.title ?: book.title, color = white, fontFamily = FontFamily.Serif, fontSize = 29.sp,
                            lineHeight = 36.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        Text(info?.author?.ifBlank { book.author } ?: book.author.ifBlank { l("Unknown author") }, color = bookGold, fontSize = 14.sp)
                        Spacer(Modifier.height(12.dp))
                        Text("${pluralStringResource(R.plurals.book_chapters, book.chapters.size, book.chapters.size)} · ${bookDuration(book.durationMs)}", color = muted, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        RemainingLabel(book, bookmark)
                        Spacer(Modifier.height(20.dp))
                        BookPlayButton(bookmark, { continueBook(book) }, Modifier.fillMaxWidth())
                        if (bookmark != null) {
                            BookmarkCaption(book, bookmark, Modifier.padding(top = 10.dp))
                            TextButton(onClick = { onPlay(book, book.chapters.first(), 0) }) {
                                Icon(Icons.Default.Replay, null, Modifier.size(16.dp), tint = muted)
                                Spacer(Modifier.width(6.dp)); Text(l("Start over"), color = muted)
                            }
                        }
                    }
                    if (!info?.description.isNullOrBlank()) {
                        var expanded by remember(book.key) { mutableStateOf(false) }
                        Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                            Text(l("About the book"), color = bookGold, fontFamily = FontFamily.Serif, fontSize = 20.sp)
                            Spacer(Modifier.height(8.dp))
                            Text(info!!.description, color = muted, fontSize = 14.sp, lineHeight = 22.sp,
                                maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis)
                            TextButton(onClick = { expanded = !expanded }) { Text(l(if (expanded) "Collapse" else "Read more"), color = bookGold) }
                        }
                    }
                    if (info != null) {
                        val context = LocalContext.current
                        TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.sourceUrl))) },
                            modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text("${l("Book information")} · ${info.source}", color = muted, fontSize = 11.sp)
                            Spacer(Modifier.width(6.dp)); Icon(Icons.Default.OpenInNew, null, Modifier.size(12.dp), tint = muted)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(l("Chapters"), color = white, fontFamily = FontFamily.Serif, fontSize = 25.sp, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.PlaylistPlay, null, tint = bookGold)
                    }
                }
                itemsIndexed(book.chapters, key = { _, chapter -> chapter.id }, contentType = { _, _ -> "chapter" }) { index, chapter ->
                    val current = bookmark?.trackId == chapter.id
                    val read = chapterCompleted(book, bookmark, chapter.id)
                    val rowColor by animateColorAsState(if (current) bookGold.copy(alpha = .09f) else Color.Transparent, tween(220), label = "chapter selection")
                    Row(Modifier.fillMaxWidth().background(rowColor)
                        .clickable { onPlay(book, chapter, 0) }.padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("%02d".format(index + 1), color = if (current) bookGold else muted.copy(alpha = .6f), fontSize = 12.sp,
                            modifier = Modifier.width(38.dp))
                        Column(Modifier.weight(1f)) {
                            Text(chapterName(chapter, index), color = if (current) bookGold else white, fontSize = 16.sp)
                            Text((if (read) l("Listened") + " · " else "") + formatTime(chapter.durationMs),
                                color = if (read) bookGold.copy(alpha = .7f) else muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                        IconButton(onClick = { bookmarks.setChapterCompleted(book, chapter.id, !read) }, modifier = Modifier.size(40.dp)) {
                            AnimatedContent(read, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) }, label = "read chapter") { done ->
                                Icon(if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    l(if (done) "Mark as unlistened" else "Mark as listened"), tint = if (done) bookGold else muted.copy(alpha = .45f), modifier = Modifier.size(20.dp))
                            }
                        }
                        Icon(if (current) Icons.Default.Bookmark else Icons.Default.PlayArrow, l("Play"), tint = bookGold, modifier = Modifier.size(20.dp))
                    }
                    ConceptDivider(Modifier.padding(horizontal = 24.dp))
                }
            }
        } else {
            val visible = remember(books, details, query) { books.filter { book ->
                val info = details[book.key]
                query.isBlank() || listOf(book.title, book.author, info?.title.orEmpty(), info?.author.orEmpty()).any { it.contains(query, true) }
            } }
            val recent = remember(books, saved) { books.asSequence().filter { saved[it.key]?.completed == false }
                .maxByOrNull { saved[it.key]?.updatedAt ?: 0 } }
            val localKeys = remember(books) { books.mapTo(hashSetOf()) { it.key } }
            val archiveMatches = remember(finished, query) {
                finished.filter { query.isBlank() || it.title.contains(query, true) || it.author.contains(query, true) }
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                item("shelf_header") {
                    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp)) {
                        Row(Modifier.heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(l("Audiobooks"), color = white, fontFamily = headingFont, fontWeight = FontWeight.Bold,
                                fontSize = 29.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) query = "" }) {
                                Icon(Icons.Default.Search, l("Search books and authors"), tint = white)
                            }
                            IconButton(onClick = {
                                if (!refreshing) scope.launch { refreshing = true; try { onRefresh() } finally { refreshing = false } }
                            }, enabled = !refreshing) {
                                if (refreshing) CircularProgressIndicator(Modifier.size(18.dp), color = accent, strokeWidth = 2.dp)
                                else Icon(Icons.Default.Refresh, l("Refresh book information"), tint = white)
                            }
                        }
                        if (searchOpen) OutlinedTextField(query, { query = it }, singleLine = true,
                            placeholder = { Text(l("Search books and authors")) },
                            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp, end = 8.dp))
                    }
                    if (visible.isNotEmpty() && query.isBlank()) {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(visible, key = { it.key }) { entry ->
                                BookCover(entry, details[entry.key], artwork, Modifier.width(136.dp).height(194.dp)
                                    .clickable(onClickLabel = l("Open book")) { onSelect(entry.key) }
                                    .semantics { contentDescription = details[entry.key]?.title ?: entry.title })
                            }
                        }
                    }
                }
                item("resume_book") {
                    if (recent != null && query.isBlank()) {
                        Text(l("Pick up where you left off"), color = white, fontFamily = headingFont, fontWeight = FontWeight.SemiBold,
                            fontSize = 21.sp, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp))
                        BookCard(recent, details[recent.key], artwork, saved[recent.key], { onSelect(recent.key) }, { continueBook(recent) }, featured = true, playingId = playingId)
                    }
                }
                if (archiveMatches.isNotEmpty() || query.isBlank()) item("finished_shelf") {
                    FinishedBooksShelf(archiveMatches, localKeys, onSelect)
                }
                item("all_books") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(l("All books"), color = white, fontFamily = headingFont, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, modifier = Modifier.weight(1f))
                        Text("${books.size}", color = muted, fontSize = 13.sp)
                    }
                }
                val listed = if (query.isBlank()) visible.filterNot { it.key == recent?.key } else visible
                items(listed, key = { it.key }, contentType = { "book_folder" }) { entry ->
                    BookCard(entry, details[entry.key], artwork, saved[entry.key], { onSelect(entry.key) }, { continueBook(entry) }, playingId = playingId)
                }
                if (books.isEmpty()) item("empty") {
                    Column(Modifier.padding(24.dp)) {
                        Icon(Icons.Default.FolderOpen, null, tint = bookGold, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(16.dp))
                        Text(l("Every book has its place"), color = white, fontFamily = FontFamily.Serif, fontSize = 23.sp)
                        Spacer(Modifier.height(10.dp))
                        Text(l("Put each book in its own folder inside Audiobooks or Аудиокниги, then rescan the library. Chapters will appear together."),
                            color = muted, fontSize = 14.sp, lineHeight = 22.sp)
                    }
                } else if (visible.isEmpty() && archiveMatches.isEmpty()) item("no_matches") {
                    Text(l("No matching books"), color = muted, modifier = Modifier.padding(24.dp))
                }
            }
        }
    }
}

@Composable private fun BookCard(book: Audiobook, details: BookDetails?, artwork: Map<String, String>, bookmark: BookBookmark?, onOpen: () -> Unit,
    onResume: () -> Unit, featured: Boolean = false, playingId: Long? = null) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .975f else 1f, tween(160), label = "book press")
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp))
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .background(if (featured) raised else panel)) {
        Row(Modifier.fillMaxWidth().clickable(interactionSource = interactions, indication = LocalIndication.current, onClick = onOpen).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            BookCover(book, details, artwork, Modifier.width(74.dp).height(104.dp), moving = book.chapters.any { it.id == playingId })
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(details?.title ?: book.title, color = white, fontFamily = headingFont, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(details?.author?.ifBlank { book.author } ?: book.author.ifBlank { l("Unknown author") }, color = bookGold, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Text("${pluralStringResource(R.plurals.book_chapters, book.chapters.size, book.chapters.size)} · ${bookDuration(book.durationMs)}", color = muted, fontSize = 11.sp)
                Spacer(Modifier.height(7.dp))
                RemainingLabel(book, bookmark)
            }
            Icon(Icons.Default.ChevronRight, l("Open book"), tint = bookGold, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            if (bookmark != null) {
                LinearProgressIndicator(progress = { bookProgress(book, bookmark) }, modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)),
                    color = accent, trackColor = muted.copy(alpha = .25f))
                BookmarkCaption(book, bookmark, Modifier.padding(vertical = 10.dp))
            }
            BookPlayButton(bookmark, onResume, Modifier.fillMaxWidth())
        }
    }
}

@Composable private fun BookPlayButton(bookmark: BookBookmark?, onPlay: () -> Unit, modifier: Modifier) {
    Button(onClick = onPlay, modifier = modifier.heightIn(min = 46.dp), shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = MaterialTheme.colorScheme.onPrimary)) {
        Icon(if (bookmark?.completed == true) Icons.Default.Replay else Icons.Default.PlayArrow, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(l(if (bookmark == null) "Start listening" else if (bookmark.completed) "Listen again" else "Continue listening"), fontWeight = FontWeight.SemiBold)
    }
}

@Composable private fun BookmarkCaption(book: Audiobook, bookmark: BookBookmark, modifier: Modifier = Modifier) {
    val index = book.chapters.indexOfFirst { it.id == bookmark.trackId }
    val label = if (bookmark.completed) l("Finished") else if (index < 0) l("Chapter unavailable. Start from the beginning.")
        else "${chapterName(book.chapters[index], index)} · ${formatTime(bookmark.positionMs)}"
    Text(label, color = muted, fontSize = 11.sp, modifier = modifier, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable private fun bookDuration(ms: Long): String = when {
    ms >= 3600000 -> stringResource(R.string.book_hours_minutes, ms / 3600000, ms / 60000 % 60)
    ms < 60000 -> formatTime(ms)
    else -> stringResource(R.string.book_minutes, ms / 60000)
}

@Composable private fun RemainingLabel(book: Audiobook, bookmark: BookBookmark?) {
    val remaining = bookRemainingMs(book, bookmark)
    Text(if (bookmark?.completed == true) l("Finished") else "${l("Time remaining")} · ${bookTime(remaining)}",
        color = bookGold.copy(alpha = .8f), fontSize = 11.sp)
}

@Composable private fun BookCover(book: Audiobook, details: BookDetails?, artwork: Map<String, String>, modifier: Modifier, moving: Boolean = false) {
    val colors = listOf(Color(0xFF35504E), Color(0xFF603F45), Color(0xFF3D4566), Color(0xFF685238))
    val color = colors[(book.key.hashCode() and Int.MAX_VALUE) % colors.size]
    Box(modifier.then(bookPlaybackMotion(moving)).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 9.dp, bottomEnd = 9.dp, bottomStart = 3.dp))
        .background(Brush.horizontalGradient(listOf(color.copy(alpha = .5f), color, color)))) {
        Column(Modifier.fillMaxSize().padding(start = 13.dp, end = 8.dp, top = 13.dp, bottom = 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text((details?.author ?: book.author).uppercase(), color = bookGold.copy(alpha = .8f), fontSize = 7.sp, maxLines = 2)
            Text(details?.title ?: book.title, color = Color(0xFFF4E5CA), fontFamily = FontFamily.Serif, fontSize = 14.sp, lineHeight = 18.sp,
                maxLines = 5, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.AutoStories, null, tint = bookGold.copy(alpha = .7f), modifier = Modifier.size(18.dp))
        }
        var failed by remember(details?.coverUri, book.chapters.firstOrNull()?.artUri) { mutableStateOf(false) }
        val art = bookCoverUri(book, details, artwork)
        // Reset a failed local illustration request when its cached file becomes available.
        LaunchedEffect(art) { failed = false }
        if (art != null && !failed) AsyncImage(art, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(), onError = { failed = true })
        Box(Modifier.fillMaxHeight().width(7.dp).background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .35f), Color.Transparent))))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun FinishedBooksShelf(books: List<ArchivedBook>, localKeys: Set<String>, onOpen: (String) -> Unit) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val motion = LocalVisualMotion.current
    val newest = books.firstOrNull()?.key
    var previousNewest by remember { mutableStateOf(newest) }
    var arrivingKey by remember { mutableStateOf<String?>(null) }
    val arrival = remember { Animatable(1f) }
    LaunchedEffect(newest, motion) {
        val changed = newest != null && previousNewest != newest
        previousNewest = newest
        arrivingKey = if (motion && changed) newest else null
        if (arrivingKey != null) {
            arrival.snapTo(0f)
            arrival.animateTo(1f, spring(dampingRatio = .65f, stiffness = 330f))
            arrivingKey = null
        }
    }
    val canMoveBack by remember { derivedStateOf { state.canScrollBackward } }
    val canMoveForward by remember { derivedStateOf { state.canScrollForward } }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(l("Finished bookshelf"), Modifier.weight(1f), color = white, fontFamily = headingFont,
                fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            if (books.size > 1) {
                val move: (Int) -> Unit = { direction ->
                    scope.launch {
                        val target = (state.firstVisibleItemIndex + direction).coerceIn(books.indices)
                        if (motion) state.animateScrollToItem(target) else state.scrollToItem(target)
                    }
                }
                IconButton(onClick = { move(-1) }, enabled = canMoveBack) {
                    Icon(Icons.Default.ChevronLeft, l("Previous books"))
                }
                IconButton(onClick = { move(1) }, enabled = canMoveForward) {
                    Icon(Icons.Default.ChevronRight, l("Next books"))
                }
            }
        }
        if (books.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(77.dp)
                .clip(RoundedCornerShape(12.dp)).bookshelfFrame(55.dp)) {
                Text(l("Finished books will appear here"), color = Color(0xFFE0D6CA), fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 13.dp, vertical = 16.dp))
            }
            return@Column
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp)).bookshelfFrame(192.dp)) {
            LazyRow(state = state,
                flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(books, key = { it.key }, contentType = { "archived_cover" }) { book ->
                    val available = book.key in localKeys
                    val placement = if (motion) Modifier.animateItem(fadeInSpec = tween(220), placementSpec = tween(280)) else Modifier
                    Column(placement.width(126.dp).then(if (available) Modifier.clickable { onOpen(book.key) } else Modifier)) {
                        Box(Modifier.fillMaxWidth().height(170.dp).graphicsLayer {
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1f)
                            val distance = if (motion && state.isScrollInProgress) {
                                val info = state.layoutInfo
                                val item = info.visibleItemsInfo.firstOrNull { it.key == book.key }
                                val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                                if (item == null || center <= 0f) 0f
                                else ((item.offset + item.size / 2f - center) / center).coerceIn(-1f, 1f)
                            } else 0f
                            val drop = if (arrivingKey == book.key) (1f - arrival.value) else 0f
                            rotationY = distance * -10f
                            rotationZ = distance * 3f - drop * 3f
                            translationY = -drop * 20.dp.toPx()
                            cameraDistance = 900.dp.toPx()
                        }.clip(RoundedCornerShape(topStart = 4.dp, topEnd = 8.dp, bottomEnd = 6.dp, bottomStart = 4.dp))
                            .background(Color(0xFF293C55)), contentAlignment = Alignment.Center) {
                            if (book.cover == null) Icon(Icons.Default.AutoStories, null, tint = Color(0xFFDCE6FA), modifier = Modifier.size(36.dp))
                            else AsyncImage(book.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(10.dp)
                                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .7f),
                                    Color.White.copy(alpha = .14f), Color.Black.copy(alpha = .18f), Color.Transparent))))
                            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(2.dp)
                                .background(Color.White.copy(alpha = .23f)))
                            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                                .background(Color.Black.copy(alpha = .44f)))
                        }
                        Spacer(Modifier.height(15.dp))
                        Text(book.title, color = white, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (book.author.isNotBlank()) Text(book.author, color = muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!available) Text(l("Audio removed"), color = muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

private fun Modifier.bookshelfFrame(boardHeight: androidx.compose.ui.unit.Dp) = drawWithCache {
    val boardY = boardHeight.toPx()
    val lip = 14.dp.toPx()
    val post = 4.dp.toPx()
    val backing = Brush.verticalGradient(listOf(Color(0xFF221915), Color(0xFF32241E), Color(0xFF1C1512)),
        endY = boardY)
    val wood = Brush.verticalGradient(
        0f to Color(0xFF946249), .16f to Color(0xFF714B38), .77f to Color(0xFF503425), 1f to Color(0xFF311F18),
        startY = boardY, endY = boardY + lip)
    val shadow = Brush.verticalGradient(listOf(Color.Black.copy(alpha = .52f), Color.Transparent),
        startY = boardY + lip, endY = boardY + lip + 6.dp.toPx())
    onDrawBehind {
        drawRect(backing, size = Size(size.width, boardY))
        drawRect(Color(0xFF513426), size = Size(post, boardY))
        drawRect(Color(0xFF513426), topLeft = Offset(size.width - post, 0f), size = Size(post, boardY))
        drawRect(wood, topLeft = Offset(0f, boardY), size = Size(size.width, lip))
        drawRect(shadow, topLeft = Offset(0f, boardY + lip), size = Size(size.width, 6.dp.toPx()))
        repeat(5) { line ->
            val y = boardY + lip * (.24f + line * .12f)
            drawLine(Color(0xFFB98868).copy(alpha = .12f), Offset(size.width * (line % 3) * .12f, y),
                Offset(size.width * (.72f + line % 3 * .13f), y + .5.dp.toPx()), .65.dp.toPx())
        }
    }
}
