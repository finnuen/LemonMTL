package lemon.mtl.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import lemon.mtl.domain.Frames
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer
import lemon.mtl.render.PageRenderer
import lemon.mtl.render.FontProvider
import lemon.mtl.render.hitText
import lemon.mtl.ui.editor.canvas.CanvasComposite
import lemon.mtl.ui.editor.canvas.CanvasGestureHost
import lemon.mtl.ui.editor.canvas.CanvasInteraction
import lemon.mtl.ui.editor.canvas.CanvasViewport
import lemon.mtl.ui.editor.canvas.ROTATE_GRIP_DP
import lemon.mtl.ui.editor.canvas.canvasGestures
import lemon.mtl.ui.editor.canvas.drawBrushCursor
import lemon.mtl.ui.editor.canvas.drawDashedRect
import lemon.mtl.ui.editor.canvas.drawDraft
import lemon.mtl.ui.editor.canvas.LiveStroke
import lemon.mtl.ui.editor.canvas.drawBrushLoupe
import lemon.mtl.ui.editor.canvas.drawLoupe
import lemon.mtl.ui.editor.canvas.LayerMenuOverlay
import lemon.mtl.ui.editor.canvas.drawRotateGrip
import lemon.mtl.ui.editor.canvas.drawSelection
import lemon.mtl.ui.theme.LemonColors
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.Tool
import lemon.mtl.vm.UiState

/** The red used for the remove-brush highlighter. */
private val HIGHLIGHT_RED = Color(0xFFE53935)

/**
 * The canvas: composited page, selection chrome, and tool gestures.
 *
 * Text is rendered into one page-sized bitmap and reused until the scene
 * changes, so dragging a box does not re-fit every other layer on the page. A
 * gesture in progress hides its layer from that bitmap and draws it live
 * instead, which keeps the drag at 60 fps.
 *
 * Brush and eraser strokes are previewed while the finger is down: the brush
 * draws its colour, the eraser clips the original artwork back in, so erasing
 * looks like erasing before the release writes the overlay. The canvas is
 * clipped to its own bounds: zoomed-in artwork must not paint over the title
 * bar above it.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EditorCanvas(
    context: android.content.Context,
    state: UiState,
    page: Page,
    source: Bitmap?,
    cleanup: Bitmap?,
    fontStack: List<String>,
    textDefaults: TextDefaults,
    viewport: CanvasViewport,
    /** The gesture state and the rendered page, shared with the loupe overlay (1.364). */
    interaction: CanvasInteraction,
    composite: CanvasComposite,
    editingId: String?,
    /** The box to keep above the keyboard: an inline edit or a size field. */
    focusId: String?,
    onSelect: (String?, Boolean) -> Unit,
    onStartEdit: (String) -> Unit,
    /** Commit the open editor but keep the canvas zoomed: another box takes over. */
    onHandOffEdit: () -> Unit,
    onSelectMany: (Set<String>) -> Unit,
    onRestoreSelection: (Set<String>) -> Unit,
    /** The layer menu's Hide: hide the selected boxes. */
    onHideLayers: (Set<String>) -> Unit,
    onDeleteLayer: (String) -> Unit,
    /** The layer menu's Delete: delete the selected boxes. */
    onDeleteLayers: (Set<String>) -> Unit,
    /** Broom hold: delete a text box together with its cleanup area (1.390). */
    onDeleteLayerWithCleanup: (String) -> Unit,
    /** The layer menu's Process: stages 2-5 on the selected boxes (1.354, 1.405). */
    onProcessTexts: (Set<String>) -> Unit,
    onMoveLayer: (String, Float, Float) -> Unit,
    onResizeLayer: (String, Box) -> Unit,
    onRotateLayer: (String, Float) -> Unit,
    onCreateText: (Box) -> Unit,
    onRemove: (List<Pair<Box, Float>>) -> Unit,
    onPaint: (List<Pair<Box, Float>>, Boolean) -> Unit,
    onPickColor: (Long) -> Unit,
    brushColor: Long,
    brushSize: Float,
    showBorders: Boolean,
    /** How strongly a filling tool draws the cleanup overlay; its own Cleanup box (1.347). */
    cleanupOpacity: Float = 1f,
    /** How strongly the eye's own slider draws it; a value of its own (1.173). */
    cleanupViewOpacity: Float = 1f,
    /** The opacity row is open, so show the cleanup at it whatever the tool. */
    cleanupPreview: Boolean = false,
    /** The Properties mask layer's eye: a tinted wash over the page. */
    mask: Bitmap? = null,
    /** How strongly the wash is drawn; the filling tools' slider (1.239). */
    maskAlpha: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    // The last measured dragged layer. Its fit depends on the text, the frame's
    // size and the typography, never on where the box is, so a drag keeps this
    // and only moves it (1.323); a resize changes the size each frame and misses.
    val dragMeasure = remember(page.id) { DragMeasure() }
    // One render at a time: a cancelled effect keeps drawing its back buffer
    // while the next one starts, and two writers on one bitmap can show a
    // half-drawn page (a white block) until the next redraw.
    val renderLock = remember { Mutex() }
    var menu by remember(page.id) { mutableStateOf<LayerMenuState?>(null) }
    val sourceImage = remember(source) { source?.asImageBitmap() }
    // A face that finishes downloading redraws the page in it.
    val fontRevision by FontProvider.revision.collectAsState()
    // Two sliders, two values (1.173): the strip's own while a filling tool is
    // in hand, the eye's separate one for looking at the page, and the page as
    // it exports (full strength) under every other tool. The tool's value wins
    // when both could apply, because that is the slider on screen then.
    val fillingTool = state.tool == Tool.ERASER || state.tool == Tool.REMOVE
    val cleanupAlpha = when {
        fillingTool -> cleanupOpacity
        cleanupPreview -> cleanupViewOpacity
        else -> 1f
    }

    // The eye's open opacity row used to tint the overlay red; the mask now has
    // its own box, so the cleanup is drawn as itself at the view's opacity
    // (1.350). The eraser and the remove (inpaint) brush draw it as the cleanup
    // under the red mask, so the previous fills and the hole about to be made
    // read as two layers (1.238).
    // Holding the eye opens its opacity row, and the page has to come back for
    // the slider to mean anything: a crossed eye plus an open row kept the
    // text and the cleanup hidden, so the number changed over a blank page
    // (1.172). The peek is still what the eye's state says once the row closes.
    val hidden = state.hideAllLayers && !cleanupPreview
    // The row is about the cleanup, so while it is open the overlay is drawn
    // even if its own eye in Properties is off. The eraser and the remove
    // brush edit the cleanup, so it is drawn under them too: artwork, then the
    // cleanup, then the red mask on top (1.238).
    val cleanupDrawn = !hidden && (page.cleanupVisible || cleanupPreview || fillingTool)
    // The paint tools work on the artwork: the text layers step out of the way
    // while one is in hand, so a translated line does not cover the patch being
    // painted (1.204). The composite is what the canvas and the loupe both
    // sample, so the two agree; Select, Text and the picker keep the words.
    val paintingTool = state.tool == Tool.BRUSH ||
        state.tool == Tool.ERASER ||
        state.tool == Tool.REMOVE
    // The last page this canvas fitted. Every page switch fits; a height change
    // (the inline editor's keyboard, a sheet) does not.
    var lastFittedPage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(
        page,
        source,
        cleanup,
        fontStack,
        textDefaults,
        interaction.hiddenLayerId,
        hidden,
        paintingTool,
        page.cleanupVisible,
        cleanupDrawn,
        cleanupAlpha,
        fontRevision,
        mask,
        maskAlpha,
    ) {
        // Hide-all is a peek at the artwork: the composite is built without
        // text and without the cleanup overlay, so nothing else has to know.
        val renderPage = if (hidden || paintingTool) page.copy(text = emptyList()) else page
        val renderCleanup = if (cleanupDrawn) cleanup else null
        val rendered = withContext(Dispatchers.Default) {
            renderLock.withLock {
                composite.render(
                    context,
                    renderPage,
                    source,
                    renderCleanup,
                    fontStack,
                    interaction.hiddenLayerId,
                    textDefaults,
                    cleanupAlpha,
                    if (hidden) null else mask,
                    if (hidden) 0f else maskAlpha,
                )
            }
        }
        // This effect may have been cancelled while the native draw ran; the
        // new page's render must be the one that lands.
        currentCoroutineContext().ensureActive()
        composite.publish(rendered)
    }

    val host = remember(page.id) {
        CanvasGestureHost(
            page = page,
            tool = state.tool,
            selectedTexts = state.selectedTexts,
            brushSize = brushSize,
            viewport = viewport,
            interaction = interaction,
        )
    }
    SideEffect {
        host.page = page
        host.tool = state.tool
        host.selectedTexts = state.selectedTexts
        host.textHidden = state.hideAllLayers
        host.brushSize = brushSize
        host.onSelect = onSelect
        host.onSelectMany = onSelectMany
        host.onRestoreSelection = onRestoreSelection
        host.onEditText = onStartEdit
        host.onDeleteLayer = onDeleteLayer
        host.onDeleteLayerWithCleanup = onDeleteLayerWithCleanup
        host.onHandOffEdit = onHandOffEdit
        host.onLongPress = { id, at, before ->
            menu = LayerMenuState(id, at, before)
        }
        host.onDismissLayerMenu = { menu = null }
        host.onZoomAt = { at -> viewport.zoomAt(1.75f, at) }
        host.editingId = editingId
        host.onMove = { id, dx, dy -> onMoveLayer(id, dx, dy) }
        host.onResize = onResizeLayer
        host.onRotate = onRotateLayer
        host.onCreateText = onCreateText
        host.onRemove = onRemove
        host.onPaint = onPaint
        host.onPickColor = onPickColor
        host.sample = { point -> composite.sample(point) }
        // A tap is aimed at what is drawn; the composite recorded each
        // layer's line rectangles while it painted them.
        host.textAt = { x, y, slop -> hitText(page, composite.textHits, x, y, slop)?.id }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val viewWidth = constraints.maxWidth.toFloat()
        val viewHeight = constraints.maxHeight.toFloat()

        LaunchedEffect(viewWidth, viewHeight, page.id) {
            if (viewWidth > 0f && viewHeight > 0f && page.width > 0) {
                viewport.attachView(Size(viewWidth, viewHeight), page.width, page.height)
                // Every page switch fits the new page to the screen: the next
                // page need not share the previous page's dimensions, and a
                // kept zoom leaves it cropped or tiny. The first fit is
                // immediate; later ones wait for the canvas to settle (the
                // inline editor's keyboard, a go-to dialog), because a fit
                // measured against a short canvas lands at the wrong zoom.
                if (lastFittedPage != page.id || viewport.fitRequested) {
                    if (lastFittedPage != null || viewport.fitRequested) delay(350)
                    viewport.fit()
                    viewport.hasFitted = true
                    viewport.fitRequested = false
                    lastFittedPage = page.id
                }
            }
        }

        // The inline editor removes height from the canvas (the card is a row
        // under it, and the IME shrinks the window). Re-aim at the box whenever
        // that height changes, so the box ends up in the middle of whatever is
        // left rather than under the keyboard.
        LaunchedEffect(viewWidth, viewHeight, focusId, page.id) {
            val id = focusId ?: return@LaunchedEffect
            if (viewWidth <= 0f || viewHeight <= 0f) return@LaunchedEffect
            val layer = page.text.firstOrNull { it.id == id } ?: return@LaunchedEffect
            val frame = Frames.resolve(layer, page)
            viewport.focusOn(Rect(frame.left, frame.top, frame.right, frame.bottom))
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .canvasGestures(host),
        ) {
            composite.version
            val scale = viewport.scale
            val offset = viewport.offset
            val pageRect = Rect(
                offset.x,
                offset.y,
                offset.x + page.width * scale,
                offset.y + page.height * scale,
            )

            // The page drawing is clipped to the canvas, as clipToBounds used
            // to: a zoomed page must not paint over the bars. The loupes are
            // drawn after this clip is restored, so a disc near the top can
            // cover the top bars instead of flipping under the finger (1.360).
            val pageClip = drawContext.canvas.nativeCanvas.save()
            drawContext.canvas.nativeCanvas.clipRect(0f, 0f, size.width, size.height)

            drawRect(
                color = Color.Black.copy(alpha = 0.35f),
                topLeft = Offset(pageRect.left + 4f, pageRect.top + 4f),
                size = Size(pageRect.width, pageRect.height),
            )
            composite.image?.let { bitmap ->
                drawImage(
                    image = bitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(bitmap.width, bitmap.height),
                    dstOffset = IntOffset(pageRect.left.toInt(), pageRect.top.toInt()),
                    dstSize = IntSize(pageRect.width.toInt(), pageRect.height.toInt()),
                    filterQuality = FilterQuality.Medium,
                )
            }
            drawRect(
                color = colors.border.copy(alpha = 0.8f),
                topLeft = pageRect.topLeft,
                size = pageRect.size,
                style = Stroke(1f),
            )

            // Live brush / eraser / remove stroke: the same shapes StrokePainter
            // or the inpaint mask will use on release, drawn now instead of
            // after it. The remove brush paints a translucent red highlighter
            // so the area about to be inpainted is visible under the finger.
            val pending = interaction.strokeBoxes
            if (pending.isNotEmpty()) {
                val strokePath = Path()
                for ((box, _) in pending) {
                    strokePath.addOval(
                        Rect(
                            offset.x + box.left * scale,
                            offset.y + box.top * scale,
                            offset.x + box.right * scale,
                            offset.y + box.bottom * scale,
                        ),
                    )
                }
                when (state.tool) {
                    Tool.ERASER -> {
                        val artwork = sourceImage
                        if (artwork != null) {
                            // Erasing the cleanup overlay reveals the artwork, so
                            // the preview puts the artwork back under the stroke.
                            clipPath(strokePath) {
                                drawImage(
                                    image = artwork,
                                    srcOffset = IntOffset.Zero,
                                    srcSize = IntSize(artwork.width, artwork.height),
                                    dstOffset = IntOffset(pageRect.left.toInt(), pageRect.top.toInt()),
                                    dstSize = IntSize(pageRect.width.toInt(), pageRect.height.toInt()),
                                    filterQuality = FilterQuality.Medium,
                                )
                            }
                        }
                    }

                    Tool.REMOVE -> {
                        // Highlighter mark: one 50 % red trail for the area the
                        // release will erase. The per-dab outline read as a
                        // cluster of rings rather than a brush stroke (1.361).
                        drawPath(strokePath, HIGHLIGHT_RED.copy(alpha = 0.5f))
                    }

                    else -> {
                        // The stroke is the brush colour and nothing else: an
                        // under-stroke in a contrasting colour left a hairline
                        // around a light brush, which read as a drawn outline.
                        drawPath(strokePath, Color(brushColor))
                    }
                }
            }

            // The layer under the finger is drawn live, in page space, so the
            // new frame is exactly what the release will store. A resize snaps
            // to the whole point the release will use, so the text does not
            // shift when the finger lifts.
            val preview = interaction.preview(page, scale)
            val snapped = preview?.let { (layer, frame) ->
                if (interaction.resizingId == layer.id) {
                    val snap = PageRenderer.snapFrame(context, page, layer, frame, fontStack, textDefaults)
                    if (snap != null) {
                        // The release stores the lines it measures at the size it
                        // snapped to, with no exact size, and the draw cuts them
                        // again when they still do not fit. Measuring them here
                        // as well makes the preview that same layer, so a line
                        // cannot be hyphenated only after the finger lifts
                        // (1.311).
                        val drawn = layer.copy(
                            box = snap.second,
                            typography = layer.typography.copy(sizeOverride = snap.first),
                        )
                        val lines = PageRenderer.linesFor(context, page, drawn, fontStack, textDefaults)
                        drawn.copy(
                            typography = layer.typography.copy(autoFit = true, sizeOverride = 0f),
                            breakText = lines?.text ?: "",
                            breakLines = lines?.lines ?: emptyList(),
                            breakVertical = lines?.vertical ?: false,
                            breakSize = if (lines == null) 0f else snap.first,
                        ) to snap.second
                    } else {
                        layer to frame
                    }
                } else {
                    layer to frame
                }
            }
            snapped?.let { (layer, frame) ->
                val canvas = drawContext.canvas.nativeCanvas
                // One measurement per shape: moving the box only changes where
                // the same layout is drawn, so the fit is not run again for
                // every frame of the drag (1.323).
                val key = DragKey(
                    layer.copy(box = Box(0f, 0f, frame.width, frame.height)),
                    fontStack,
                    FontProvider.revision.value,
                    textDefaults,
                )
                val cached = dragMeasure.measured
                val measured = if (cached != null && dragMeasure.key == key) {
                    cached
                } else {
                    PageRenderer.measure(context, layer, frame, fontStack, textDefaults).also {
                        dragMeasure.key = key
                        dragMeasure.measured = it
                    }
                }
                canvas.save()
                canvas.scale(scale, scale)
                canvas.translate(offset.x / scale, offset.y / scale)
                PageRenderer.drawMeasured(canvas, layer, frame, measured)
                canvas.restore()
            }

            // Chrome for the selection, and â€” when the Border switch is on â€”
            // a dashed outline around every other textbox on the page. Hidden
            // while peeking at the artwork.
            val grips = state.selectedTexts.size == 1
            val single = state.selectedTexts.singleOrNull()
            for (layer in if (state.hideAllLayers) emptyList() else page.text) {
                // A hidden layer has no chrome either; otherwise selecting a
                // hidden box leaves grips floating over a blank page.
                if (!layer.visible) continue
                val selected = layer.id in state.selectedTexts
                val live = snapped?.takeIf { it.first.id == layer.id }
                if (!selected && !(showBorders && layer.visible)) continue
                // The chrome follows the finger: the same live frame and angle
                // the text is previewed in, not what is still stored. Otherwise
                // it hugs the drawn text, so a balloon-sized frame no longer
                // shows a tall empty box around a short line.
                val frame = live?.second ?: Frames.resolve(layer, page)
                val angle = live?.first?.angle ?: layer.angle
                val rect = Rect(
                    offset.x + frame.left * scale,
                    offset.y + frame.top * scale,
                    offset.x + frame.right * scale,
                    offset.y + frame.bottom * scale,
                )
                val pivot = Offset(
                    offset.x + frame.centerX * scale,
                    offset.y + frame.centerY * scale,
                )
                rotate(angle, pivot = pivot) {
                    if (!selected) {
                        // The palette's primary, not a fixed red: a red
                        // outline read as the rose theme even in blue or
                        // green. Primary is strong on white and in dark mode.
                        drawDashedRect(rect, colors.primary, 2.dp)
                        return@rotate
                    }
                    // A wash inside the box: a solid outline on a busy page was
                    // too easy to miss, which made a selection look like it had
                    // not happened.
                    drawRect(
                        color = colors.primary.copy(alpha = 0.14f),
                        topLeft = rect.topLeft,
                        size = rect.size,
                    )
                    drawSelection(
                        rect = rect,
                        color = colors.primary,
                        strokeWidth = 1.5f,
                        grips = grips,
                    )
                    if (single == layer.id) {
                        // Drawn in the box's own space, so it turns with it.
                        val gripOffset = ROTATE_GRIP_DP.dp.toPx() / scale
                        val topMiddle = Offset(
                            offset.x + frame.centerX * scale,
                            offset.y + (frame.top - gripOffset) * scale,
                        )
                        drawLine(
                            colors.primary,
                            Offset(offset.x + frame.centerX * scale, offset.y + frame.top * scale),
                            topMiddle,
                            strokeWidth = 1.5f,
                        )
                        drawRotateGrip(topMiddle, colors.primary)
                    }
                }
            }

            interaction.draft?.let { rect ->
                drawDraft(
                    Rect(
                        offset.x + rect.left * scale,
                        offset.y + rect.top * scale,
                        offset.x + rect.right * scale,
                        offset.y + rect.bottom * scale,
                    ),
                    colors.primary,
                )
            }

            interaction.marquee?.let { rect ->
                drawRect(
                    color = colors.primary.copy(alpha = 0.14f),
                    topLeft = rect.topLeft,
                    size = rect.size,
                )
                drawDashedRect(rect, colors.primary, 1.5.dp)
            }

            interaction.brushAt?.let { point ->
                drawBrushCursor(
                    center = point,
                    radius = brushSize * scale / 2f,
                    color = if (state.tool == Tool.REMOVE) colors.primary else Color(brushColor),
                )
            }

            // The page is done; the glasses are drawn by CanvasLoupeOverlay,
            // above the canvas and its activity strip (1.364).
            drawContext.canvas.nativeCanvas.restoreToCount(pageClip)
        }

        // The long-press menu lives inside the canvas so its point is in the
        // same coordinates as the gesture that opened it.
        menu?.let { open ->
            val heldWasSelected = open.id in open.before
            val target = if (heldWasSelected) open.before else setOf(open.id)
            LayerMenuOverlay(
                at = open.at,
                canvasWidth = constraints.maxWidth,
                canvasHeight = constraints.maxHeight,
                selected = heldWasSelected,
                onSelect = {
                    // Deselect removes only the held box from the selection;
                    // Select adds only it back to the selection from the press.
                    onSelectMany(
                        if (heldWasSelected) {
                            open.before - open.id
                        } else {
                            open.before + open.id
                        },
                    )
                    menu = null
                },
                onHide = {
                    onHideLayers(target)
                    menu = null
                },
                onProcess = {
                    onProcessTexts(target)
                    menu = null
                },
                onCopy = {
                    // Copy what the boxes show: the translation, or the source
                    // when a box has no translation yet. Every target box keeps
                    // its page order on its own line.
                    val text = page.text
                        .filter { it.id in target }
                        .map { it.translation.ifBlank { it.source } }
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                    if (text.isNotEmpty()) {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText(
                                if (target.size == 1) "Text box" else "Text boxes",
                                text,
                            ),
                        )
                    }
                    menu = null
                },
                onDelete = {
                    onDeleteLayers(target)
                    menu = null
                },
                onDismiss = { menu = null },
            )
        }
    }
}

/**
 * The loupes, in their own layer above the canvas and the activity strip.
 *
 * The strip and the glasses meet at the top of the canvas: the finger that
 * draws a box or paints a stroke lifts the disc over the strip's rows, and the
 * glass has to win (1.364). The overlay fills the canvas box and draws outside
 * its top edge, the same way the canvas' own glasses did.
 */
@Composable
fun CanvasLoupeOverlay(
    interaction: CanvasInteraction,
    composite: CanvasComposite,
    viewport: CanvasViewport,
    source: Bitmap?,
    tool: Tool,
    brushColor: Long,
    brushSize: Float,
    colors: LemonColors,
    loupeTopInset: Dp,
    modifier: Modifier = Modifier,
) {
    val sourceImage = remember(source) { source?.asImageBitmap() }
    val topPx = with(LocalDensity.current) { loupeTopInset.toPx() }
    Canvas(modifier = modifier) {
        val scale = viewport.scale
        val image = composite.image

        // A brush-side loupe: while the finger is down, one disc centred on it
        // shows the artwork around the brush at the disc's magnification, with
        // the loupe ring and the brush's true size drawn over it.
        val brushAt = interaction.brushAt
        if (brushAt != null &&
            (tool == Tool.BRUSH || tool == Tool.ERASER || tool == Tool.REMOVE)
        ) {
            drawBrushLoupe(
                image = image,
                at = brushAt,
                pagePoint = viewport.toPage(brushAt),
                pageScale = scale,
                brushRadius = brushSize * scale / 2f,
                colors = colors,
                live = interaction.strokeBoxes.takeIf { it.isNotEmpty() }?.let { boxes ->
                    LiveStroke(boxes, tool, brushColor, HIGHLIGHT_RED, sourceImage)
                },
                topInset = -topPx,
            )
        }

        // The eyedropper's loupe sits over everything while the finger is down;
        // the release samples the same page point.
        val pickAt = interaction.pickAt
        if (tool == Tool.PICKER && pickAt != null) {
            val pagePoint = viewport.toPage(pickAt)
            drawLoupe(
                image = image,
                pickAt = pickAt,
                pagePoint = pagePoint,
                pageScale = scale,
                sample = composite.sample(pagePoint),
                colors = colors,
                topInset = -topPx,
            )
        }

        // The Text tool's drafting loupe: a new box's corner sits under the
        // finger, so a disc above it with a crosshair shows the exact pixel
        // being placed and the box being drawn (1.354).
        val draftAt = interaction.draftAt
        if (tool == Tool.TEXT && draftAt != null) {
            drawLoupe(
                image = image,
                pickAt = draftAt,
                pagePoint = viewport.toPage(draftAt),
                pageScale = scale,
                sample = null,
                colors = colors,
                zoom = 1f,
                filterQuality = FilterQuality.Low,
                topInset = -topPx,
                draft = interaction.draft,
            )
        }
    }
}

/** The open layer menu, its held box, anchor, and selection before the press. */
private data class LayerMenuState(val id: String, val at: Offset, val before: Set<String>)

/** Everything a drag's measured layout depends on (1.323). */
private data class DragKey(
    /** The layer with its box moved to the origin: only the box's size matters. */
    val layer: TextLayer,
    val fonts: List<String>,
    val fontRevision: Int,
    val defaults: TextDefaults,
)

/** The one measurement kept for the box under the finger. */
private class DragMeasure {
    var key: DragKey? = null
    var measured: PageRenderer.Measured? = null
}
