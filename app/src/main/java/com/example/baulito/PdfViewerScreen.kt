package com.example.baulito

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class ReaderColorMode(val label: String) {
    NORMAL("Normal"),
    SEPIA("Sepia"),
    NIGHT("Modo Noche")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    book: PdfBook,
    onBack: () -> Unit,
    onProgressUpdated: (page: Int, totalPages: Int, isCompleted: Boolean) -> Unit,
    onHighlightsUpdated: (List<PdfHighlight>) -> Unit,
    onBookmarksUpdated: (List<Int>) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val colorScheme = MaterialTheme.colorScheme

    var isFullscreen by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(isFullscreen) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, view)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (isFullscreen) {
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    var pageCount by remember { mutableIntStateOf(book.totalPages) }
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var fileDescriptor by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    val renderMutex = remember { Mutex() }
    var loadError by remember { mutableStateOf<String?>(null) }

    var pageAspectRatio by remember { mutableFloatStateOf(0.707f) }

    var showControls by remember { mutableStateOf(true) }
    var isHighlightMode by remember { mutableStateOf(false) }
    var isZoomLocked by remember { mutableStateOf(false) }

    var currentZoomScale by remember { mutableFloatStateOf(1f) }
    var lockedScale by remember { mutableFloatStateOf(1f) }
    var lockedOffset by remember { mutableStateOf(Offset.Zero) }

    var showJumpDialog by remember { mutableStateOf(false) }
    var showAnnotationsSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var colorMode by remember { mutableStateOf(ReaderColorMode.NORMAL) }

    val highlightPalette = listOf(
        0x70FFEB3BL,
        0x7069F0AEL,
        0x7040C4FFL,
        0x70FF80ABL
    )
    var selectedColorHex by remember { mutableLongStateOf(highlightPalette.first()) }
    var highlights by remember(book.id) { mutableStateOf(book.safeHighlights) }
    var bookmarks by remember(book.id) { mutableStateOf(book.safeBookmarks) }

    val activeColorFilter = remember(colorMode) {
        when (colorMode) {
            ReaderColorMode.NORMAL -> null
            ReaderColorMode.SEPIA -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.95f, 0.0f, 0.0f, 0f, 0f,
                        0.0f, 0.86f, 0.0f, 0f, 0f,
                        0.0f, 0.0f, 0.68f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            ReaderColorMode.NIGHT -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -0.88f, 0f, 0f, 0f, 235f,
                        0f, -0.88f, 0f, 0f, 235f,
                        0f, 0f, -0.88f, 0f, 235f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
    }

    LaunchedEffect(book.uriString) {
        withContext(Dispatchers.IO) {
            try {
                val uri = Uri.parse(book.uriString)
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                if (pfd != null) {
                    val pdfRenderer = PdfRenderer(pfd)
                    fileDescriptor = pfd
                    renderer = pdfRenderer
                    pageCount = pdfRenderer.pageCount
                    if (pdfRenderer.pageCount > 0) {
                        renderMutex.withLock {
                            val firstPage = pdfRenderer.openPage(0)
                            if (firstPage.height > 0) {
                                pageAspectRatio = (firstPage.width.toFloat() / firstPage.height.toFloat())
                                    .coerceIn(0.45f, 1.8f)
                            }
                            firstPage.close()
                        }
                    }
                    withContext(Dispatchers.Main) {
                        onProgressUpdated(
                            book.currentPage.coerceIn(0, max(0, pdfRenderer.pageCount - 1)),
                            pdfRenderer.pageCount,
                            book.safeStatus == ReadingStatus.COMPLETED
                        )
                    }
                } else {
                    loadError = "No se pudo abrir el archivo PDF."
                }
            } catch (e: Exception) {
                loadError = "Error al leer PDF: ${e.localizedMessage ?: "Permiso denegado"}"
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                renderer?.close()
                fileDescriptor?.close()
            } catch (_: Exception) {
            }
        }
    }

    val safePageCount = max(1, pageCount)
    val initialPage = book.currentPage.coerceIn(0, safePageCount - 1)
    val pagerState = rememberPagerState(initialPage = initialPage) { safePageCount }

    val isCurrentPageBookmarked = pagerState.currentPage in bookmarks

    LaunchedEffect(pagerState.currentPage, pageCount) {
        if (pageCount > 0) {
            val isCompleted = pagerState.currentPage >= pageCount - 1
            onProgressUpdated(pagerState.currentPage, pageCount, isCompleted)
        }
    }

    LaunchedEffect(pagerState.currentPage, isZoomLocked) {
        if (!isZoomLocked) {
            currentZoomScale = 1f
            lockedScale = 1f
            lockedOffset = Offset.Zero
        }
    }

    // Cálculo adaptable para Vertical, Horizontal y Tablets:
    // Ajusta la página dentro del rectángulo disponible sin recortarla nunca
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val screenWidthDp = configuration.screenWidthDp.dp
    val screenHeightDp = configuration.screenHeightDp.dp

    val horizontalMargin = if (isLandscape) 64.dp else 16.dp
    val maxAvailableWidth = (screenWidthDp - horizontalMargin * 2).coerceAtLeast(180.dp)
    val maxAvailableHeight = if (isLandscape) {
        (screenHeightDp * 0.84f).coerceAtLeast(180.dp)
    } else {
        (screenHeightDp * 0.78f).coerceAtLeast(260.dp)
    }

    val fittedCardWidthDp: Dp
    val fittedCardHeightDp: Dp
    if (maxAvailableWidth / pageAspectRatio <= maxAvailableHeight) {
        fittedCardWidthDp = maxAvailableWidth
        fittedCardHeightDp = maxAvailableWidth / pageAspectRatio
    } else {
        fittedCardHeightDp = maxAvailableHeight
        fittedCardWidthDp = maxAvailableHeight * pageAspectRatio
    }

    val verticalPeekPadding = ((screenHeightDp - fittedCardHeightDp) / 2f)
        .coerceAtLeast(if (isLandscape) 18.dp else 36.dp)

    // Tokens cromáticos cohesivos derivados del ícono de la app
    val iconAccent = colorScheme.primary
    val onIconAccent = colorScheme.onPrimary
    val iconContainer = colorScheme.primaryContainer
    val onIconContainer = colorScheme.onPrimaryContainer

    val readerBackdrop = when (colorMode) {
        ReaderColorMode.NORMAL -> lerp(colorScheme.primary, Color(0xFF0A0D0A), 0.90f)
        ReaderColorMode.SEPIA -> Color(0xFF1C1711)
        ReaderColorMode.NIGHT -> Color(0xFF060806)
    }

    val chromeSurfaceColor = lerp(colorScheme.primary, Color(0xFF111511), 0.83f)
    val chromeBorderColor = iconAccent.copy(alpha = 0.30f)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = readerBackdrop
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                loadError != null -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = loadError ?: "Error",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onBack,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = iconAccent,
                                contentColor = onIconAccent
                            )
                        ) {
                            Text("Volver", fontWeight = FontWeight.Black)
                        }
                    }
                }

                renderer == null -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = iconAccent
                    )
                }

                else -> {
                    val allowPagerScroll = !isHighlightMode && (isZoomLocked || currentZoomScale <= 1.03f)

                    VerticalPager(
                        state = pagerState,
                        pageSize = PageSize.Fixed(fittedCardHeightDp),
                        userScrollEnabled = allowPagerScroll,
                        beyondViewportPageCount = 1,
                        contentPadding = PaddingValues(vertical = verticalPeekPadding),
                        pageSpacing = if (isLandscape) 12.dp else 14.dp,
                        modifier = Modifier.fillMaxSize()
                    ) { pageIndex ->
                        val pageHighlights = remember(highlights, pageIndex) {
                            highlights.filter { it.pageIndex == pageIndex }
                        }

                        val pageOffset = (
                                (pagerState.currentPage - pageIndex) +
                                        pagerState.currentPageOffsetFraction
                                ).coerceIn(-1f, 1f)
                        val absOffset = abs(pageOffset)

                        val carouselScale = lerp(0.93f, 1f, 1f - absOffset)
                        val carouselAlpha = lerp(0.62f, 1f, 1f - absOffset)

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = carouselScale
                                    scaleY = carouselScale
                                    alpha = carouselAlpha
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            PdfPageWithHighlights(
                                renderer = renderer!!,
                                renderMutex = renderMutex,
                                pageIndex = pageIndex,
                                isCurrentPage = pagerState.currentPage == pageIndex,
                                fallbackWidthDp = fittedCardWidthDp,
                                fallbackHeightDp = fittedCardHeightDp,
                                maxContainerWidthDp = maxAvailableWidth,
                                maxContainerHeightDp = maxAvailableHeight,
                                highlights = pageHighlights,
                                isHighlightMode = isHighlightMode,
                                isZoomLocked = isZoomLocked,
                                lockedScale = lockedScale,
                                lockedOffset = lockedOffset,
                                onScaleOrOffsetChanged = { newScale, newOffset ->
                                    currentZoomScale = newScale
                                    lockedScale = newScale
                                    lockedOffset = newOffset
                                },
                                activeColorHex = selectedColorHex,
                                colorFilter = activeColorFilter,
                                accentColor = iconAccent,
                                frameBorderColor = chromeBorderColor,
                                onAddHighlight = { newHighlight ->
                                    val updated = highlights + newHighlight
                                    highlights = updated
                                    onHighlightsUpdated(updated)
                                },
                                onToggleControls = { showControls = !showControls }
                            )
                        }
                    }

                    if (pageCount > 1 && !isHighlightMode) {
                        FastScrollThumb(
                            pagerState = pagerState,
                            totalPages = pageCount,
                            accentColor = iconAccent,
                            onAccentColor = onIconAccent,
                            surfaceColor = chromeSurfaceColor,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                        )
                    }
                }
            }

            // BARRA SUPERIOR EXPRESSIVE COHESIVA (CON ANCHO MÁXIMO PARA TABLETS Y HORIZONTAL)
            AnimatedVisibility(
                visible = showControls,
                enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it },
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Surface(
                    color = chromeSurfaceColor.copy(alpha = 0.96f),
                    shape = RoundedCornerShape(30.dp),
                    border = BorderStroke(1.5.dp, chromeBorderColor),
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .then(if (!isFullscreen) Modifier.statusBarsPadding() else Modifier)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = onBack,
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = iconAccent.copy(alpha = 0.22f),
                                contentColor = Color.White
                            ),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Volver"
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp)
                        ) {
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isZoomLocked && lockedScale > 1.03f)
                                    "PÁG. ${pagerState.currentPage + 1}/$safePageCount • ZOOM ${(lockedScale * 100).toInt()}%"
                                else
                                    "PÁGINA ${pagerState.currentPage + 1} DE $safePageCount",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp,
                                color = iconAccent
                            )
                        }

                        FilledTonalIconButton(
                            onClick = { isZoomLocked = !isZoomLocked },
                            shape = RoundedCornerShape(14.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (isZoomLocked) iconAccent else Color.White.copy(alpha = 0.08f),
                                contentColor = if (isZoomLocked) onIconAccent else Color.White
                            ),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (isZoomLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = if (isZoomLocked) "Desbloquear zoom" else "Fijar zoom"
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        FilledTonalIconButton(
                            onClick = { isHighlightMode = !isHighlightMode },
                            shape = RoundedCornerShape(14.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (isHighlightMode) iconAccent else Color.White.copy(alpha = 0.08f),
                                contentColor = if (isHighlightMode) onIconAccent else Color.White
                            ),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (isHighlightMode) Icons.Rounded.EditOff else Icons.Rounded.BorderColor,
                                contentDescription = "Subrayar"
                            )
                        }

                        Box {
                            IconButton(onClick = { showMoreMenu = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Más opciones",
                                    tint = Color.White
                                )
                            }

                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                shape = RoundedCornerShape(24.dp),
                                containerColor = colorScheme.surfaceContainerHigh
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isFullscreen) "Salir de pantalla completa"
                                            else "Pantalla completa",
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                            contentDescription = null,
                                            tint = colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        isFullscreen = !isFullscreen
                                        showMoreMenu = false
                                    }
                                )

                                if (currentZoomScale > 1.03f) {
                                    DropdownMenuItem(
                                        text = {
                                            Text("Restablecer zoom (100%)", fontWeight = FontWeight.Bold)
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.ZoomOutMap,
                                                contentDescription = null,
                                                tint = colorScheme.primary
                                            )
                                        },
                                        onClick = {
                                            isZoomLocked = false
                                            currentZoomScale = 1f
                                            lockedScale = 1f
                                            lockedOffset = Offset.Zero
                                            showMoreMenu = false
                                        }
                                    )
                                }

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isCurrentPageBookmarked) "Quitar marcador"
                                            else "Marcar esta página",
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isCurrentPageBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                            contentDescription = null,
                                            tint = colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        val page = pagerState.currentPage
                                        val updated = if (page in bookmarks) {
                                            bookmarks - page
                                        } else {
                                            (bookmarks + page).sorted()
                                        }
                                        bookmarks = updated
                                        onBookmarksUpdated(updated)
                                        showMoreMenu = false
                                    }
                                )

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "Marcadores y subrayados (${bookmarks.size + highlights.size})",
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Bookmarks,
                                            contentDescription = null,
                                            tint = colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        showAnnotationsSheet = true
                                    }
                                )

                                HorizontalDivider(color = colorScheme.outlineVariant)

                                ReaderColorMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text("Fondo: ${mode.label}", fontWeight = FontWeight.Medium) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = when (mode) {
                                                    ReaderColorMode.NORMAL -> Icons.Rounded.WbSunny
                                                    ReaderColorMode.SEPIA -> Icons.Rounded.AutoAwesome
                                                    ReaderColorMode.NIGHT -> Icons.Rounded.DarkMode
                                                },
                                                contentDescription = null,
                                                tint = if (colorMode == mode) colorScheme.primary else colorScheme.onSurfaceVariant
                                            )
                                        },
                                        trailingIcon = {
                                            if (colorMode == mode) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = colorScheme.primary
                                                )
                                            }
                                        },
                                        onClick = {
                                            colorMode = mode
                                            showMoreMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // DOCK INFERIOR EXPRESSIVE BOLD COHESIVO (CON ANCHO MÁXIMO PARA TABLETS Y HORIZONTAL)
            AnimatedVisibility(
                visible = showControls || isHighlightMode,
                enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Surface(
                    color = chromeSurfaceColor.copy(alpha = 0.97f),
                    shape = RoundedCornerShape(32.dp),
                    border = BorderStroke(1.5.dp, chromeBorderColor),
                    shadowElevation = 14.dp,
                    modifier = Modifier
                        .then(if (!isFullscreen) Modifier.navigationBarsPadding() else Modifier)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                ) {
                    if (isHighlightMode) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            highlightPalette.forEach { hex ->
                                val isSelected = selectedColorHex == hex
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex).copy(alpha = 0.95f))
                                        .border(
                                            width = if (isSelected) 3.dp else 1.5.dp,
                                            color = if (isSelected) iconAccent else Color.White.copy(alpha = 0.4f),
                                            shape = CircleShape
                                        )
                                        .clickable { selectedColorHex = hex }
                                )
                            }

                            Spacer(modifier = Modifier.weight(1f))

                            FilledTonalIconButton(
                                onClick = {
                                    val lastInPage = highlights.lastOrNull { it.pageIndex == pagerState.currentPage }
                                    if (lastInPage != null) {
                                        val updated = highlights.filterNot { it.id == lastInPage.id }
                                        highlights = updated
                                        onHighlightsUpdated(updated)
                                    }
                                },
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.14f),
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Undo,
                                    contentDescription = "Deshacer subrayado"
                                )
                            }

                            Button(
                                onClick = { isHighlightMode = false },
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = iconAccent,
                                    contentColor = onIconAccent
                                ),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "LISTO",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.padding(
                                horizontal = 18.dp,
                                vertical = if (isLandscape) 10.dp else 14.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = { showJumpDialog = true },
                                    shape = RoundedCornerShape(18.dp),
                                    color = iconContainer.copy(alpha = 0.48f),
                                    border = BorderStroke(1.dp, iconAccent.copy(alpha = 0.35f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.AutoStories,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = iconAccent
                                        )
                                        Text(
                                            text = "Pág. ${pagerState.currentPage + 1}",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontFeatureSettings = "tnum"
                                            ),
                                            fontWeight = FontWeight.Black,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "de $safePageCount",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFeatureSettings = "tnum"
                                            ),
                                            fontWeight = FontWeight.Medium,
                                            color = Color.White.copy(alpha = 0.72f)
                                        )
                                    }
                                }

                                val progressPercent = (((pagerState.currentPage + 1).toFloat() / safePageCount) * 100).toInt()
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = iconAccent
                                ) {
                                    Text(
                                        text = "$progressPercent%",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        fontWeight = FontWeight.Black,
                                        color = onIconAccent,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            if (safePageCount > 1) {
                                Slider(
                                    value = pagerState.currentPage.toFloat(),
                                    onValueChange = { target ->
                                        scope.launch { pagerState.scrollToPage(target.roundToInt()) }
                                    },
                                    valueRange = 0f..(safePageCount - 1).toFloat(),
                                    thumb = {
                                        Box(
                                            modifier = Modifier
                                                .width(10.dp)
                                                .height(28.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color.White)
                                                .border(2.dp, iconAccent, RoundedCornerShape(8.dp))
                                        )
                                    },
                                    track = { sliderState ->
                                        SliderDefaults.Track(
                                            sliderState = sliderState,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(16.dp)
                                                .clip(CircleShape),
                                            colors = SliderDefaults.colors(
                                                activeTrackColor = iconAccent,
                                                inactiveTrackColor = onIconContainer.copy(alpha = 0.24f)
                                            )
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showJumpDialog) {
        JumpToPageDialog(
            currentPage = pagerState.currentPage + 1,
            totalPages = safePageCount,
            onDismiss = { showJumpDialog = false },
            onConfirmPage = { targetOneBased ->
                showJumpDialog = false
                scope.launch {
                    pagerState.scrollToPage((targetOneBased - 1).coerceIn(0, safePageCount - 1))
                }
            }
        )
    }

    if (showAnnotationsSheet) {
        AnnotationsBottomSheet(
            bookmarks = bookmarks,
            highlights = highlights,
            onDismiss = { showAnnotationsSheet = false },
            onJumpToPage = { zeroBasedPage ->
                showAnnotationsSheet = false
                scope.launch {
                    pagerState.scrollToPage(zeroBasedPage.coerceIn(0, safePageCount - 1))
                }
            },
            onRemoveBookmark = { pageToRemove ->
                val updated = bookmarks - pageToRemove
                bookmarks = updated
                onBookmarksUpdated(updated)
            },
            onDeleteHighlight = { highlightId ->
                val updated = highlights.filterNot { it.id == highlightId }
                highlights = updated
                onHighlightsUpdated(updated)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnnotationsBottomSheet(
    bookmarks: List<Int>,
    highlights: List<PdfHighlight>,
    onDismiss: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onRemoveBookmark: (Int) -> Unit,
    onDeleteHighlight: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var selectedTab by remember { mutableIntStateOf(0) }
    val groupedHighlights = remember(highlights) {
        highlights.groupBy { it.pageIndex }.toSortedMap()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Anotaciones del libro",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = colorScheme.onSurface
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Rounded.Bookmark, null, Modifier.size(16.dp)) }
                ) {
                    Text("Marcadores (${bookmarks.size})", fontWeight = FontWeight.Bold)
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Rounded.BorderColor, null, Modifier.size(16.dp)) }
                ) {
                    Text("Subrayados (${highlights.size})", fontWeight = FontWeight.Bold)
                }
            }

            if (selectedTab == 0) {
                if (bookmarks.isEmpty()) {
                    Text(
                        text = "No tienes marcadores guardados en este libro.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(bookmarks.sorted(), key = { it }) { pageIdx ->
                            Surface(
                                onClick = { onJumpToPage(pageIdx) },
                                shape = RoundedCornerShape(22.dp),
                                color = colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Bookmark,
                                            contentDescription = null,
                                            tint = colorScheme.primary
                                        )
                                        Text(
                                            text = "Página ${pageIdx + 1}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRemoveBookmark(pageIdx) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Quitar marcador",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (groupedHighlights.isEmpty()) {
                    Text(
                        text = "Aún no has subrayado ningún fragmento en este documento.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        groupedHighlights.forEach { (pageIdx, pageList) ->
                            item(key = "page_$pageIdx") {
                                Surface(
                                    onClick = { onJumpToPage(pageIdx) },
                                    shape = RoundedCornerShape(22.dp),
                                    color = colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "Página ${pageIdx + 1}",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                pageList.forEach { h ->
                                                    Box(
                                                        modifier = Modifier
                                                            .size(14.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(h.colorHex).copy(alpha = 0.95f))
                                                    )
                                                }
                                                Text(
                                                    text = "${pageList.size} subrayado(s)",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { onDeleteHighlight(pageList.last().id) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "Borrar último subrayado",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JumpToPageDialog(
    currentPage: Int,
    totalPages: Int,
    onDismiss: () -> Unit,
    onConfirmPage: (Int) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var input by remember { mutableStateOf(currentPage.toString()) }
    val parsed = input.toIntOrNull()
    val isValid = parsed != null && parsed in 1..totalPages

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(30.dp),
        containerColor = colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = "Ir a página",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Introduce un número entre 1 y $totalPages:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { raw ->
                        if (raw.length <= 5 && raw.all { it.isDigit() }) {
                            input = raw
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    textStyle = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Black,
                        fontFeatureSettings = "tnum"
                    ),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Go
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = { if (isValid && parsed != null) onConfirmPage(parsed) }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (isValid && parsed != null) onConfirmPage(parsed) },
                enabled = isValid,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                )
            ) {
                Text("Ir", fontWeight = FontWeight.Black)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun FastScrollThumb(
    pagerState: androidx.compose.foundation.pager.PagerState,
    totalPages: Int,
    accentColor: Color,
    onAccentColor: Color,
    surfaceColor: Color,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var trackHeightPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }

    val thumbHeightDp = 50.dp
    val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
    val maxOffsetPx = max(1f, trackHeightPx - thumbHeightPx)

    val progress = if (totalPages > 1) {
        pagerState.currentPage.toFloat() / (totalPages - 1).toFloat()
    } else 0f

    val thumbOffsetY by animateFloatAsState(
        targetValue = (progress * maxOffsetPx).coerceIn(0f, maxOffsetPx),
        animationSpec = spring(stiffness = 800f),
        label = "thumbOffset"
    )

    Box(
        modifier = modifier
            .width(48.dp)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(vertical = 88.dp)
            .onSizeChanged { trackHeightPx = it.height }
    ) {
        if (trackHeightPx > 0) {
            if (isDragging) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = accentColor,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = with(density) { (-92).dp.roundToPx() },
                                y = thumbOffsetY.roundToInt()
                            )
                        }
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / $totalPages",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.Black,
                        color = onAccentColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                color = if (isDragging) accentColor else surfaceColor.copy(alpha = 0.94f),
                border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.35f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(x = 0, y = thumbOffsetY.roundToInt()) }
                    .width(if (isDragging) 40.dp else 32.dp)
                    .height(thumbHeightDp)
                    .pointerInput(totalPages, trackHeightPx) {
                        detectDragGestures(
                            onDragStart = { isDragging = true },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val currentPx = (pagerState.currentPage.toFloat() / max(1, totalPages - 1)) * maxOffsetPx
                                val newPx = (currentPx + dragAmount.y).coerceIn(0f, maxOffsetPx)
                                val newFraction = newPx / maxOffsetPx
                                val targetPage = (newFraction * (totalPages - 1)).roundToInt().coerceIn(0, totalPages - 1)
                                if (targetPage != pagerState.currentPage) {
                                    scope.launch { pagerState.scrollToPage(targetPage) }
                                }
                            }
                        )
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = "Desplazamiento rápido",
                        tint = if (isDragging) onAccentColor else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfPageWithHighlights(
    renderer: PdfRenderer,
    renderMutex: Mutex,
    pageIndex: Int,
    isCurrentPage: Boolean,
    fallbackWidthDp: Dp,
    fallbackHeightDp: Dp,
    maxContainerWidthDp: Dp,
    maxContainerHeightDp: Dp,
    highlights: List<PdfHighlight>,
    isHighlightMode: Boolean,
    isZoomLocked: Boolean,
    lockedScale: Float,
    lockedOffset: Offset,
    onScaleOrOffsetChanged: (Float, Offset) -> Unit,
    activeColorHex: Long,
    colorFilter: ColorFilter?,
    accentColor: Color,
    frameBorderColor: Color,
    onAddHighlight: (PdfHighlight) -> Unit,
    onToggleControls: () -> Unit
) {
    var pageBitmap by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }

    var localScale by remember(pageIndex) { mutableFloatStateOf(1f) }
    var localOffset by remember(pageIndex) { mutableStateOf(Offset.Zero) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }

    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(isCurrentPage, isZoomLocked) {
        if (!isZoomLocked && !isCurrentPage) {
            localScale = 1f
            localOffset = Offset.Zero
        }
    }

    val effectiveScale = if (isZoomLocked) lockedScale else localScale
    val effectiveOffset = if (isZoomLocked) lockedOffset else localOffset

    LaunchedEffect(isZoomLocked, lockedScale, lockedOffset) {
        if (isZoomLocked) {
            localScale = lockedScale
            localOffset = lockedOffset
        }
    }

    LaunchedEffect(pageIndex) {
        val bmp = withContext(Dispatchers.IO) {
            renderMutex.withLock {
                try {
                    val page = renderer.openPage(pageIndex)
                    val targetWidth = 1080
                    val ratio = page.height.toFloat() / page.width.toFloat()
                    val targetHeight = (targetWidth * ratio).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    bitmap
                } catch (_: Exception) {
                    null
                }
            }
        }
        pageBitmap = bmp
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val bmp = pageBitmap
        if (bmp != null) {
            val bmpRatio = (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.45f, 1.8f)

            // Calcula ancho y alto exactos que caben dentro de la pantalla en cualquier orientación
            val exactWidthDp: Dp
            val exactHeightDp: Dp
            if (maxContainerWidthDp / bmpRatio <= maxContainerHeightDp) {
                exactWidthDp = maxContainerWidthDp
                exactHeightDp = maxContainerWidthDp / bmpRatio
            } else {
                exactHeightDp = maxContainerHeightDp
                exactWidthDp = maxContainerHeightDp * bmpRatio
            }

            val pageShape = RoundedCornerShape(28.dp)

            Box(
                modifier = Modifier
                    .width(exactWidthDp)
                    .height(exactHeightDp)
                    .onSizeChanged { cardSize = it }
                    .graphicsLayer {
                        scaleX = effectiveScale
                        scaleY = effectiveScale
                        translationX = effectiveOffset.x
                        translationY = effectiveOffset.y
                        shape = pageShape
                        clip = true
                    }
                    .background(Color.White)
                    .border(
                        width = if (isCurrentPage) 1.5.dp else 1.dp,
                        color = if (isCurrentPage) frameBorderColor else Color.White.copy(alpha = 0.10f),
                        shape = pageShape
                    )
                    .pointerInput(isHighlightMode) {
                        if (!isHighlightMode) {
                            detectTapGestures(
                                onTap = { onToggleControls() }
                            )
                        }
                    }
                    .pointerInput(isHighlightMode, isZoomLocked, cardSize) {
                        if (!isHighlightMode) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var currentScale = effectiveScale
                                var currentOffset = effectiveOffset

                                do {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }

                                    if (pressedCount >= 2 || currentScale > 1.03f) {
                                        val zoom = if (isZoomLocked) 1f else event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val centroid = event.calculateCentroid(useCurrent = true)

                                        val newScale = (currentScale * zoom).coerceIn(1f, 4.5f)
                                        val newOffset = if (newScale > 1.03f) {
                                            val maxX = (cardSize.width * (newScale - 1f)) / 2f
                                            val maxY = (cardSize.height * (newScale - 1f)) / 2f
                                            val center = Offset(cardSize.width / 2f, cardSize.height / 2f)
                                            val focusShift = if (centroid != Offset.Unspecified) {
                                                (centroid - center) * (1f - zoom)
                                            } else {
                                                Offset.Zero
                                            }

                                            Offset(
                                                x = (currentOffset.x + pan.x * newScale + focusShift.x)
                                                    .coerceIn(-maxX, maxX),
                                                y = (currentOffset.y + pan.y * newScale + focusShift.y)
                                                    .coerceIn(-maxY, maxY)
                                            )
                                        } else {
                                            Offset.Zero
                                        }

                                        currentScale = newScale
                                        currentOffset = newOffset
                                        localScale = newScale
                                        localOffset = newOffset
                                        onScaleOrOffsetChanged(newScale, newOffset)

                                        event.changes.forEach {
                                            if (it.positionChanged()) it.consume()
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                    }
                    .then(
                        if (isHighlightMode) {
                            Modifier.pointerInput(pageIndex, activeColorHex) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        dragStart = start
                                        dragEnd = start
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        dragEnd = change.position
                                    },
                                    onDragEnd = {
                                        val s = dragStart
                                        val e = dragEnd
                                        val w = size.width.toFloat()
                                        val h = size.height.toFloat()
                                        if (s != null && e != null && w > 0f && h > 0f) {
                                            val sx = (min(s.x, e.x) / w).coerceIn(0f, 1f)
                                            val sy = (min(s.y, e.y) / h).coerceIn(0f, 1f)
                                            val ex = (max(s.x, e.x) / w).coerceIn(sx + 0.02f, 1f)
                                            val ey = max(max(s.y, e.y) / h, sy + 0.024f).coerceAtMost(1f)

                                            onAddHighlight(
                                                PdfHighlight(
                                                    pageIndex = pageIndex,
                                                    startX = sx,
                                                    startY = sy,
                                                    endX = ex,
                                                    endY = ey,
                                                    colorHex = activeColorHex
                                                )
                                            )
                                        }
                                        dragStart = null
                                        dragEnd = null
                                    },
                                    onDragCancel = {
                                        dragStart = null
                                        dragEnd = null
                                    }
                                )
                            }
                        } else Modifier
                    )
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Página ${pageIndex + 1}",
                    contentScale = ContentScale.FillBounds,
                    colorFilter = colorFilter,
                    modifier = Modifier.fillMaxSize()
                )

                Canvas(modifier = Modifier.fillMaxSize()) {
                    highlights.forEach { hl ->
                        val l = min(hl.startX, hl.endX) * size.width
                        val t = min(hl.startY, hl.endY) * size.height
                        val w = abs(hl.endX - hl.startX) * size.width
                        val h = max(abs(hl.endY - hl.startY), 0.024f) * size.height
                        drawRect(
                            color = Color(hl.colorHex),
                            topLeft = Offset(l, t),
                            size = Size(w, h)
                        )
                    }

                    val s = dragStart
                    val e = dragEnd
                    if (s != null && e != null) {
                        val l = min(s.x, e.x)
                        val t = min(s.y, e.y)
                        val w = abs(e.x - s.x)
                        val h = max(abs(e.y - s.y), size.height * 0.024f)
                        drawRect(
                            color = Color(activeColorHex),
                            topLeft = Offset(l, t),
                            size = Size(w, h)
                        )
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .width(fallbackWidthDp)
                    .height(fallbackHeightDp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = accentColor.copy(alpha = 0.7f))
            }
        }
    }
}