package com.example.baulito

import androidx.compose.ui.platform.LocalConfiguration
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = LocalLibraryStorage(this)
        val initialWidgetBookId = intent?.getStringExtra(BookWidgetProvider.EXTRA_OPEN_BOOK_ID)

        setContent {
            ExpressiveReaderTheme {
                var books by remember { mutableStateOf(storage.loadBooks()) }
                var wishlist by remember { mutableStateOf(storage.loadWishlist()) }
                var tags by remember { mutableStateOf(storage.loadTags()) }
                var activeBook by remember {
                    mutableStateOf(
                        if (initialWidgetBookId != null) books.find { it.id == initialWidgetBookId } else null
                    )
                }

                fun updateLibrary(newList: List<PdfBook>) {
                    books = newList
                    storage.saveBooks(newList)
                    BookWidgetProvider.notifyWidgetUpdate(this)
                }

                fun updateWishlist(newList: List<WishlistBook>) {
                    wishlist = newList
                    storage.saveWishlist(newList)
                }

                fun updateTags(newTags: List<BookTag>) {
                    tags = newTags
                    storage.saveTags(newTags)
                }

                fun openBookAndBumpRecent(selected: PdfBook) {
                    val now = System.currentTimeMillis()
                    val updatedBook = selected.copy(addedTimestamp = now)
                    val updatedList = books.map { if (it.id == selected.id) updatedBook else it }
                    updateLibrary(updatedList)
                    activeBook = updatedBook
                }

                LaunchedEffect(initialWidgetBookId) {
                    if (initialWidgetBookId != null) {
                        books.find { it.id == initialWidgetBookId }?.let { widgetBook ->
                            openBookAndBumpRecent(widgetBook)
                        }
                    }
                }

                val currentActive = activeBook
                if (currentActive != null) {
                    PdfViewerScreen(
                        book = currentActive,
                        onBack = { activeBook = null },
                        onProgressUpdated = { page, total, completed ->
                            val updatedList = books.map {
                                if (it.id == currentActive.id) {
                                    val newStatus = when {
                                        completed -> ReadingStatus.COMPLETED
                                        page > 0 -> ReadingStatus.READING
                                        else -> it.safeStatus
                                    }
                                    val updated = it.copy(
                                        currentPage = page,
                                        totalPages = total,
                                        status = newStatus
                                    )
                                    activeBook = updated
                                    updated
                                } else it
                            }
                            updateLibrary(updatedList)

                            if (completed) {
                                updateWishlist(wishlist.map { w ->
                                    if (w.linkedBookId == currentActive.id) w.copy(isChecked = true) else w
                                })
                            }
                        },
                        onHighlightsUpdated = { updatedHighlights ->
                            val updatedList = books.map {
                                if (it.id == currentActive.id) {
                                    val updated = it.copy(highlights = updatedHighlights)
                                    activeBook = updated
                                    updated
                                } else it
                            }
                            updateLibrary(updatedList)
                        },
                        onBookmarksUpdated = { updatedBookmarks ->
                            val updatedList = books.map {
                                if (it.id == currentActive.id) {
                                    val updated = it.copy(bookmarkedPages = updatedBookmarks)
                                    activeBook = updated
                                    updated
                                } else it
                            }
                            updateLibrary(updatedList)
                        },
                        onNotebookUpdated = { updatedStrokes, updatedPattern ->
                            val updatedList = books.map {
                                if (it.id == currentActive.id) {
                                    val updated = it.copy(
                                        notebookStrokes = updatedStrokes,
                                        notebookPattern = updatedPattern
                                    )
                                    activeBook = updated
                                    updated
                                } else it
                            }
                            updateLibrary(updatedList)
                        }
                    )
                } else {
                    MainHomeScreen(
                        books = books,
                        wishlist = wishlist,
                        tags = tags,
                        onAddBooks = { newBooks ->
                            var updatedWish = wishlist
                            val enrichedBooks = newBooks.mapIndexed { idx, newBook ->
                                val normalizedNew = newBook.title.trim().lowercase()
                                var inheritedAuthor = ""
                                var inheritedTags = emptyList<String>()
                                updatedWish = updatedWish.map { w ->
                                    if ((w.linkedBookId == null && w.title.trim().lowercase().contains(normalizedNew)) ||
                                        (w.linkedBookId == null && normalizedNew.contains(w.title.trim().lowercase()))
                                    ) {
                                        if (w.safeAuthorOrNote.isNotBlank()) inheritedAuthor = w.safeAuthorOrNote
                                        if (w.safeTagIds.isNotEmpty()) inheritedTags = w.safeTagIds
                                        w.copy(linkedBookId = newBook.id)
                                    } else w
                                }
                                newBook.copy(
                                    author = inheritedAuthor.ifBlank { newBook.safeAuthor },
                                    tagIds = inheritedTags.ifEmpty { newBook.safeTagIds },
                                    addedTimestamp = System.currentTimeMillis() + (newBooks.size - idx)
                                )
                            }
                            updateWishlist(updatedWish)
                            updateLibrary(enrichedBooks + books)
                        },
                        onSelectBook = { selected -> openBookAndBumpRecent(selected) },
                        onEditBook = { editedBook ->
                            updateLibrary(books.map { if (it.id == editedBook.id) editedBook else it })
                            updateWishlist(wishlist.map { w ->
                                if (w.linkedBookId == editedBook.id) {
                                    w.copy(
                                        title = editedBook.title,
                                        authorOrNote = editedBook.safeAuthor.ifBlank { w.safeAuthorOrNote }
                                    )
                                } else w
                            })
                        },
                        onDeleteBook = { book ->
                            PdfCoverManager.deleteCover(this, book.id)
                            updateLibrary(books.filterNot { it.id == book.id })
                            updateWishlist(wishlist.map { w ->
                                if (w.linkedBookId == book.id) w.copy(linkedBookId = null) else w
                            })
                        },
                        onAddWishlist = { item -> updateWishlist(listOf(item) + wishlist) },
                        onUpdateWishlist = { updatedItem ->
                            updateWishlist(wishlist.map { if (it.id == updatedItem.id) updatedItem else it })
                            val linkedId = updatedItem.linkedBookId
                            if (linkedId != null) {
                                updateLibrary(books.map { b ->
                                    if (b.id == linkedId) {
                                        b.copy(
                                            title = updatedItem.title,
                                            author = updatedItem.safeAuthorOrNote
                                        )
                                    } else b
                                })
                            }
                        },
                        onDeleteWishlist = { item ->
                            PdfCoverManager.deleteCover(this, item.id)
                            updateWishlist(wishlist.filterNot { it.id == item.id })
                        },
                        onImportAndLinkPdf = { newBook, wishItemId ->
                            val targetWish = wishlist.find { it.id == wishItemId }
                            val enrichedBook = if (targetWish != null) {
                                newBook.copy(
                                    title = targetWish.title.ifBlank { newBook.title },
                                    author = targetWish.safeAuthorOrNote,
                                    tagIds = targetWish.safeTagIds,
                                    addedTimestamp = System.currentTimeMillis()
                                )
                            } else newBook.copy(addedTimestamp = System.currentTimeMillis())

                            updateLibrary(listOf(enrichedBook) + books)
                            updateWishlist(wishlist.map { w ->
                                if (w.id == wishItemId) w.copy(linkedBookId = enrichedBook.id) else w
                            })
                        },
                        onCreateTag = { newTag -> updateTags(tags + newTag) },
                        onDeleteTag = { tagToDelete ->
                            updateTags(tags.filterNot { it.id == tagToDelete.id })
                            updateLibrary(books.map { b ->
                                b.copy(tagIds = b.safeTagIds.filterNot { it == tagToDelete.id })
                            })
                            updateWishlist(wishlist.map { w ->
                                w.copy(tagIds = w.safeTagIds.filterNot { it == tagToDelete.id })
                            })
                        }
                    )
                }
            }
        }
    }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val isDown = event.action == android.view.KeyEvent.ACTION_DOWN
        val isUp = event.action == android.view.KeyEvent.ACTION_UP
        if ((isDown || isUp) && StylusHardwareButtonLatch.onKeyEvent(event.keyCode, isDown)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        StylusHardwareButtonLatch.onMotionEvent(event)
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) {
            StylusHardwareButtonLatch.releaseAll()
        }
    }
}

@Composable
fun ItemCoverImage(
    itemId: String,
    title: String,
    uriString: String = "",
    version: Long = 0L,
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var coverBitmap by remember(itemId, uriString, version) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(itemId, uriString, version) {
        coverBitmap = PdfCoverManager.getOrCreateCover(
            context = context,
            itemId = itemId,
            uriString = uriString,
            version = version
        )
    }

    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.secondaryContainer
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        val bmp = coverBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Carátula de $title",
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MenuBook,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainHomeScreen(
    books: List<PdfBook>,
    wishlist: List<WishlistBook>,
    tags: List<BookTag>,
    onAddBooks: (List<PdfBook>) -> Unit,
    onSelectBook: (PdfBook) -> Unit,
    onEditBook: (PdfBook) -> Unit,
    onDeleteBook: (PdfBook) -> Unit,
    onAddWishlist: (WishlistBook) -> Unit,
    onUpdateWishlist: (WishlistBook) -> Unit,
    onDeleteWishlist: (WishlistBook) -> Unit,
    onImportAndLinkPdf: (PdfBook, String) -> Unit,
    onCreateTag: (BookTag) -> Unit,
    onDeleteTag: (BookTag) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableIntStateOf(0) }
    var showAddWishDialog by remember { mutableStateOf(false) }
    var showManageTagsDialog by remember { mutableStateOf(false) }

    var selectedPdfForOptions by remember { mutableStateOf<PdfBook?>(null) }
    var selectedWishForOptions by remember { mutableStateOf<WishlistBook?>(null) }

    var editingPdfBook by remember { mutableStateOf<PdfBook?>(null) }
    var editingWishBook by remember { mutableStateOf<WishlistBook?>(null) }
    var linkingWishItem by remember { mutableStateOf<WishlistBook?>(null) }
    var pendingWishIdForImport by remember { mutableStateOf<String?>(null) }

    var coverTargetId by remember { mutableStateOf<String?>(null) }
    var coverTargetIsWishlist by remember { mutableStateOf(false) }
    var selectedGalleryUriForCrop by remember { mutableStateOf<Uri?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedGalleryUriForCrop = uri
        } else {
            coverTargetId = null
        }
    }

    fun launchCoverPicker(targetId: String, isWishlist: Boolean) {
        coverTargetId = targetId
        coverTargetIsWishlist = isWishlist
        galleryPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val multiplePdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val importedBooks = uris.map { uri ->
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                val title = getFileName(context, uri) ?: "Documento sin título"
                PdfBook(title = title.removeSuffix(".pdf"), uriString = uri.toString())
            }
            onAddBooks(importedBooks)
        }
    }

    val singlePdfPickerForLink = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
                e.printStackTrace()
            }
            val title = getFileName(context, it) ?: "Documento sin título"
            val newBook = PdfBook(title = title.removeSuffix(".pdf"), uriString = it.toString())
            val targetWishId = pendingWishIdForImport
            if (targetWishId != null) {
                onImportAndLinkPdf(newBook, targetWishId)
                pendingWishIdForImport = null
            } else {
                onAddBooks(listOf(newBook))
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            ExpressiveFloatingBottomBar(
                currentTab = currentTab,
                onTabSelected = { currentTab = it },
                onPrimaryActionClick = {
                    if (currentTab == 0) {
                        multiplePdfPicker.launch(arrayOf("application/pdf"))
                    } else {
                        showAddWishDialog = true
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
        ) {
            if (currentTab == 0) {
                PdfLibraryTab(
                    books = books,
                    tags = tags,
                    onSelectBook = onSelectBook,
                    onLongPressBook = { book -> selectedPdfForOptions = book },
                    onEditBook = onEditBook,
                    onOpenTagManager = { showManageTagsDialog = true }
                )
            } else {
                WishlistTab(
                    wishlist = wishlist,
                    books = books,
                    tags = tags,
                    onToggleCheck = { item ->
                        onUpdateWishlist(item.copy(isChecked = !item.isChecked))
                    },
                    onOpenLinkedBook = { pdfBook -> onSelectBook(pdfBook) },
                    onLongPressItem = { item -> selectedWishForOptions = item },
                    onOpenLinkDialog = { item -> linkingWishItem = item },
                    onOpenTagManager = { showManageTagsDialog = true }
                )
            }
        }
    }

    selectedPdfForOptions?.let { book ->
        val freshBook = books.find { it.id == book.id } ?: book
        BookOptionsBottomSheet(
            title = freshBook.title,
            subtitle = freshBook.safeAuthor,
            currentStatus = freshBook.safeStatus,
            isFavorite = freshBook.isFavorite,
            allTags = tags,
            assignedTagIds = freshBook.safeTagIds,
            onDismiss = { selectedPdfForOptions = null },
            onToggleFavorite = {
                onEditBook(freshBook.copy(isFavorite = !freshBook.isFavorite))
                selectedPdfForOptions = null
            },
            onChangeStatus = { newStatus ->
                onEditBook(freshBook.copy(status = newStatus))
                selectedPdfForOptions = null
            },
            onEditMetadata = {
                selectedPdfForOptions = null
                editingPdfBook = freshBook
            },
            onChangeCover = {
                selectedPdfForOptions = null
                launchCoverPicker(freshBook.id, isWishlist = false)
            },
            onToggleTag = { tagId ->
                val current = freshBook.safeTagIds
                val updatedTags = if (tagId in current) current - tagId else current + tagId
                onEditBook(freshBook.copy(tagIds = updatedTags))
            },
            onOpenTagManager = {
                selectedPdfForOptions = null
                showManageTagsDialog = true
            },
            onDelete = {
                selectedPdfForOptions = null
                onDeleteBook(freshBook)
            }
        )
    }

    selectedWishForOptions?.let { wish ->
        val freshWish = wishlist.find { it.id == wish.id } ?: wish
        val linkedPdf = books.find { it.id == freshWish.linkedBookId }
        val hasOwnCover = PdfCoverManager.hasCoverFile(context, freshWish.id)

        WishlistOptionsBottomSheet(
            item = freshWish,
            linkedPdf = linkedPdf,
            hasOwnCover = hasOwnCover,
            allTags = tags,
            onDismiss = { selectedWishForOptions = null },
            onEditMetadata = {
                selectedWishForOptions = null
                editingWishBook = freshWish
            },
            onChangeCover = {
                selectedWishForOptions = null
                launchCoverPicker(freshWish.id, isWishlist = true)
            },
            onRemoveOwnCover = {
                PdfCoverManager.deleteCover(context, freshWish.id)
                onUpdateWishlist(freshWish.copy(coverUpdatedAt = System.currentTimeMillis()))
                selectedWishForOptions = null
            },
            onLinkOrUnlinkPdf = {
                selectedWishForOptions = null
                if (linkedPdf != null) {
                    onUpdateWishlist(freshWish.copy(linkedBookId = null))
                } else {
                    linkingWishItem = freshWish
                }
            },
            onToggleTag = { tagId ->
                val current = freshWish.safeTagIds
                val updatedTags = if (tagId in current) current - tagId else current + tagId
                onUpdateWishlist(freshWish.copy(tagIds = updatedTags))
            },
            onOpenTagManager = {
                selectedWishForOptions = null
                showManageTagsDialog = true
            },
            onDelete = {
                selectedWishForOptions = null
                onDeleteWishlist(freshWish)
            }
        )
    }

    val cropUri = selectedGalleryUriForCrop
    val targetId = coverTargetId
    if (cropUri != null && targetId != null) {
        CoverCropperDialog(
            imageUri = cropUri,
            onDismiss = {
                selectedGalleryUriForCrop = null
                coverTargetId = null
            },
            onCropConfirmed = { croppedBitmap ->
                scope.launch {
                    val saved = PdfCoverManager.saveCustomCover(context, targetId, croppedBitmap)
                    if (saved) {
                        val now = System.currentTimeMillis()
                        if (coverTargetIsWishlist) {
                            wishlist.find { it.id == targetId }?.let {
                                onUpdateWishlist(it.copy(coverUpdatedAt = now))
                            }
                        } else {
                            books.find { it.id == targetId }?.let {
                                onEditBook(it.copy(coverUpdatedAt = now))
                            }
                        }
                    }
                    selectedGalleryUriForCrop = null
                    coverTargetId = null
                }
            }
        )
    }

    if (showAddWishDialog) {
        AddWishlistItemDialog(
            libraryBooks = books,
            existingWishlist = wishlist,
            onDismiss = { showAddWishDialog = false },
            onAddNewManual = { title, author ->
                onAddWishlist(WishlistBook(title = title, authorOrNote = author))
                showAddWishDialog = false
            },
            onAddFromLibrary = { pdfBook ->
                onAddWishlist(
                    WishlistBook(
                        title = pdfBook.title,
                        authorOrNote = pdfBook.safeAuthor,
                        isChecked = pdfBook.safeStatus == ReadingStatus.COMPLETED,
                        linkedBookId = pdfBook.id,
                        tagIds = pdfBook.safeTagIds
                    )
                )
                showAddWishDialog = false
            }
        )
    }

    editingPdfBook?.let { bookToEdit ->
        BookMetadataDialog(
            dialogTitle = "Editar libro",
            initialTitle = bookToEdit.title,
            initialAuthor = bookToEdit.safeAuthor,
            authorLabel = "Autor(es)",
            confirmLabel = "Actualizar",
            onDismiss = { editingPdfBook = null },
            onConfirm = { newTitle, newAuthor ->
                onEditBook(bookToEdit.copy(title = newTitle, author = newAuthor))
                editingPdfBook = null
            }
        )
    }

    editingWishBook?.let { wishToEdit ->
        BookMetadataDialog(
            dialogTitle = "Editar recomendación",
            initialTitle = wishToEdit.title,
            initialAuthor = wishToEdit.safeAuthorOrNote,
            authorLabel = "Autor(es) o nota",
            confirmLabel = "Actualizar",
            onDismiss = { editingWishBook = null },
            onConfirm = { newTitle, newAuthor ->
                onUpdateWishlist(wishToEdit.copy(title = newTitle, authorOrNote = newAuthor))
                editingWishBook = null
            }
        )
    }

    linkingWishItem?.let { wishItem ->
        LinkPdfDialog(
            wishItem = wishItem,
            availableBooks = books,
            onDismiss = { linkingWishItem = null },
            onSelectExistingPdf = { selectedPdf ->
                onUpdateWishlist(wishItem.copy(linkedBookId = selectedPdf.id))
                linkingWishItem = null
            },
            onImportNewPdf = {
                pendingWishIdForImport = wishItem.id
                linkingWishItem = null
                singlePdfPickerForLink.launch(arrayOf("application/pdf"))
            }
        )
    }

    if (showManageTagsDialog) {
        ManageTagsDialog(
            tags = tags,
            onDismiss = { showManageTagsDialog = false },
            onCreateTag = onCreateTag,
            onDeleteTag = onDeleteTag
        )
    }
}

@Composable
fun ExpressiveFloatingBottomBar(
    currentTab: Int,
    onTabSelected: (Int) -> Unit,
    onPrimaryActionClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val navItems = listOf(
                    Triple(0, "Biblioteca", Icons.Rounded.AutoStories),
                    Triple(1, "Por Leer", Icons.Rounded.Checklist)
                )

                navItems.forEach { (index, label, icon) ->
                    val selected = currentTab == index
                    val bgColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy),
                        label = "navBg"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "navContent"
                    )

                    Surface(
                        onClick = { onTabSelected(index) },
                        shape = RoundedCornerShape(20.dp),
                        color = bgColor
                    ) {
                        Row(
                            modifier = Modifier
                                .animateContentSize(
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy)
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = contentColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = contentColor
                            )
                        }
                    }
                }
            }
        }

        Surface(
            onClick = onPrimaryActionClick,
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shadowElevation = 8.dp,
            modifier = Modifier.size(58.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (currentTab == 0) Icons.Rounded.UploadFile else Icons.Rounded.Add,
                    contentDescription = if (currentTab == 0) "Importar PDFs" else "Añadir libro",
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
fun PdfLibraryTab(
    books: List<PdfBook>,
    tags: List<BookTag>,
    onSelectBook: (PdfBook) -> Unit,
    onLongPressBook: (PdfBook) -> Unit,
    onEditBook: (PdfBook) -> Unit,
    onOpenTagManager: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val isExpandedScreen = configuration.screenWidthDp >= 600

    var selectedStatus by remember { mutableStateOf<ReadingStatus?>(null) }
    var selectedTagId by remember { mutableStateOf<String?>(null) }
    var selectedAuthor by remember { mutableStateOf<String?>(null) }
    var sortOption by remember { mutableStateOf(LibrarySortOption.RECENT) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showAuthorMenu by remember { mutableStateOf(false) }

    val distinctAuthors = remember(books) {
        books.map { it.safeAuthor.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val filteredAndSortedBooks = remember(books, selectedStatus, selectedTagId, selectedAuthor, sortOption) {
        val filtered = books.filter { book ->
            val matchStatus = selectedStatus == null || book.safeStatus == selectedStatus
            val matchTag = selectedTagId == null || selectedTagId in book.safeTagIds
            val matchAuthor = selectedAuthor == null || book.safeAuthor.trim().equals(selectedAuthor, ignoreCase = true)
            matchStatus && matchTag && matchAuthor
        }
        when (sortOption) {
            LibrarySortOption.RECENT -> filtered.sortedByDescending { it.addedTimestamp }
            LibrarySortOption.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
            LibrarySortOption.AUTHOR_ASC -> filtered.sortedWith(
                compareBy({ it.safeAuthor.isBlank() }, { it.safeAuthor.lowercase() }, { it.title.lowercase() })
            )
        }
    }

    val favoriteBooks = remember(books) {
        books.filter { it.isFavorite }
    }

    val currentReading = remember(books) {
        books.firstOrNull { it.safeStatus == ReadingStatus.READING }
    }

    val readingCount = remember(books) { books.count { it.safeStatus == ReadingStatus.READING } }
    val completedCount = remember(books) { books.count { it.safeStatus == ReadingStatus.COMPLETED } }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = if (isExpandedScreen) 156.dp else 148.dp),
        contentPadding = PaddingValues(
            start = 18.dp,
            end = 18.dp,
            top = 16.dp,
            bottom = 132.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(if (isExpandedScreen) 16.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // 1. CABECERA HERO DE ANCHO COMPLETO (EVITA HUECOS EN TABLETS)
        item(span = { GridItemSpan(maxLineSpan) }) {
            ExpressiveLibraryHeader(
                totalBooks = books.size,
                readingCount = readingCount,
                completedCount = completedCount,
                featuredBook = currentReading,
                onOpenFeatured = { currentReading?.let(onSelectBook) }
            )
        }

        // 2. CARRUSEL QUICK PICKS • FAVORITOS DE ANCHO COMPLETO
        if (favoriteBooks.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                FavoritesHeroQuickPicks(
                    favorites = favoriteBooks,
                    onSelectBook = onSelectBook
                )
            }
        }

        // 3. FILTROS Y ETIQUETAS DE ANCHO COMPLETO ENCIMA DE LA GRILLA
        item(span = { GridItemSpan(maxLineSpan) }) {
            if (isExpandedScreen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveFilterPillBar(
                        selectedFilter = selectedStatus,
                        totalCount = books.size,
                        onSelectFilter = { selectedStatus = it }
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    LibrarySecondaryFiltersRow(
                        sortOption = sortOption,
                        showSortMenu = showSortMenu,
                        onShowSortMenuChange = { showSortMenu = it },
                        onSelectSortOption = { sortOption = it },
                        distinctAuthors = distinctAuthors,
                        selectedAuthor = selectedAuthor,
                        showAuthorMenu = showAuthorMenu,
                        onShowAuthorMenuChange = { showAuthorMenu = it },
                        onSelectAuthor = { selectedAuthor = it },
                        tags = tags,
                        selectedTagId = selectedTagId,
                        onToggleTag = { tagId ->
                            selectedTagId = if (selectedTagId == tagId) null else tagId
                        },
                        onOpenTagManager = onOpenTagManager
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ExpressiveFilterPillBar(
                        selectedFilter = selectedStatus,
                        totalCount = books.size,
                        onSelectFilter = { selectedStatus = it }
                    )

                    LibrarySecondaryFiltersRow(
                        sortOption = sortOption,
                        showSortMenu = showSortMenu,
                        onShowSortMenuChange = { showSortMenu = it },
                        onSelectSortOption = { sortOption = it },
                        distinctAuthors = distinctAuthors,
                        selectedAuthor = selectedAuthor,
                        showAuthorMenu = showAuthorMenu,
                        onShowAuthorMenuChange = { showAuthorMenu = it },
                        onSelectAuthor = { selectedAuthor = it },
                        tags = tags,
                        selectedTagId = selectedTagId,
                        onToggleTag = { tagId ->
                            selectedTagId = if (selectedTagId == tagId) null else tagId
                        },
                        onOpenTagManager = onOpenTagManager
                    )
                }
            }
        }

        // 4. ESTADO VACÍO O GRILLA SIMÉTRICA DE LIBROS
        if (filteredAndSortedBooks.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Rounded.AutoStories,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No hay libros con estos filtros",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Importa un PDF o mantén presionado un libro para ver sus opciones.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(filteredAndSortedBooks, key = { it.id }) { book ->
                CleanEditorialBookItem(
                    book = book,
                    bookTags = tags.filter { it.id in book.safeTagIds },
                    onClick = { onSelectBook(book) },
                    onLongPress = { onLongPressBook(book) },
                    onToggleFavorite = {
                        onEditBook(book.copy(isFavorite = !book.isFavorite))
                    }
                )
            }
        }
    }
}

@Composable
private fun LibrarySecondaryFiltersRow(
    sortOption: LibrarySortOption,
    showSortMenu: Boolean,
    onShowSortMenuChange: (Boolean) -> Unit,
    onSelectSortOption: (LibrarySortOption) -> Unit,
    distinctAuthors: List<String>,
    selectedAuthor: String?,
    showAuthorMenu: Boolean,
    onShowAuthorMenuChange: (Boolean) -> Unit,
    onSelectAuthor: (String?) -> Unit,
    tags: List<BookTag>,
    selectedTagId: String?,
    onToggleTag: (String) -> Unit,
    onOpenTagManager: () -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item {
            Box {
                Surface(
                    onClick = { onShowSortMenuChange(true) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.SortByAlpha, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(sortOption.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { onShowSortMenuChange(false) },
                    shape = RoundedCornerShape(18.dp)
                ) {
                    LibrarySortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            leadingIcon = {
                                if (sortOption == option) Icon(Icons.Rounded.Check, null)
                            },
                            onClick = {
                                onSelectSortOption(option)
                                onShowSortMenuChange(false)
                            }
                        )
                    }
                }
            }
        }

        if (distinctAuthors.isNotEmpty()) {
            item {
                Box {
                    Surface(
                        onClick = { onShowAuthorMenuChange(true) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selectedAuthor != null)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Person, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = selectedAuthor ?: "Autor",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showAuthorMenu,
                        onDismissRequest = { onShowAuthorMenuChange(false) },
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Todos los autores") },
                            onClick = {
                                onSelectAuthor(null)
                                onShowAuthorMenuChange(false)
                            }
                        )
                        distinctAuthors.forEach { authorName ->
                            DropdownMenuItem(
                                text = { Text(authorName) },
                                onClick = {
                                    onSelectAuthor(authorName)
                                    onShowAuthorMenuChange(false)
                                }
                            )
                        }
                    }
                }
            }
        }

        items(tags, key = { it.id }) { tag ->
            val isSelected = selectedTagId == tag.id
            val tagColor = Color(tag.colorHex)
            Surface(
                onClick = { onToggleTag(tag.id) },
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) tagColor else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, tagColor.copy(alpha = 0.7f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isSelected) Color.White else tagColor)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tag.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        item {
            Surface(
                onClick = onOpenTagManager,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        Icons.Rounded.NewLabel,
                        contentDescription = "Etiquetas",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Etiquetas",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
    }
}

@Composable
fun ExpressiveLibraryHeader(
    totalBooks: Int,
    readingCount: Int,
    completedCount: Int,
    featuredBook: PdfBook?,
    onOpenFeatured: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Baulito",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Mantén presionado un libro para opciones",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(width = 68.dp, height = 68.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(4.dp)
                        ) {
                            Text(
                                text = "$readingCount",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Leyendo",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.size(width = 68.dp, height = 68.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(4.dp)
                        ) {
                            Text(
                                text = "$completedCount/$totalBooks",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                maxLines = 1
                            )
                            Text(
                                text = "Leídos",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            if (featuredBook != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    onClick = onOpenFeatured,
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ItemCoverImage(
                            itemId = featuredBook.id,
                            title = featuredBook.title,
                            uriString = featuredBook.uriString,
                            version = featuredBook.coverUpdatedAt,
                            modifier = Modifier
                                .width(54.dp)
                                .height(78.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = "CONTINUAR LEYENDO",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = featuredBook.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (featuredBook.safeAuthor.isNotBlank()) {
                                Text(
                                    text = featuredBook.safeAuthor,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LinearProgressIndicator(
                                    progress = { featuredBook.progress },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f)
                                )
                                Text(
                                    text = "${(featuredBook.progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FavoritesHeroQuickPicks(
    favorites: List<PdfBook>,
    onSelectBook: (PdfBook) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Quick Picks • Favoritos",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(favorites, key = { it.id }) { book ->
                QuickPickOriginalCoverCard(
                    book = book,
                    onClick = { onSelectBook(book) }
                )
            }
        }
    }
}

@Composable
private fun QuickPickOriginalCoverCard(
    book: PdfBook,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var coverBitmap by remember(book.id, book.uriString, book.coverUpdatedAt) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(book.id, book.uriString, book.coverUpdatedAt) {
        coverBitmap = PdfCoverManager.getOrCreateCover(
            context = context,
            itemId = book.id,
            uriString = book.uriString,
            version = book.coverUpdatedAt
        )
    }

    val naturalAspectRatio = remember(coverBitmap) {
        val bmp = coverBitmap
        if (bmp != null && bmp.height > 0) {
            (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.45f, 2.0f)
        } else {
            0.70f
        }
    }

    Box(
        modifier = Modifier
            .height(210.dp)
            .aspectRatio(naturalAspectRatio)
            .shadow(
                elevation = 8.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = Color.Black.copy(alpha = 0.25f),
                spotColor = Color.Black.copy(alpha = 0.30f)
            )
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.secondaryContainer
                    )
                )
            )
            .clickable(onClick = onClick)
    ) {
        val bmp = coverBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Carátula de ${book.title}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(68.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (book.safeAuthor.isNotBlank()) {
                Text(
                    text = book.safeAuthor,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ExpressiveFilterPillBar(
    selectedFilter: ReadingStatus?,
    totalCount: Int,
    onSelectFilter: (ReadingStatus?) -> Unit
) {
    val options = listOf(
        null to "Todos ($totalCount)",
        ReadingStatus.READING to "Leyendo",
        ReadingStatus.TO_READ to "Pendientes",
        ReadingStatus.COMPLETED to "Leídos"
    )

    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { (status, label) ->
                val isSelected = selectedFilter == status
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy),
                    label = "pillBg"
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "pillText"
                )

                Surface(
                    onClick = { onSelectFilter(status) },
                    shape = RoundedCornerShape(50),
                    color = bgColor,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(vertical = 11.dp, horizontal = 6.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CleanEditorialBookItem(
    book: PdfBook,
    bookTags: List<BookTag>,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val status = book.safeStatus

    val statusLabel = when (status) {
        ReadingStatus.TO_READ -> "Por leer"
        ReadingStatus.READING -> "Leyendo"
        ReadingStatus.COMPLETED -> "Leído"
    }

    val statusBadgeColor = when (status) {
        ReadingStatus.TO_READ -> MaterialTheme.colorScheme.secondaryContainer
        ReadingStatus.READING -> MaterialTheme.colorScheme.primary
        ReadingStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary
    }

    val statusTextColor = when (status) {
        ReadingStatus.TO_READ -> MaterialTheme.colorScheme.onSecondaryContainer
        ReadingStatus.READING -> MaterialTheme.colorScheme.onPrimary
        ReadingStatus.COMPLETED -> MaterialTheme.colorScheme.onTertiary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(20.dp),
                    ambientColor = Color.Black.copy(alpha = 0.28f),
                    spotColor = Color.Black.copy(alpha = 0.35f)
                )
                .clip(RoundedCornerShape(20.dp))
        ) {
            ItemCoverImage(
                itemId = book.id,
                title = book.title,
                uriString = book.uriString,
                version = book.coverUpdatedAt,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                        )
                    )
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = statusBadgeColor.copy(alpha = 0.94f),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusTextColor,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }

            Surface(
                onClick = onToggleFavorite,
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(30.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (book.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = "Favorito en widget",
                        tint = if (book.isFavorite) Color(0xFFFFD54F) else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        bookTags.take(3).forEach { tag ->
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color(tag.colorHex))
                            )
                        }
                    }

                    Text(
                        text = "${(book.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                LinearProgressIndicator(
                    progress = { book.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    trackColor = Color.White.copy(alpha = 0.25f)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = book.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        if (book.safeAuthor.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = book.safeAuthor,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
fun WishlistTab(
    wishlist: List<WishlistBook>,
    books: List<PdfBook>,
    tags: List<BookTag>,
    onToggleCheck: (WishlistBook) -> Unit,
    onOpenLinkedBook: (PdfBook) -> Unit,
    onLongPressItem: (WishlistBook) -> Unit,
    onOpenLinkDialog: (WishlistBook) -> Unit,
    onOpenTagManager: () -> Unit
) {
    var selectedTagId by remember { mutableStateOf<String?>(null) }

    val filteredWishlist = remember(wishlist, selectedTagId) {
        if (selectedTagId == null) wishlist
        else wishlist.filter { selectedTagId in it.safeTagIds }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp)) {
                    Text(
                        text = "Por Leer",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "${wishlist.count { !it.isChecked }} pendientes • Mantén presionado para opciones",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
        }

        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(tags, key = { it.id }) { tag ->
                    val isSelected = selectedTagId == tag.id
                    val tagColor = Color(tag.colorHex)
                    Surface(
                        onClick = { selectedTagId = if (isSelected) null else tag.id },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) tagColor else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, tagColor.copy(alpha = 0.7f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (isSelected) Color.White else tagColor)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tag.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                item {
                    Surface(
                        onClick = onOpenTagManager,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.NewLabel, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Etiquetas", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        if (filteredWishlist.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No hay libros en esta lista.\nToca el botón + inferior para anotar uno.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(filteredWishlist, key = { it.id }) { item ->
                val linkedPdf = remember(item.linkedBookId, books) {
                    books.find { it.id == item.linkedBookId }
                }
                CleanChecklistCard(
                    item = item,
                    linkedPdf = linkedPdf,
                    itemTags = tags.filter { it.id in item.safeTagIds },
                    onToggleCheck = { onToggleCheck(item) },
                    onClick = {
                        if (linkedPdf != null) {
                            onOpenLinkedBook(linkedPdf)
                        } else {
                            onOpenLinkDialog(item)
                        }
                    },
                    onLongPress = { onLongPressItem(item) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CleanChecklistCard(
    item: WishlistBook,
    linkedPdf: PdfBook?,
    itemTags: List<BookTag>,
    onToggleCheck: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    val hasOwnCover = remember(item.id, item.coverUpdatedAt) {
        PdfCoverManager.hasCoverFile(context, item.id)
    }
    val showCover = hasOwnCover || linkedPdf != null

    val containerColor = if (item.isChecked) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            ),
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Checkbox(
                checked = item.isChecked,
                onCheckedChange = { onToggleCheck() }
            )

            if (showCover) {
                ItemCoverImage(
                    itemId = if (hasOwnCover) item.id else linkedPdf!!.id,
                    title = item.title,
                    uriString = if (hasOwnCover) "" else linkedPdf?.uriString.orEmpty(),
                    version = if (hasOwnCover) item.coverUpdatedAt else (linkedPdf?.coverUpdatedAt ?: 0L),
                    modifier = Modifier
                        .width(56.dp)
                        .height(82.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (item.isChecked)
                        MaterialTheme.colorScheme.onSurfaceVariant
                    else
                        MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (item.safeAuthorOrNote.isNotBlank()) {
                    Text(
                        text = item.safeAuthorOrNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (itemTags.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        itemTags.forEach { tag ->
                            val color = Color(tag.colorHex)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = color.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, color.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = tag.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                if (linkedPdf != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.PictureAsPdf,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "PDF listo • ${(linkedPdf.progress * 100).toInt()}% leído",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookOptionsBottomSheet(
    title: String,
    subtitle: String,
    currentStatus: ReadingStatus,
    isFavorite: Boolean,
    allTags: List<BookTag>,
    assignedTagIds: List<String>,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onChangeStatus: (ReadingStatus) -> Unit,
    onEditMetadata: () -> Unit,
    onChangeCover: () -> Unit,
    onToggleTag: (String) -> Unit,
    onOpenTagManager: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column {
                Text(text = title, style = MaterialTheme.typography.titleLarge)
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text("Estado de lectura", style = MaterialTheme.typography.labelLarge)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val statuses = listOf(
                    ReadingStatus.TO_READ to "Por leer",
                    ReadingStatus.READING to "Leyendo",
                    ReadingStatus.COMPLETED to "Leído"
                )
                statuses.forEach { (st, label) ->
                    val selected = currentStatus == st
                    Surface(
                        onClick = { onChangeStatus(st) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 10.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Etiquetas", style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = onOpenTagManager) {
                    Text("+ Nueva etiqueta")
                }
            }
            if (allTags.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(allTags, key = { it.id }) { tag ->
                        val assigned = tag.id in assignedTagIds
                        val color = Color(tag.colorHex)
                        Surface(
                            onClick = { onToggleTag(tag.id) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (assigned) color else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, color)
                        ) {
                            Text(
                                text = tag.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (assigned) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider()

            ListItem(
                headlineContent = {
                    Text(if (isFavorite) "Quitar de favoritos del widget" else "Destacar en widget (Favorito)")
                },
                leadingContent = {
                    Icon(
                        if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        null,
                        tint = if (isFavorite) Color(0xFFFFB300) else LocalContentColor.current
                    )
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onToggleFavorite() }
            )

            ListItem(
                headlineContent = { Text("Editar título y autor") },
                leadingContent = { Icon(Icons.Rounded.Edit, null) },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onEditMetadata() }
            )

            ListItem(
                headlineContent = { Text("Cambiar carátula desde galería") },
                leadingContent = { Icon(Icons.Rounded.Image, null) },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onChangeCover() }
            )

            ListItem(
                headlineContent = { Text("Eliminar libro", color = MaterialTheme.colorScheme.error) },
                leadingContent = { Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onDelete() }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WishlistOptionsBottomSheet(
    item: WishlistBook,
    linkedPdf: PdfBook?,
    hasOwnCover: Boolean,
    allTags: List<BookTag>,
    onDismiss: () -> Unit,
    onEditMetadata: () -> Unit,
    onChangeCover: () -> Unit,
    onRemoveOwnCover: () -> Unit,
    onLinkOrUnlinkPdf: () -> Unit,
    onToggleTag: (String) -> Unit,
    onOpenTagManager: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(text = item.title, style = MaterialTheme.typography.titleLarge)
                if (item.safeAuthorOrNote.isNotBlank()) {
                    Text(
                        text = item.safeAuthorOrNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Etiquetas", style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = onOpenTagManager) {
                    Text("+ Nueva etiqueta")
                }
            }
            if (allTags.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(allTags, key = { it.id }) { tag ->
                        val assigned = tag.id in item.safeTagIds
                        val color = Color(tag.colorHex)
                        Surface(
                            onClick = { onToggleTag(tag.id) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (assigned) color else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, color)
                        ) {
                            Text(
                                text = tag.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (assigned) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider()

            ListItem(
                headlineContent = { Text("Editar título y autor") },
                leadingContent = { Icon(Icons.Rounded.Edit, null) },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onEditMetadata() }
            )

            ListItem(
                headlineContent = { Text("Añadir o cambiar portada (físico)") },
                leadingContent = { Icon(Icons.Rounded.Image, null) },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onChangeCover() }
            )

            if (hasOwnCover) {
                ListItem(
                    headlineContent = { Text("Quitar portada personalizada") },
                    leadingContent = { Icon(Icons.Rounded.HideImage, null) },
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onRemoveOwnCover() }
                )
            }

            ListItem(
                headlineContent = {
                    Text(if (linkedPdf != null) "Desvincular PDF" else "Vincular con PDF")
                },
                leadingContent = {
                    Icon(if (linkedPdf != null) Icons.Rounded.LinkOff else Icons.Rounded.Link, null)
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onLinkOrUnlinkPdf() }
            )

            ListItem(
                headlineContent = { Text("Eliminar de la lista", color = MaterialTheme.colorScheme.error) },
                leadingContent = { Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onDelete() }
            )
        }
    }
}

@Composable
fun AddWishlistItemDialog(
    libraryBooks: List<PdfBook>,
    existingWishlist: List<WishlistBook>,
    onDismiss: () -> Unit,
    onAddNewManual: (title: String, author: String) -> Unit,
    onAddFromLibrary: (PdfBook) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }

    val availableFromLibrary = remember(libraryBooks, existingWishlist, searchQuery) {
        val alreadyLinkedIds = existingWishlist.mapNotNull { it.linkedBookId }.toSet()
        libraryBooks
            .filter { it.id !in alreadyLinkedIds }
            .filter { book ->
                searchQuery.isBlank() ||
                        book.title.contains(searchQuery, ignoreCase = true) ||
                        book.safeAuthor.contains(searchQuery, ignoreCase = true)
            }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Añadir a Por Leer", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título del libro *") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = author,
                    onValueChange = { author = it },
                    label = { Text("Autor(es) o nota") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (libraryBooks.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    Text(
                        text = "O elige de tu biblioteca:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )

                    if (libraryBooks.size > 4) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Buscar en biblioteca...") },
                            leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (availableFromLibrary.isEmpty()) {
                        Text(
                            text = "Todos tus libros de la biblioteca ya están en la lista.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 200.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(availableFromLibrary, key = { it.id }) { pdf ->
                                Surface(
                                    onClick = { onAddFromLibrary(pdf) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ItemCoverImage(
                                            itemId = pdf.id,
                                            title = pdf.title,
                                            uriString = pdf.uriString,
                                            version = pdf.coverUpdatedAt,
                                            modifier = Modifier
                                                .width(36.dp)
                                                .height(50.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pdf.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (pdf.safeAuthor.isNotBlank()) {
                                                Text(
                                                    text = pdf.safeAuthor,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Icon(
                                            Icons.Rounded.AddCircleOutline,
                                            contentDescription = "Añadir",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (title.isNotBlank()) onAddNewManual(title.trim(), author.trim()) },
                enabled = title.isNotBlank(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun ManageTagsDialog(
    tags: List<BookTag>,
    onDismiss: () -> Unit,
    onCreateTag: (BookTag) -> Unit,
    onDeleteTag: (BookTag) -> Unit
) {
    var tagName by remember { mutableStateOf("") }
    val palette = listOf(
        0xFF5B8C2A,
        0xFF2B6CB0,
        0xFFC53030,
        0xFFD69E2E,
        0xFF805AD5,
        0xFF00897B,
        0xFFDD6B20,
        0xFFD53F8C
    )
    var selectedColor by remember { mutableLongStateOf(palette.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Etiquetas", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    value = tagName,
                    onValueChange = { tagName = it },
                    label = { Text("Nombre de la etiqueta") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Elige un color:", style = MaterialTheme.typography.labelLarge)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    palette.forEach { hex ->
                        val isSelected = selectedColor == hex
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(hex))
                                .then(
                                    if (isSelected) Modifier.border(
                                        3.dp,
                                        MaterialTheme.colorScheme.onSurface,
                                        RoundedCornerShape(10.dp)
                                    ) else Modifier
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }

                Button(
                    onClick = {
                        if (tagName.isNotBlank()) {
                            onCreateTag(BookTag(name = tagName.trim(), colorHex = selectedColor))
                            tagName = ""
                        }
                    },
                    enabled = tagName.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Crear etiqueta")
                }

                if (tags.isNotEmpty()) {
                    HorizontalDivider()
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 160.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(tags, key = { it.id }) { tag ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(Color(tag.colorHex))
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(tag.name, style = MaterialTheme.typography.bodyMedium)
                                }
                                IconButton(
                                    onClick = { onDeleteTag(tag) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Borrar etiqueta", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Listo") }
        }
    )
}

@Composable
fun BookMetadataDialog(
    dialogTitle: String,
    initialTitle: String,
    initialAuthor: String,
    authorLabel: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, author: String) -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var author by remember(initialAuthor) { mutableStateOf(initialAuthor) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(dialogTitle, style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título del libro *") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = author,
                    onValueChange = { author = it },
                    label = { Text(authorLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (title.isNotBlank()) onConfirm(title.trim(), author.trim()) },
                enabled = title.isNotBlank(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun LinkPdfDialog(
    wishItem: WishlistBook,
    availableBooks: List<PdfBook>,
    onDismiss: () -> Unit,
    onSelectExistingPdf: (PdfBook) -> Unit,
    onImportNewPdf: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = "Vincular '${wishItem.title}'",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(
                    onClick = onImportNewPdf,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Importar PDF desde el dispositivo")
                }

                if (availableBooks.isNotEmpty()) {
                    Text(
                        text = "O elige un PDF de tu biblioteca:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(availableBooks, key = { it.id }) { pdf ->
                            Surface(
                                onClick = { onSelectExistingPdf(pdf) },
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    ItemCoverImage(
                                        itemId = pdf.id,
                                        title = pdf.title,
                                        uriString = pdf.uriString,
                                        version = pdf.coverUpdatedAt,
                                        modifier = Modifier
                                            .width(38.dp)
                                            .height(54.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pdf.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (pdf.safeAuthor.isNotBlank()) {
                                            Text(
                                                text = pdf.safeAuthor,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        }
    )
}

private fun getFileName(context: android.content.Context, uri: Uri): String? {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIndex >= 0) {
            return cursor.getString(nameIndex)
        }
    }
    return null
}