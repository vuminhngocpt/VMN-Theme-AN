package com.vmn.launchenr.ui

import android.content.Intent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.vmn.launchenr.data.AppIconCache
import com.vmn.launchenr.data.SystemWallpaperProvider
import com.vmn.launchenr.model.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.roundToInt

private data class DragOverlayState(
    val itemId: String,
    val isFolder: Boolean,
    val fromDock: Boolean,
    val sourcePageIndex: Int,
    val centerInRoot: Offset
)

private fun isOverDock(
    center: Offset,
    dockBounds: Rect,
    extraTopPx: Float,
    extraSidePx: Float,
    extraBottomPx: Float
): Boolean {
    if (dockBounds == Rect.Zero) return false
    val hitRect = Rect(
        left = dockBounds.left - extraSidePx,
        top = dockBounds.top - extraTopPx,
        right = dockBounds.right + extraSidePx,
        bottom = dockBounds.bottom + extraBottomPx
    )
    return hitRect.contains(center)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LauncherScreen(
    state: LauncherState,
    onStateChange: (LauncherState) -> Unit,
    onResetDefault: () -> Unit,
    onOpenRecents: () -> Unit = {}
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val latestState by rememberUpdatedState(state)
    val latestOnStateChange by rememberUpdatedState(onStateChange)
    val latestOnOpenRecents by rememberUpdatedState(onOpenRecents)

    var isEditMode by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showAddApp by remember { mutableStateOf(false) }
    var openFolderId by remember { mutableStateOf<String?>(null) }

    // Lắng nghe hình nền hệ thống từ SystemWallpaperProvider
    var systemWallpaper by remember {
        mutableStateOf(
            if (state.prefs.useSystemWallpaper) SystemWallpaperProvider.getCached() else null
        )
    }

    DisposableEffect(state.prefs.useSystemWallpaper) {
        if (!state.prefs.useSystemWallpaper) {
            systemWallpaper = null
            onDispose { }
        } else {
            val listenerId = SystemWallpaperProvider.registerListener { loaded ->
                systemWallpaper = loaded
            }
            val cached = SystemWallpaperProvider.requestLoad(context)
            if (cached != null) systemWallpaper = cached
            onDispose {
                SystemWallpaperProvider.unregisterListener(listenerId)
            }
        }
    }

    var rootTopLeft by remember { mutableStateOf(Offset.Zero) }
    var canvasTopLeft by remember { mutableStateOf(Offset.Zero) }
    var canvasBounds by remember { mutableStateOf(Rect.Zero) }
    var dockBounds by remember { mutableStateOf(Rect.Zero) }
    var pagerBounds by remember { mutableStateOf(Rect.Zero) }
    var dragOverlay by remember { mutableStateOf<DragOverlayState?>(null) }
    var isHoveringDock by remember { mutableStateOf(false) }
    var folderTargetId by remember { mutableStateOf<String?>(null) }
    var edgeTurnDir by remember { mutableIntStateOf(0) } // -1: trang trước, +1: trang sau, 0: không

    val latestDockBounds by rememberUpdatedState(dockBounds)
    val latestPagerBounds by rememberUpdatedState(pagerBounds)
    val latestCanvasTopLeft by rememberUpdatedState(canvasTopLeft)
    val latestCanvasBounds by rememberUpdatedState(canvasBounds)

    val tileWPx = with(density) { 74.dp.toPx() }
    val tileHPx = with(density) { 102.dp.toPx() }
    val iconCenterOffsetYPx = with(density) { 31.dp.toPx() }
    val edgeZonePx = with(density) { 36.dp.toPx() }
    val mergeRadiusPx = with(density) { 30.dp.toPx() }
    val dockHitTopPx = with(density) { 64.dp.toPx() }
    val dockHitSidePx = with(density) { 22.dp.toPx() }
    val dockHitBottomPx = with(density) { 24.dp.toPx() }
    val recentsSwipeThresholdPx = with(density) { 44.dp.toPx() }

    val pagerState = rememberPagerState(pageCount = { maxOf(1, state.pageCount) })
    val itemBoundsMap = remember { mutableStateMapOf<String, Rect>() }

    fun clearDragState() {
        dragOverlay = null
        isHoveringDock = false
        folderTargetId = null
        edgeTurnDir = 0
    }

    fun isNearTarget(center: Offset, rect: Rect): Boolean {
        val targetCenterY = rect.top + iconCenterOffsetYPx
        return hypot(center.x - rect.center.x, center.y - targetCenterY) < mergeRadiusPx
    }

    LaunchedEffect(Unit) {
        clearDragState()
    }

    DisposableEffect(Unit) {
        onDispose { clearDragState() }
    }

    LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress) {
        if (pagerState.isScrollInProgress) {
            clearDragState()
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        clearDragState()
        val current = pagerState.currentPage
        itemBoundsMap.keys.removeAll { key -> !key.startsWith("${current}_") }
    }

    LaunchedEffect(isEditMode) {
        if (!isEditMode) {
            clearDragState()
        }
    }

    // Tự động lật trang khi giữ item kéo ở mép trái/phải
    LaunchedEffect(dragOverlay?.itemId, edgeTurnDir) {
        val overlay = dragOverlay ?: return@LaunchedEffect
        if (overlay.fromDock || edgeTurnDir == 0 || pagerState.isScrollInProgress) return@LaunchedEffect
        delay(550L)
        if (pagerState.isScrollInProgress || dragOverlay?.itemId != overlay.itemId) return@LaunchedEffect
        val s = latestState
        val cur = pagerState.currentPage
        val targetPage = (cur + edgeTurnDir).coerceIn(0, maxOf(0, s.pageCount - 1))
        if (targetPage != cur) {
            val updated = s.placements.map { p ->
                if (p.itemId == overlay.itemId && p.isFolder == overlay.isFolder) {
                    p.copy(
                        pageIndex = targetPage,
                        normX = if (edgeTurnDir > 0) 0f else 1f
                    )
                } else p
            }
            latestOnStateChange(s.copy(placements = updated))
            clearDragState()
            pagerState.animateScrollToPage(targetPage)
        }
    }

    // Live FPS Counter
    var currentFps by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.prefs.showFps) {
        if (!state.prefs.showFps) return@LaunchedEffect
        var frames = 0
        var lastTime = System.nanoTime()
        while (true) {
            withFrameNanos { now ->
                frames++
                val diff = now - lastTime
                if (diff >= 1_000_000_000L) {
                    currentFps = ((frames * 1_000_000_000L) / diff).toInt()
                    frames = 0
                    lastTime = now
                }
            }
        }
    }

    val activePreset = DEFAULT_WALLPAPER_PRESETS.find { it.id == state.prefs.wallpaperPresetId }
        ?: DEFAULT_WALLPAPER_PRESETS.first()

    val isLight = state.prefs.themeMode == ThemeMode.LIGHT
    val textColor = if (isLight) Color(0xFF111827) else Color(0xFFF5F7FA)

    val infiniteTransition = rememberInfiniteTransition(label = "clouds")
    val cloudDrift1 by infiniteTransition.animateFloat(
        initialValue = -0.15f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(42000, easing = LinearEasing), RepeatMode.Restart),
        label = "c1"
    )
    val cloudDrift2 by infiniteTransition.animateFloat(
        initialValue = 1.1f,
        targetValue = -0.2f,
        animationSpec = infiniteRepeatable(tween(55000, easing = LinearEasing), RepeatMode.Restart),
        label = "c2"
    )

    val jiggle by infiniteTransition.animateFloat(
        initialValue = -1.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(tween(140, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "jiggle"
    )

    fun launchApp(app: AppItem) {
        clearDragState()
        val pkg = app.packageName ?: return
        val launch = runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
            ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        runCatching {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
        }
    }

    fun checkOverDock(center: Offset): Boolean =
        isOverDock(center, latestDockBounds, dockHitTopPx, dockHitSidePx, dockHitBottomPx)

    fun detectEdgeTurn(centerX: Float, pageIndex: Int, pageCount: Int): Int {
        val pBounds = latestPagerBounds
        if (pBounds == Rect.Zero) return 0
        return when {
            centerX <= pBounds.left + edgeZonePx && pageIndex > 0 -> -1
            centerX >= pBounds.right - edgeZonePx && pageIndex < pageCount - 1 -> 1
            else -> 0
        }
    }

    fun dropIntoDock(appId: String, fromDock: Boolean, dropCenter: Offset, currentPage: Int) {
        val s = latestState
        val dBounds = latestDockBounds
        if (appId !in s.apps) return

        val currentDock = s.dockAppIds.distinct().filter { it in s.apps }.take(4).toMutableList()
        val slotWidth = (dBounds.width / maxOf(1, if (fromDock) currentDock.size else 4)).coerceAtLeast(1f)
        val targetIdx = ((dropCenter.x - dBounds.left) / slotWidth)
            .toInt()
            .coerceIn(0, maxOf(0, currentDock.size - 1))

        if (fromDock) {
            val oldIdx = currentDock.indexOf(appId)
            if (oldIdx != -1 && oldIdx != targetIdx) {
                currentDock.removeAt(oldIdx)
                currentDock.add(targetIdx, appId)
                latestOnStateChange(s.copy(dockAppIds = currentDock))
            }
            return
        }

        val placementsWithoutApp = s.placements.filterNot { !it.isFolder && it.itemId == appId }
        if (appId in currentDock) {
            latestOnStateChange(s.copy(placements = placementsWithoutApp))
            return
        }

        if (currentDock.size < 4) {
            currentDock.add(appId)
            latestOnStateChange(s.copy(dockAppIds = currentDock, placements = placementsWithoutApp))
        } else {
            val swapIdx = ((dropCenter.x - dBounds.left) / (dBounds.width / 4f).coerceAtLeast(1f))
                .toInt()
                .coerceIn(0, 3)
            val evictedId = currentDock[swapIdx]
            currentDock[swapIdx] = appId
            val alreadyOnPage = placementsWithoutApp.any { !it.isFolder && it.itemId == evictedId }
            val nextPlacements = if (alreadyOnPage || evictedId !in s.apps) {
                placementsWithoutApp
            } else {
                placementsWithoutApp + PlacedItem(
                    itemId = evictedId,
                    isFolder = false,
                    pageIndex = currentPage,
                    normX = 0.08f,
                    normY = 0.72f
                )
            }
            latestOnStateChange(s.copy(dockAppIds = currentDock, placements = nextPlacements))
        }
    }

    fun mergeIntoFolder(draggedAppId: String, targetPlaced: PlacedItem, pageIndex: Int) {
        val s = latestState
        if (targetPlaced.itemId == draggedAppId || draggedAppId !in s.apps) return
        val withoutDragged = s.placements.filterNot { !it.isFolder && it.itemId == draggedAppId }
        val folders = s.folders.toMutableMap()

        if (targetPlaced.isFolder) {
            val existing = folders[targetPlaced.itemId] ?: return
            if (draggedAppId !in existing.appIds) {
                folders[targetPlaced.itemId] = existing.copy(appIds = existing.appIds + draggedAppId)
            }
            latestOnStateChange(
                s.copy(
                    folders = folders,
                    placements = withoutDragged.distinctBy { "${it.isFolder}_${it.itemId}" }
                )
            )
        } else {
            val folderId = "folder_${UUID.randomUUID().toString().take(8)}"
            folders[folderId] = FolderItem(
                id = folderId,
                name = "Thư mục",
                appIds = listOf(targetPlaced.itemId, draggedAppId).distinct()
            )
            val safeX = targetPlaced.normX.coerceIn(0f, 1f)
            val safeY = targetPlaced.normY.coerceIn(0f, 1f)
            val nextPlacements = (withoutDragged.filterNot { !it.isFolder && it.itemId == targetPlaced.itemId } +
                PlacedItem(
                    itemId = folderId,
                    isFolder = true,
                    pageIndex = pageIndex,
                    normX = safeX,
                    normY = safeY
                )).distinctBy { "${it.isFolder}_${it.itemId}" }
            latestOnStateChange(s.copy(folders = folders, placements = nextPlacements))
        }
    }

    val visibleDockIds = state.dockAppIds
        .distinct()
        .filter { state.apps.containsKey(it) }
        .take(4)

    val isPagerScrolling = pagerState.isScrollInProgress

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootTopLeft = it.boundsInRoot().topLeft }
    ) {
        // 1. System Wallpaper (với fallback sang Liquid Glass Gradient)
        val blurModifier = if (state.prefs.wallpaperBlurDp > 0) {
            Modifier.blur(state.prefs.wallpaperBlurDp.dp)
        } else Modifier

        val activeSystemBmp = if (state.prefs.useSystemWallpaper) systemWallpaper else null
        if (activeSystemBmp != null) {
            Image(
                bitmap = activeSystemBmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(blurModifier)
            )
            // Lớp phủ nhẹ giúp icon & chữ dễ đọc trên mọi hình nền
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (isLight) Color.White.copy(alpha = 0.14f)
                        else Color.Black.copy(alpha = 0.18f)
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(blurModifier)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(activePreset.startColor),
                                Color(activePreset.midColor),
                                Color(activePreset.endColor)
                            )
                        )
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cloudColor = if (isLight) Color.White.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.055f)
                    drawCircle(
                        color = cloudColor,
                        radius = size.minDimension * 0.45f,
                        center = Offset(size.width * cloudDrift1, size.height * 0.22f)
                    )
                    drawCircle(
                        color = cloudColor,
                        radius = size.minDimension * 0.38f,
                        center = Offset(size.width * cloudDrift2, size.height * 0.62f)
                    )
                }
            }
        }

        // 2. Main Foreground Layout
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            if (isEditMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassPillButton("Cài đặt", Icons.Rounded.Settings) { showSettings = true }
                    GlassPillButton("+ Trang", null) {
                        val s = latestState
                        val nextCount = s.pageCount + 1
                        latestOnStateChange(s.copy(pageCount = nextCount))
                        scope.launch { pagerState.animateScrollToPage(nextCount - 1) }
                    }
                    if (state.pageCount > 1) {
                        GlassPillButton("Xoá trang", null) {
                            val s = latestState
                            val delIdx = pagerState.currentPage
                            val targetIdx = if (delIdx > 0) delIdx - 1 else 0
                            val updatedPlacements = s.placements.map { p ->
                                when {
                                    p.pageIndex == delIdx -> p.copy(pageIndex = targetIdx)
                                    p.pageIndex > delIdx -> p.copy(pageIndex = p.pageIndex - 1)
                                    else -> p
                                }
                            }
                            latestOnStateChange(
                                s.copy(
                                    pageCount = maxOf(1, s.pageCount - 1),
                                    placements = updatedPlacements
                                )
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            clearDragState()
                            isEditMode = false
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text("Xong", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(12.dp))
            }

            // 3. Horizontal Pager with Free-Form (x, y) Coordinate Canvas
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                userScrollEnabled = dragOverlay == null &&
                    !isHoveringDock &&
                    openFolderId == null &&
                    !showSettings &&
                    !showAddApp,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onGloballyPositioned { pagerBounds = it.boundsInRoot() }
            ) { pageIndex ->
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .onGloballyPositioned { coords ->
                            if (pageIndex == pagerState.currentPage) {
                                val rect = coords.boundsInRoot()
                                canvasBounds = rect
                                canvasTopLeft = rect.topLeft
                            }
                        }
                ) {
                    val canvasW = constraints.maxWidth.toFloat()
                    val canvasH = constraints.maxHeight.toFloat()
                    val maxX = maxOf(0f, canvasW - tileWPx)
                    val maxY = maxOf(0f, canvasH - tileHPx)
                    val pageItems = state.placements.filter { it.pageIndex == pageIndex }

                    pageItems.forEach { placed ->
                        val boundsKey = "${pageIndex}_${placed.isFolder}_${placed.itemId}"
                        key(pageIndex, placed.isFolder, placed.itemId) {
                            var totalDragDelta by remember(placed.itemId, placed.isFolder, pageIndex) {
                                mutableStateOf(Offset.Zero)
                            }
                            var dragStartCenter by remember(placed.itemId, placed.isFolder, pageIndex) {
                                mutableStateOf(Offset.Zero)
                            }

                            val baseX = (placed.normX.coerceIn(0f, 1f)) * maxX
                            val baseY = (placed.normY.coerceIn(0f, 1f)) * maxY
                            val pxX = (baseX + totalDragDelta.x).coerceIn(0f, maxX)
                            val pxY = (baseY + totalDragDelta.y).coerceIn(0f, maxY)

                            val isDraggingThis = dragOverlay?.itemId == placed.itemId &&
                                dragOverlay?.isFolder == placed.isFolder &&
                                dragOverlay?.sourcePageIndex == pageIndex &&
                                !dragOverlay!!.fromDock
                            val isFolderTarget = folderTargetId == placed.itemId

                            val dragModifier = if (isEditMode && !isPagerScrolling) {
                                Modifier.pointerInput(pageIndex, placed.itemId, placed.isFolder, canvasW, canvasH, isEditMode) {
                                    detectDragGestures(
                                        onDragStart = { _ ->
                                            if (pagerState.isScrollInProgress) return@detectDragGestures
                                            val cBounds = latestCanvasBounds
                                            val origin = if (cBounds != Rect.Zero) cBounds.topLeft else latestCanvasTopLeft
                                            val startCenter = Offset(
                                                origin.x + baseX + tileWPx / 2f,
                                                origin.y + baseY + iconCenterOffsetYPx
                                            )
                                            totalDragDelta = Offset.Zero
                                            dragStartCenter = startCenter
                                            dragOverlay = DragOverlayState(
                                                itemId = placed.itemId,
                                                isFolder = placed.isFolder,
                                                fromDock = false,
                                                sourcePageIndex = pageIndex,
                                                centerInRoot = startCenter
                                            )
                                        },
                                        onDragEnd = {
                                            val s = latestState
                                            val activePage = pagerState.currentPage
                                            val currentItems = s.placements.filter { it.pageIndex == activePage }
                                            val center = dragStartCenter + totalDragDelta
                                            val droppedOnDock = !placed.isFolder && checkOverDock(center)
                                            val targetMerge = if (!droppedOnDock) {
                                                currentItems.firstOrNull { other ->
                                                    other.itemId != placed.itemId &&
                                                        !(placed.isFolder && other.isFolder) &&
                                                        itemBoundsMap["${activePage}_${other.isFolder}_${other.itemId}"]?.let { rect ->
                                                            isNearTarget(center, rect)
                                                        } == true
                                                }
                                            } else null

                                            totalDragDelta = Offset.Zero
                                            when {
                                                droppedOnDock -> dropIntoDock(placed.itemId, false, center, activePage)
                                                targetMerge != null -> {
                                                    if (placed.isFolder && !targetMerge.isFolder) {
                                                        mergeIntoFolder(targetMerge.itemId, placed, activePage)
                                                    } else {
                                                        mergeIntoFolder(placed.itemId, targetMerge, activePage)
                                                    }
                                                }
                                                else -> {
                                                    val cBounds = latestCanvasBounds
                                                    val origin = if (cBounds != Rect.Zero) cBounds.topLeft else latestCanvasTopLeft
                                                    val effectiveW = if (cBounds != Rect.Zero) cBounds.width else canvasW
                                                    val effectiveH = if (cBounds != Rect.Zero) cBounds.height else canvasH
                                                    val safeMaxX = maxOf(0f, effectiveW - tileWPx)
                                                    val safeMaxY = maxOf(0f, effectiveH - tileHPx)
                                                    val localLeft = (center.x - origin.x - tileWPx / 2f).coerceIn(0f, safeMaxX)
                                                    val localTop = (center.y - origin.y - iconCenterOffsetYPx).coerceIn(0f, safeMaxY)
                                                    val relX = if (safeMaxX > 0f) (localLeft / safeMaxX).coerceIn(0f, 1f) else 0f
                                                    val relY = if (safeMaxY > 0f) (localTop / safeMaxY).coerceIn(0f, 1f) else 0f
                                                    val updated = s.placements.map {
                                                        if (it.itemId == placed.itemId && it.isFolder == placed.isFolder) {
                                                            it.copy(pageIndex = activePage, normX = relX, normY = relY)
                                                        } else it
                                                    }
                                                    latestOnStateChange(s.copy(placements = updated))
                                                }
                                            }
                                            clearDragState()
                                        },
                                        onDragCancel = {
                                            totalDragDelta = Offset.Zero
                                            clearDragState()
                                        },
                                        onDrag = { change, amount ->
                                            if (pagerState.isScrollInProgress) {
                                                totalDragDelta = Offset.Zero
                                                clearDragState()
                                                return@detectDragGestures
                                            }
                                            change.consume()
                                            totalDragDelta += amount
                                            val nextCenter = dragStartCenter + totalDragDelta
                                            dragOverlay = DragOverlayState(
                                                itemId = placed.itemId,
                                                isFolder = placed.isFolder,
                                                fromDock = false,
                                                sourcePageIndex = pageIndex,
                                                centerInRoot = nextCenter
                                            )
                                            val overDock = !placed.isFolder && checkOverDock(nextCenter)
                                            isHoveringDock = overDock
                                            edgeTurnDir = if (!overDock) {
                                                detectEdgeTurn(nextCenter.x, pagerState.currentPage, latestState.pageCount)
                                            } else 0
                                            folderTargetId = if (!overDock && edgeTurnDir == 0) {
                                                val activePage = pagerState.currentPage
                                                latestState.placements
                                                    .filter { it.pageIndex == activePage }
                                                    .firstOrNull { other ->
                                                        other.itemId != placed.itemId &&
                                                            !(placed.isFolder && other.isFolder) &&
                                                            itemBoundsMap["${activePage}_${other.isFolder}_${other.itemId}"]?.let { rect ->
                                                                isNearTarget(nextCenter, rect)
                                                            } == true
                                                    }?.itemId
                                            } else null
                                        }
                                    )
                                }
                            } else Modifier

                            Box(
                                modifier = Modifier
                                    .zIndex(if (isDraggingThis) 20f else 1f)
                                    .offset { IntOffset(pxX.roundToInt(), pxY.roundToInt()) }
                                    .onGloballyPositioned { coords ->
                                        if (pageIndex == pagerState.currentPage && !pagerState.isScrollInProgress) {
                                            itemBoundsMap[boundsKey] = coords.boundsInRoot()
                                        }
                                    }
                                    .graphicsLayer {
                                        rotationZ = if (isEditMode) jiggle else 0f
                                        scaleX = if (isFolderTarget) 1.15f else 1f
                                        scaleY = if (isFolderTarget) 1.15f else 1f
                                        alpha = if (isDraggingThis) 0.08f else 1f
                                    }
                                    .then(dragModifier)
                            ) {
                                if (placed.isFolder) {
                                    val folder = state.folders[placed.itemId]
                                    if (folder != null) {
                                        FolderTile(
                                            folder = folder,
                                            apps = state.apps,
                                            textColor = textColor,
                                            isEditMode = isEditMode,
                                            isScrolling = isPagerScrolling,
                                            onClick = {
                                                if (!isEditMode && !isPagerScrolling) {
                                                    clearDragState()
                                                    openFolderId = folder.id
                                                }
                                            }
                                        )
                                    }
                                } else {
                                    val app = state.apps[placed.itemId]
                                    if (app != null) {
                                        AppIconTile(
                                            app = app,
                                            textColor = textColor,
                                            isEditMode = isEditMode,
                                            isScrolling = isPagerScrolling,
                                            onRemove = {
                                                val s = latestState
                                                latestOnStateChange(
                                                    s.copy(
                                                        placements = s.placements.filterNot { !it.isFolder && it.itemId == app.id },
                                                        removedAppIds = (s.removedAppIds + app.id).distinct()
                                                    )
                                                )
                                            },
                                            onClick = {
                                                if (isEditMode || isPagerScrolling) return@AppIconTile
                                                launchApp(app)
                                            },
                                            onLongClick = { isEditMode = true }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Page Indicator Dots + Swipe Up Gesture for Recents
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .pointerInput(isEditMode, dragOverlay) {
                        if (isEditMode || dragOverlay != null) return@pointerInput
                        var accumulatedUp = 0f
                        var triggered = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                accumulatedUp = 0f
                                triggered = false
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (dragAmount < 0f) {
                                    accumulatedUp += -dragAmount
                                    if (!triggered && accumulatedUp >= recentsSwipeThresholdPx) {
                                        triggered = true
                                        change.consume()
                                        latestOnOpenRecents()
                                    }
                                }
                            },
                            onDragEnd = { accumulatedUp = 0f },
                            onDragCancel = { accumulatedUp = 0f }
                        )
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(maxOf(1, state.pageCount)) { idx ->
                    val active = idx == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .height(6.dp)
                            .width(if (active) 18.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.35f))
                            .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                    )
                }
            }

            // 5. Editable Floating Dock (borderless by default)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .onGloballyPositioned { dockBounds = it.boundsInRoot() }
                    .then(
                        if (isHoveringDock) {
                            Modifier
                                .clip(RoundedCornerShape(30.dp))
                                .border(
                                    width = 2.dp,
                                    color = Color(0xFFFFD479),
                                    shape = RoundedCornerShape(30.dp)
                                )
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                visibleDockIds.forEach { appId ->
                    val app = state.apps[appId] ?: return@forEach
                    var dockItemCenter by remember(appId) { mutableStateOf(Offset.Zero) }
                    var dockDragDelta by remember(appId) { mutableStateOf(Offset.Zero) }
                    var dockStartCenter by remember(appId) { mutableStateOf(Offset.Zero) }
                    val isDraggingThis = dragOverlay?.itemId == appId && dragOverlay!!.fromDock

                    val dockDragModifier = if (isEditMode && !isPagerScrolling) {
                        Modifier.pointerInput(appId, isEditMode) {
                            detectDragGestures(
                                onDragStart = { _ ->
                                    if (pagerState.isScrollInProgress) return@detectDragGestures
                                    dockDragDelta = Offset.Zero
                                    dockStartCenter = dockItemCenter
                                    dragOverlay = DragOverlayState(
                                        itemId = appId,
                                        isFolder = false,
                                        fromDock = true,
                                        sourcePageIndex = pagerState.currentPage,
                                        centerInRoot = dockItemCenter
                                    )
                                },
                                onDragEnd = {
                                    val s = latestState
                                    val cBounds = latestCanvasBounds
                                    val origin = if (cBounds != Rect.Zero) cBounds.topLeft else latestCanvasTopLeft
                                    val pMaxX = maxOf(
                                        1f,
                                        (if (cBounds != Rect.Zero) cBounds.width else latestPagerBounds.width) - tileWPx
                                    )
                                    val pMaxY = maxOf(
                                        1f,
                                        (if (cBounds != Rect.Zero) cBounds.height else latestPagerBounds.height) - tileHPx
                                    )
                                    val center = dockStartCenter + dockDragDelta
                                    dockDragDelta = Offset.Zero
                                    if (checkOverDock(center)) {
                                        dropIntoDock(appId, true, center, pagerState.currentPage)
                                    } else {
                                        val newDock = s.dockAppIds.filterNot { it == appId }
                                        val relX = ((center.x - origin.x - tileWPx / 2f) / pMaxX).coerceIn(0f, 1f)
                                        val relY = ((center.y - origin.y - iconCenterOffsetYPx) / pMaxY).coerceIn(0f, 1f)
                                        val promoted = PlacedItem(
                                            itemId = appId,
                                            isFolder = false,
                                            pageIndex = pagerState.currentPage,
                                            normX = relX,
                                            normY = relY
                                        )
                                        latestOnStateChange(
                                            s.copy(
                                                dockAppIds = newDock,
                                                placements = s.placements.filterNot { !it.isFolder && it.itemId == appId } + promoted
                                            )
                                        )
                                    }
                                    clearDragState()
                                },
                                onDragCancel = {
                                    dockDragDelta = Offset.Zero
                                    clearDragState()
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dockDragDelta += amount
                                    val nextCenter = dockStartCenter + dockDragDelta
                                    dragOverlay = DragOverlayState(
                                        itemId = appId,
                                        isFolder = false,
                                        fromDock = true,
                                        sourcePageIndex = pagerState.currentPage,
                                        centerInRoot = nextCenter
                                    )
                                    isHoveringDock = checkOverDock(nextCenter)
                                }
                            )
                        }
                    } else Modifier

                    Box(
                        modifier = Modifier
                            .zIndex(if (isDraggingThis) 20f else 1f)
                            .onGloballyPositioned { dockItemCenter = it.boundsInRoot().center }
                            .graphicsLayer {
                                rotationZ = if (isEditMode) jiggle else 0f
                                alpha = if (isDraggingThis) 0.08f else 1f
                            }
                            .then(dockDragModifier)
                    ) {
                        AppIconTile(
                            app = app,
                            textColor = textColor,
                            isEditMode = isEditMode,
                            isScrolling = isPagerScrolling,
                            onRemove = {
                                val s = latestState
                                val remainingDock = s.dockAppIds.filterNot { it == app.id }
                                val alreadyOnPage = s.placements.any { !it.isFolder && it.itemId == app.id }
                                val nextPlacements = if (alreadyOnPage) {
                                    s.placements
                                } else {
                                    s.placements + PlacedItem(
                                        itemId = app.id,
                                        isFolder = false,
                                        pageIndex = pagerState.currentPage,
                                        normX = 0.12f,
                                        normY = 0.65f
                                    )
                                }
                                latestOnStateChange(
                                    s.copy(
                                        dockAppIds = remainingDock,
                                        placements = nextPlacements
                                    )
                                )
                            },
                            onClick = {
                                if (isEditMode || isPagerScrolling) return@AppIconTile
                                launchApp(app)
                            },
                            onLongClick = { isEditMode = true }
                        )
                    }
                }
                if (isEditMode && visibleDockIds.size < 4) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.5.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .clickable { showAddApp = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Thêm vào Dock", tint = textColor)
                    }
                }
            }
        }

        // Edge-turn indicator pill while dragging near left/right edge
        if (dragOverlay != null && !dragOverlay!!.fromDock && edgeTurnDir != 0) {
            val isLeft = edgeTurnDir < 0
            Box(
                modifier = Modifier
                    .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 6.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 14.dp)
            ) {
                Icon(
                    imageVector = if (isLeft) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Color(0xFFFFD479)
                )
            }
        }

        // Floating Drag Preview Overlay (aligned to real tile size & Offscreen compositing)
        dragOverlay?.let { overlay ->
            val localX = overlay.centerInRoot.x - rootTopLeft.x - tileWPx / 2f
            val localY = overlay.centerInRoot.y - rootTopLeft.y - iconCenterOffsetYPx
            Box(
                modifier = Modifier
                    .zIndex(30f)
                    .offset { IntOffset(localX.roundToInt(), localY.roundToInt()) }
                    .graphicsLayer {
                        scaleX = 1.12f
                        scaleY = 1.12f
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
            ) {
                if (overlay.isFolder) {
                    val folder = state.folders[overlay.itemId]
                    if (folder != null) {
                        FolderTile(
                            folder = folder,
                            apps = state.apps,
                            textColor = textColor,
                            isEditMode = false,
                            isScrolling = false,
                            onClick = {}
                        )
                    }
                } else {
                    val app = state.apps[overlay.itemId]
                    if (app != null) {
                        AppIconTile(
                            app = app,
                            textColor = textColor,
                            isEditMode = false,
                            isScrolling = false,
                            onRemove = {},
                            onClick = {},
                            onLongClick = {}
                        )
                    }
                }
            }
        }

        // Optional live FPS badge
        if (state.prefs.showFps) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("$currentFps FPS", color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    // Folder Modal
    openFolderId?.let { fId ->
        val folder = state.folders[fId]
        if (folder != null) {
            Dialog(onDismissRequest = { openFolderId = null }) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color(0xE6181C26))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(28.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(folder.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(14.dp))
                    folder.appIds.chunked(3).forEach { rowIds ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowIds.forEach { aId ->
                                val app = state.apps[aId] ?: return@forEach
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    AppIconTile(
                                        app = app,
                                        textColor = Color.White,
                                        isEditMode = false,
                                        isScrolling = false,
                                        onRemove = {},
                                        onClick = {
                                            openFolderId = null
                                            launchApp(app)
                                        },
                                        onLongClick = {}
                                    )
                                    TextButton(onClick = {
                                        val s = latestState
                                        val remaining = folder.appIds.filterNot { it == aId }
                                        val newFolders = s.folders.toMutableMap()
                                        var newPlacements = s.placements.toMutableList()
                                        val slotIdx = remaining.size
                                        val outX = (0.12f + (slotIdx % 3) * 0.25f).coerceIn(0f, 1f)
                                        val outY = (0.18f + (slotIdx / 3) * 0.22f).coerceIn(0f, 1f)
                                        if (remaining.size <= 1) {
                                            newFolders.remove(fId)
                                            newPlacements = newPlacements.filterNot { it.itemId == fId }.toMutableList()
                                            remaining.firstOrNull()?.let { lastId ->
                                                newPlacements.add(PlacedItem(lastId, false, pagerState.currentPage, 0.14f, 0.18f))
                                            }
                                            openFolderId = null
                                        } else {
                                            newFolders[fId] = folder.copy(appIds = remaining)
                                        }
                                        newPlacements.add(PlacedItem(aId, false, pagerState.currentPage, outX, outY))
                                        latestOnStateChange(
                                            s.copy(
                                                folders = newFolders,
                                                placements = newPlacements.distinctBy { "${it.isFolder}_${it.itemId}" }
                                            )
                                        )
                                    }) {
                                        Text("↗ Ra ngoài", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            state = state,
            onDismiss = { showSettings = false },
            onUpdatePrefs = { prefs -> latestOnStateChange(latestState.copy(prefs = prefs)) },
            onAddPage = { latestOnStateChange(latestState.copy(pageCount = latestState.pageCount + 1)) },
            onResetDefault = {
                onResetDefault()
                showSettings = false
            }
        )
    }

    if (showAddApp) {
        AddAppSheet(
            state = state,
            currentPage = pagerState.currentPage,
            onDismiss = { showAddApp = false },
            onRestoreApp = { appId ->
                val s = latestState
                val nextDock = if (s.dockAppIds.size < 4 && appId !in s.dockAppIds && appId in s.apps) {
                    s.dockAppIds + appId
                } else s.dockAppIds
                latestOnStateChange(
                    s.copy(
                        dockAppIds = nextDock,
                        removedAppIds = s.removedAppIds.filterNot { it == appId },
                        placements = if (appId in nextDock) s.placements else {
                            (s.placements + PlacedItem(appId, false, pagerState.currentPage, 0.1f, 0.1f))
                                .distinctBy { "${it.isFolder}_${it.itemId}" }
                        }
                    )
                )
            }
        )
    }
}

@Composable
private fun GlassPillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppIconTile(
    app: AppItem,
    textColor: Color,
    isEditMode: Boolean,
    isScrolling: Boolean,
    onRemove: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    var iconBitmap by remember(app.packageName) {
        mutableStateOf(AppIconCache.getIcon(context, app.packageName))
    }

    DisposableEffect(app.packageName) {
        val callback: (ImageBitmap?) -> Unit = { loaded -> iconBitmap = loaded }
        AppIconCache.registerListener(app.packageName, callback)
        onDispose { AppIconCache.unregisterListener(app.packageName, callback) }
    }

    Column(
        modifier = Modifier.width(74.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.size(62.dp)) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (iconBitmap != null) Color.Transparent else Color(app.accentColor))
                    .combinedClickable(
                        enabled = !isEditMode && !isScrolling,
                        onClick = onClick,
                        onLongClick = onLongClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                iconBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp,
                        contentDescription = app.label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } ?: Text(
                    text = app.label.take(1).uppercase(),
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (isEditMode) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .align(Alignment.TopStart)
                        .clip(CircleShape)
                        .background(Color(0xFFFF3B30))
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Gỡ", tint = Color.White, modifier = Modifier.size(13.dp))
                }
            }
            if (!app.badge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFF3B30))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(app.badge, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = app.label,
            color = textColor,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun FolderTile(
    folder: FolderItem,
    apps: Map<String, AppItem>,
    textColor: Color,
    isEditMode: Boolean,
    isScrolling: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .width(74.dp)
            .clickable(enabled = !isEditMode && !isScrolling, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.22f))
                .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                .padding(6.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                folder.appIds.take(4).chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pair.forEach { aId ->
                            val app = apps[aId]
                            var bmp by remember(app?.packageName) {
                                mutableStateOf(AppIconCache.getIcon(context, app?.packageName))
                            }
                            DisposableEffect(app?.packageName) {
                                val callback: (ImageBitmap?) -> Unit = { loaded -> bmp = loaded }
                                AppIconCache.registerListener(app?.packageName, callback)
                                onDispose { AppIconCache.unregisterListener(app?.packageName, callback) }
                            }
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(app?.accentColor ?: 0xFF888888)),
                                contentAlignment = Alignment.Center
                            ) {
                                bmp?.let {
                                    Image(
                                        bitmap = it,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = folder.name,
            color = textColor,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
