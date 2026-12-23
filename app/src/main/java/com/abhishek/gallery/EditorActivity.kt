package com.abhishek.gallery

import android.app.AlertDialog
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class EditorActivity : AppCompatActivity() {
    private lateinit var canvasView: ProCanvasView
    private lateinit var sliderContainer: LinearLayout
    private lateinit var sizeSeekBar: SeekBar
    private val penColors = intArrayOf(Color.parseColor("#FF4757"), Color.parseColor("#FFD32A"), Color.parseColor("#00D2D3"))
    private var sourcePath: String = ""
    private var selectedColorIdx = 0

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            contentResolver.openInputStream(it)?.use { s ->
                BitmapFactory.decodeStream(s)?.let { bmp -> canvasView.addOverlayBitmap(bmp) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uriStr = intent.getStringExtra("image_uri") ?: return finish()
        sourcePath = intent.getStringExtra("image_path") ?: ""
        val uri = Uri.parse(uriStr)

        val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?.copy(Bitmap.Config.ARGB_8888, true) ?: return finish()

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#090D16"))
        }

        // 1. Full-screen zoomable Pro Canvas
        canvasView = ProCanvasView(this, bitmap)
        root.addView(canvasView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // 2. Top-right Save & Top-left Close floating gradient pills
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 36, 24, 12)
        }
        topBar.addView(makePillButton("✕", "#33FFFFFF") { finish() })
        topBar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        topBar.addView(makePillButton("↶", "#33FFFFFF") { canvasView.undo() })
        topBar.addView(View(this), LinearLayout.LayoutParams(16, 1))
        topBar.addView(makePillButton("Save", "#10B981") { saveAndMoveOldToBin() })
        root.addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // 3. Bottom floating dock (Hidden slider + Compact gradient toolbar)
        val bottomDock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(16, 0, 16, 24)
        }

        // On-demand Thickness Slider (hidden by default)
        sliderContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = makeRoundedBg("#E61E293B", 40f, "#40FFFFFF")
            setPadding(28, 12, 28, 12)
        }
        val sizeLabel = TextView(this).apply {
            text = "10"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(0, 0, 16, 0)
        }
        sizeSeekBar = SeekBar(this).apply {
            max = 45
            progress = 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = max(3, p).toFloat()
                    sizeLabel.text = v.toInt().toString()
                    canvasView.setStrokeWidth(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        sliderContainer.addView(sizeLabel)
        sliderContainer.addView(sizeSeekBar, LinearLayout.LayoutParams(420, ViewGroup.LayoutParams.WRAP_CONTENT))
        bottomDock.addView(sliderContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = 14
        })

        // Sleek Gradient Toolbar (single compact row)
        val toolBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#E60F172A"), Color.parseColor("#E61E293B"))
            ).apply {
                cornerRadius = 56f
                setStroke(2, Color.parseColor("#33FFFFFF"))
            }
            setPadding(16, 8, 16, 8)
        }

        // 3 Color Dots (Tap = select, Long-press = color picker)
        penColors.forEachIndexed { idx, _ ->
            val dot = View(this).apply {
                val sz = 54
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply { setMargins(12, 8, 12, 8) }
                background = makeCircleBg(penColors[idx], idx == selectedColorIdx)
                setOnClickListener {
                    selectedColorIdx = idx
                    canvasView.setPen(penColors[idx])
                    updateDots(toolBar)
                }
                setOnLongClickListener {
                    showColorPicker(idx, this, toolBar)
                    true
                }
            }
            dot.tag = "dot_$idx"
            toolBar.addView(dot)
        }

        // Divider
        toolBar.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#33FFFFFF"))
            layoutParams = LinearLayout.LayoutParams(2, 42).apply { setMargins(10, 0, 10, 0) }
        })

        toolBar.addView(makeIconBtn("≡") {
            sliderContainer.visibility = if (sliderContainer.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        })
        toolBar.addView(makeIconBtn("Tape") { canvasView.setMode(ProCanvasView.Mode.TAPE) })
        toolBar.addView(makeIconBtn("Era") { canvasView.setEraser() })
        toolBar.addView(makeIconBtn("Txt") { showTextDialog() })
        toolBar.addView(makeIconBtn("Img") { pickImage.launch("image/*") })
        toolBar.addView(makeIconBtn("Crop") { canvasView.smartCrop() })

        bottomDock.addView(toolBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(bottomDock, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        setContentView(root)
    }

    private fun updateDots(bar: LinearLayout) {
        penColors.forEachIndexed { idx, col ->
            bar.findViewWithTag<View>("dot_$idx")?.background = makeCircleBg(col, idx == selectedColorIdx)
        }
    }

    private fun makeCircleBg(color: Int, selected: Boolean) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        if (selected) setStroke(5, Color.WHITE) else setStroke(2, Color.parseColor("#66FFFFFF"))
    }

    private fun makeRoundedBg(hex: String, radius: Float, strokeHex: String) = GradientDrawable().apply {
        setColor(Color.parseColor(hex))
        cornerRadius = radius
        setStroke(2, Color.parseColor(strokeHex))
    }

    private fun makePillButton(label: String, bgHex: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = makeRoundedBg(bgHex, 40f, "#33FFFFFF")
            setPadding(32, 14, 32, 14)
            setOnClickListener { onClick() }
        }
    }

    private fun makeIconBtn(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(20, 14, 20, 14)
            setOnClickListener { onClick() }
        }
    }

    private fun showColorPicker(idx: Int, dot: View, bar: LinearLayout) {
        val names = arrayOf("Red", "Yellow", "Cyan", "Green", "White", "Magenta", "Orange", "Blue")
        val cols = intArrayOf(
            Color.parseColor("#FF4757"), Color.parseColor("#FFD32A"), Color.parseColor("#00D2D3"),
            Color.parseColor("#2ED573"), Color.WHITE, Color.parseColor("#FF6B81"),
            Color.parseColor("#FFA502"), Color.parseColor("#3742FA")
        )
        AlertDialog.Builder(this)
            .setTitle("Pick Pen Color")
            .setItems(names) { _, which ->
                penColors[idx] = cols[which]
                selectedColorIdx = idx
                canvasView.setPen(cols[which])
                updateDots(bar)
            }.show()
    }

    private fun showTextDialog() {
        val et = EditText(this).apply { hint = "Type text here..." }
        AlertDialog.Builder(this)
            .setTitle("Add Text")
            .setView(et)
            .setPositiveButton("Add") { _, _ ->
                val t = et.text.toString().trim()
                if (t.isNotEmpty()) canvasView.addOverlayText(t)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun saveAndMoveOldToBin() {
        val edited = canvasView.exportBitmap()
        val orig = if (sourcePath.isNotEmpty()) File(sourcePath) else null
        val binDir = File(Environment.getExternalStorageDirectory(), "OneFastGallery/.Bin").apply { mkdirs() }
        Thread {
            if (orig != null && orig.exists()) {
                orig.copyTo(File(binDir, "${System.currentTimeMillis()}_${orig.name}"), overwrite = true)
                FileOutputStream(orig).use { edited.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            }
        }.start()
        Toast.makeText(this, "Saved! Original moved to Bin", Toast.LENGTH_SHORT).show()
        finish()
    }
}

class ProCanvasView(context: android.content.Context, private var baseBitmap: Bitmap) : View(context) {
    enum class Mode { PEN, TAPE, ERASER, OVERLAY }
    private var mode = Mode.PEN

    // Zoom & Pan State
    private var viewScale = 1f
    private var panX = 0f
    private var panY = 0f
    private var isMultiTouch = false
    private var lastFocusX = 0f
    private var lastFocusY = 0f

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val prev = viewScale
            viewScale = (viewScale * detector.scaleFactor).coerceIn(1f, 6f)
            if (viewScale != prev) invalidate()
            return true
        }
    })

    // Velocity-sensitive smooth ink
    data class InkStroke(val segments: MutableList<InkSeg>, val color: Int, val isEraser: Boolean)
    data class InkSeg(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float)

    private var penColor = Color.parseColor("#FF4757")
    private var baseWidth = 10f
    private val strokes = mutableListOf<InkStroke>()
    private var activeStroke: InkStroke? = null
    private var lastX = 0f
    private var lastY = 0f
    private var lastTime = 0L

    // Realistic Paper Tape strips
    data class TapeStrip(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val thickness: Float)
    private val tapes = mutableListOf<TapeStrip>()
    private var activeTape: TapeStrip? = null

    // Resizable & Croppable Overlays (Images & Text)
    data class OverlayItem(var bmp: Bitmap, var rect: RectF, var aspect: Float)
    private val overlays = mutableListOf<OverlayItem>()
    private var selectedOverlay: OverlayItem? = null
    private var resizing = false
    private var dragLastX = 0f
    private var dragLastY = 0f

    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val tapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F5E6C4") // Cream masking paper tape
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val tapeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D9C79E")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val selPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        style = Paint.Style.STROKE
        strokeWidth = 4f
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        style = Paint.Style.FILL
    }

    fun setPen(color: Int) { mode = Mode.PEN; penColor = color; selectedOverlay = null; invalidate() }
    fun setEraser() { mode = Mode.ERASER; selectedOverlay = null; invalidate() }
    fun setMode(m: Mode) { mode = m; if (m != Mode.OVERLAY) selectedOverlay = null; invalidate() }
    fun setStrokeWidth(w: Float) { baseWidth = w }

    fun undo() {
        when {
            activeTape != null -> activeTape = null
            tapes.isNotEmpty() && mode == Mode.TAPE -> tapes.removeAt(tapes.lastIndex)
            strokes.isNotEmpty() -> strokes.removeAt(strokes.lastIndex)
            tapes.isNotEmpty() -> tapes.removeAt(tapes.lastIndex)
            overlays.isNotEmpty() -> { overlays.removeAt(overlays.lastIndex); selectedOverlay = overlays.lastOrNull() }
        }
        invalidate()
    }

    fun addOverlayBitmap(bmp: Bitmap) {
        val aspect = bmp.width.toFloat() / max(1, bmp.height)
        val w = baseBitmap.width * 0.42f
        val h = w / aspect
        val cx = baseBitmap.width / 2f
        val cy = baseBitmap.height / 2f
        val item = OverlayItem(bmp, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), aspect)
        overlays.add(item)
        selectedOverlay = item
        mode = Mode.OVERLAY
        invalidate()
    }

    fun addOverlayText(text: String) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFF200")
            textSize = 96f
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(10f, 3f, 3f, Color.BLACK)
        }
        val tw = tp.measureText(text).toInt() + 48
        val th = 148
        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawText(text, 24f, 110f, tp)
        addOverlayBitmap(bmp)
    }

    // Crops selected overlay if active; otherwise crops base image
    fun smartCrop() {
        val sel = selectedOverlay
        if (sel != null) {
            val b = sel.bmp
            val nw = max(20, (b.width * 0.85f).toInt())
            val nh = max(20, (b.height * 0.85f).toInt())
            val ox = (b.width - nw) / 2
            val oy = (b.height - nh) / 2
            sel.bmp = Bitmap.createBitmap(b, ox, oy, nw, nh)
            sel.aspect = nw.toFloat() / nh
            val r = sel.rect
            val cx = r.centerX(); val cy = r.centerY()
            val newW = r.width() * 0.85f
            val newH = newW / sel.aspect
            sel.rect.set(cx - newW / 2, cy - newH / 2, cx + newW / 2, cy + newH / 2)
        } else {
            val nw = (baseBitmap.width * 0.88f).toInt()
            val nh = (baseBitmap.height * 0.88f).toInt()
            val ox = (baseBitmap.width - nw) / 2
            val oy = (baseBitmap.height - nh) / 2
            baseBitmap = Bitmap.createBitmap(baseBitmap, ox, oy, nw, nh)
        }
        invalidate()
    }

    private fun baseFit(): Triple<Float, Float, Float> {
        val fit = min(width.toFloat() / baseBitmap.width, height.toFloat() / baseBitmap.height)
        val dx = (width - baseBitmap.width * fit) / 2f
        val dy = (height - baseBitmap.height * fit) / 2f
        return Triple(fit, dx, dy)
    }

    private fun screenToImage(sx: Float, sy: Float): Pair<Float, Float> {
        val (fit, dx, dy) = baseFit()
        val cx = width / 2f
        val cy = height / 2f
        val ix = ((sx - cx - panX) / viewScale + cx - dx) / fit
        val iy = ((sy - cy - panY) / viewScale + cy - dy) / fit
        return ix to iy
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val (fit, dx, dy) = baseFit()
        canvas.save()
        canvas.translate(width / 2f + panX, height / 2f + panY)
        canvas.scale(viewScale, viewScale)
        canvas.translate(-width / 2f + dx, -height / 2f + dy)
        canvas.scale(fit, fit)

        canvas.drawBitmap(baseBitmap, 0f, 0f, null)

        // Draw realistic paper tapes
        tapes.forEach { drawTape(canvas, it) }
        activeTape?.let { drawTape(canvas, it) }

        // Draw smooth wet ink strokes
        val layer = canvas.saveLayer(0f, 0f, baseBitmap.width.toFloat(), baseBitmap.height.toFloat(), null)
        strokes.forEach { drawStroke(canvas, it) }
        activeStroke?.let { drawStroke(canvas, it) }
        canvas.restoreToCount(layer)

        // Draw overlays + selection handles
        overlays.forEach { ov ->
            canvas.drawBitmap(ov.bmp, null, ov.rect, null)
            if (ov === selectedOverlay) {
                canvas.drawRect(ov.rect, selPaint)
                canvas.drawCircle(ov.rect.right, ov.rect.bottom, 26f / (fit * viewScale), handlePaint)
            }
        }
        canvas.restore()
    }

    private fun drawTape(canvas: Canvas, t: TapeStrip) {
        tapeBorderPaint.strokeWidth = t.thickness + 4f
        tapePaint.strokeWidth = t.thickness
        canvas.drawLine(t.x1, t.y1, t.x2, t.y2, tapeBorderPaint)
        canvas.drawLine(t.x1, t.y1, t.x2, t.y2, tapePaint)
    }

    private fun drawStroke(canvas: Canvas, s: InkStroke) {
        if (s.isEraser) {
            inkPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            inkPaint.color = Color.TRANSPARENT
        } else {
            inkPaint.xfermode = null
            inkPaint.color = s.color
        }
        s.segments.forEach { seg ->
            inkPaint.strokeWidth = seg.width
            canvas.drawLine(seg.x1, seg.y1, seg.x2, seg.y2, inkPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)

        // 2-finger pan & zoom
        if (event.pointerCount >= 2) {
            isMultiTouch = true
            val fx = (event.getX(0) + event.getX(1)) / 2f
            val fy = (event.getY(0) + event.getY(1)) / 2f
            if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                panX += fx - lastFocusX
                panY += fy - lastFocusY
                invalidate()
            }
            lastFocusX = fx; lastFocusY = fy
            return true
        }
        if (isMultiTouch) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) isMultiTouch = false
            return true
        }

        val (x, y) = screenToImage(event.x, event.y)

        // Check if tapping an existing overlay
        if (event.action == MotionEvent.ACTION_DOWN) {
            val hit = overlays.lastOrNull { it.rect.contains(x, y) || (hypot(x - it.rect.right, y - it.rect.bottom) < 60f) }
            if (hit != null) {
                selectedOverlay = hit
                mode = Mode.OVERLAY
                resizing = hypot(x - hit.rect.right, y - hit.rect.bottom) < 60f
                dragLastX = x; dragLastY = y
                invalidate()
                return true
            }
        }

        if (mode == Mode.OVERLAY && selectedOverlay != null) {
            val sel = selectedOverlay!!
            when (event.action) {
                MotionEvent.ACTION_MOVE -> {
                    if (resizing) {
                        val nw = max(80f, x - sel.rect.left)
                        val nh = nw / sel.aspect
                        sel.rect.right = sel.rect.left + nw
                        sel.rect.bottom = sel.rect.top + nh
                    } else {
                        sel.rect.offset(x - dragLastX, y - dragLastY)
                        dragLastX = x; dragLastY = y
                    }
                    invalidate()
                }
                MotionEvent.ACTION_UP -> resizing = false
            }
            return true
        }

        if (mode == Mode.TAPE) {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> activeTape = TapeStrip(x, y, x, y, max(32f, baseWidth * 3.5f))
                MotionEvent.ACTION_MOVE -> activeTape = activeTape?.copy(x2 = x, y2 = y)
                MotionEvent.ACTION_UP -> { activeTape?.let { tapes.add(it) }; activeTape = null }
            }
            invalidate()
            return true
        }

        // Smooth velocity-sensitive wet ink pen
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                activeStroke = InkStroke(mutableListOf(), penColor, mode == Mode.ERASER)
                lastX = x; lastY = y; lastTime = System.currentTimeMillis()
            }
            MotionEvent.ACTION_MOVE -> {
                val now = System.currentTimeMillis()
                val dist = hypot(x - lastX, y - lastY)
                val dt = max(1L, now - lastTime).toFloat()
                val speed = dist / dt
                // Faster stroke = thinner wet ink; slower = thicker pooling ink
                val dynWidth = if (mode == Mode.ERASER) baseWidth * 3f
                else (baseWidth * (1.25f - (speed * 0.25f).coerceIn(0f, 0.6f)))
                activeStroke?.segments?.add(InkSeg(lastX, lastY, x, y, dynWidth))
                lastX = x; lastY = y; lastTime = now
            }
            MotionEvent.ACTION_UP -> {
                activeStroke?.let { if (it.segments.isNotEmpty()) strokes.add(it) }
                activeStroke = null
            }
        }
        invalidate()
        return true
    }

    fun exportBitmap(): Bitmap {
        val out = baseBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        tapes.forEach { drawTape(c, it) }
        strokes.forEach { drawStroke(c, it) }
        overlays.forEach { c.drawBitmap(it.bmp, null, it.rect, null) }
        return out
    }
}
