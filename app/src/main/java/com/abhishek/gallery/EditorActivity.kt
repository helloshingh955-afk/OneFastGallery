package com.abhishek.gallery

import android.app.AlertDialog
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class EditorActivity : AppCompatActivity() {
    private lateinit var canvasView: ProOneCanvasView
    private lateinit var sliderPill: LinearLayout
    private lateinit var overlayCropBtn: TextView
    private lateinit var colorDot: View
    private var sourcePath: String = ""

    private val palette = intArrayOf(
        Color.parseColor("#FF3B30"), Color.parseColor("#FF9500"), Color.parseColor("#FFCC00"),
        Color.parseColor("#34C759"), Color.parseColor("#00C7BE"), Color.parseColor("#007AFF"),
        Color.parseColor("#AF52DE"), Color.WHITE, Color.BLACK
    )
    private var selectedColor = Color.parseColor("#FF3B30")
    private var isTextBold = true
    private var isTextFill = false

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { decodeFastScaled(it, 1400)?.let { bmp -> canvasView.addOverlayBitmap(bmp) } }
    }

    private fun decodeFastScaled(uri: Uri, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) sample *= 2
        val loadOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, loadOpts) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uriStr = intent.getStringExtra("image_uri") ?: return finish()
        sourcePath = intent.getStringExtra("image_path") ?: ""
        val uri = Uri.parse(uriStr)

        val bitmap = decodeFastScaled(uri, 2048)?.copy(Bitmap.Config.ARGB_8888, true) ?: return finish()

        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#090D16")) }

        canvasView = ProOneCanvasView(this, bitmap) { hasImageOverlay, isCropMode ->
            overlayCropBtn.visibility = if (hasImageOverlay) View.VISIBLE else View.GONE
            overlayCropBtn.text = if (isCropMode) "Crop: ON" else "Crop Img"
            overlayCropBtn.background = makePillBg(if (isCropMode) "#F5B82E" else "#CC1E293B", 32f)
            overlayCropBtn.setTextColor(if (isCropMode) Color.BLACK else Color.WHITE)
        }
        root.addView(canvasView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Top floating bar: Close | Overlay Crop Pill (auto-shows) | Undo | Redo | Save
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 36, 20, 12)
        }
        topBar.addView(makeTopBtn("✕", "#CC1E293B", Color.WHITE) { finish() })
        overlayCropBtn = makeTopBtn("Crop Img", "#CC1E293B", Color.WHITE) { canvasView.toggleOverlayCropMode() }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = 14 }
        }
        topBar.addView(overlayCropBtn)
        topBar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        topBar.addView(makeTopBtn("↶", "#CC1E293B", Color.WHITE) { canvasView.undo() })
        topBar.addView(View(this), LinearLayout.LayoutParams(10, 1))
        topBar.addView(makeTopBtn("↷", "#CC1E293B", Color.WHITE) { canvasView.redo() })
        topBar.addView(View(this), LinearLayout.LayoutParams(12, 1))
        topBar.addView(makeTopBtn("Save", "#10B981", Color.WHITE) { saveAndMoveOldToBin() })
        root.addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // Bottom Dock: Hidden thickness slider + SINGLE-LINE all-tools toolbar
        val bottomDock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(12, 0, 12, 24)
        }

        sliderPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = makePillBg("#E61E293B", 40f)
            setPadding(24, 10, 24, 10)
        }
        val sizeText = TextView(this).apply { text = "10"; setTextColor(Color.WHITE); textSize = 12f; setPadding(0, 0, 12, 0) }
        sliderPill.addView(sizeText)
        sliderPill.addView(SeekBar(this).apply {
            max = 45; progress = 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = max(3, p).toFloat()
                    sizeText.text = v.toInt().toString()
                    canvasView.setStrokeWidth(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(380, ViewGroup.LayoutParams.WRAP_CONTENT))
        bottomDock.addView(sliderPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 })

        val toolScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val toolBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#E60F172A"), Color.parseColor("#E61E293B"))
            ).apply {
                cornerRadius = 52f
                setStroke(2, Color.parseColor("#33FFFFFF"))
            }
            setPadding(14, 8, 14, 8)
        }

        // Color Wheel Dot
        colorDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(54, 54).apply { setMargins(8, 6, 12, 6) }
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(selectedColor); setStroke(4, Color.WHITE) }
            setOnClickListener { showColorPicker() }
        }
        toolBar.addView(colorDot)

        toolBar.addView(makeToolBtn("Pen") { canvasView.setMode(ProOneCanvasView.Mode.PEN); sliderPill.visibility = View.GONE })
        toolBar.addView(makeToolBtn("High") { canvasView.setMode(ProOneCanvasView.Mode.HIGHLIGHTER); sliderPill.visibility = View.GONE })
        toolBar.addView(makeToolBtn("Tape") { canvasView.setMode(ProOneCanvasView.Mode.TAPE); sliderPill.visibility = View.GONE })
        toolBar.addView(makeToolBtn("Era") { canvasView.setMode(ProOneCanvasView.Mode.ERASER); sliderPill.visibility = View.GONE })
        toolBar.addView(makeToolBtn("Size") { sliderPill.visibility = if (sliderPill.visibility == View.VISIBLE) View.GONE else View.VISIBLE })
        toolBar.addView(makeToolBtn("Txt") { showTextDialog() })
        toolBar.addView(makeToolBtn("Img") { pickImage.launch("image/*") })
        toolBar.addView(makeToolBtn("Crop") { canvasView.quickCropBase() })

        toolScroll.addView(toolBar)
        bottomDock.addView(toolScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(bottomDock, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        setContentView(root)
    }

    private fun makePillBg(hex: String, r: Float) = GradientDrawable().apply {
        setColor(Color.parseColor(hex)); cornerRadius = r; setStroke(1, Color.parseColor("#33FFFFFF"))
    }
    private fun makeTopBtn(text: String, bg: String, fg: Int, onClick: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 13f; setTextColor(fg); gravity = Gravity.CENTER
        background = makePillBg(bg, 36f); setPadding(26, 12, 26, 12)
        setOnClickListener { onClick() }
    }
    private fun makeToolBtn(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 12f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setPadding(18, 12, 18, 12); setOnClickListener { onClick() }
    }

    private fun showColorPicker() {
        val names = arrayOf("Red", "Orange", "Yellow", "Green", "Teal", "Blue", "Purple", "White", "Black")
        AlertDialog.Builder(this).setTitle("Pick Color").setItems(names) { _, which ->
            selectedColor = palette[which]
            colorDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(selectedColor); setStroke(4, Color.WHITE) }
            canvasView.setPenColor(selectedColor)
        }.show()
    }

    private fun showTextDialog() {
        val et = EditText(this).apply { hint = "Type text..." }
        val boldCb = CheckBox(this).apply { text = "Bold"; isChecked = isTextBold }
        val fillCb = CheckBox(this).apply { text = "Solid Background Box"; isChecked = isTextFill }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(40, 20, 40, 10)
            addView(et); addView(boldCb); addView(fillCb)
        }
        AlertDialog.Builder(this).setTitle("Add Text").setView(box)
            .setPositiveButton("Add") { _, _ ->
                isTextBold = boldCb.isChecked; isTextFill = fillCb.isChecked
                val t = et.text.toString().trim()
                if (t.isNotEmpty()) canvasView.addOverlayText(t, selectedColor, isTextBold, isTextFill)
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

class ProOneCanvasView(
    context: android.content.Context,
    private var baseBitmap: Bitmap,
    private val onOverlayState: (hasImage: Boolean, isCropMode: Boolean) -> Unit
) : View(context) {
    enum class Mode { PEN, HIGHLIGHTER, TAPE, ERASER, OVERLAY }
    private var mode = Mode.PEN
    private var overlayCropMode = false

    private var viewScale = 1f; private var panX = 0f; private var panY = 0f
    private var isMultiTouch = false; private var lastFocusX = 0f; private var lastFocusY = 0f

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            viewScale = (viewScale * detector.scaleFactor).coerceIn(1f, 6f); invalidate(); return true
        }
    })

    // Smooth single-Path strokes (Zero dot-dot!)
    data class SmoothStroke(val path: Path, val color: Int, val alpha: Int, val width: Float, val isEraser: Boolean, val isTape: Boolean)
    private val inkStrokes = mutableListOf<SmoothStroke>()   // Bottom annotation layer
    private val tapeStrokes = mutableListOf<SmoothStroke>()  // TOP layer (always above ink!)
    private val undoStack = mutableListOf<Pair<Boolean, SmoothStroke>>() // isTape -> stroke
    private val redoStack = mutableListOf<Pair<Boolean, SmoothStroke>>()
    private var activeStroke: SmoothStroke? = null

    data class OverlayItem(
        var bmp: Bitmap?, var rect: RectF, var src: RectF,
        var text: String? = null, var textColor: Int = Color.RED, var isBold: Boolean = true, var isFill: Boolean = false
    )
    private val overlays = mutableListOf<OverlayItem>()
    private var selectedOverlay: OverlayItem? = null

    private enum class Handle { NONE, MOVE, RESIZE, LEFT, RIGHT, TOP, BOTTOM }
    private var activeHandle = Handle.NONE

    private var penColor = Color.parseColor("#FF3B30")
    private var baseWidth = 10f
    private var lastX = 0f; private var lastY = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8"); style = Paint.Style.STROKE; strokeWidth = 4f }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    fun setMode(m: Mode) {
        mode = m
        if (m != Mode.OVERLAY) { selectedOverlay = null; overlayCropMode = false; onOverlayState(false, false) }
        invalidate()
    }
    fun setPenColor(c: Int) { penColor = c }
    fun setStrokeWidth(w: Float) { baseWidth = w }

    fun toggleOverlayCropMode() {
        val sel = selectedOverlay ?: return
        if (sel.bmp == null) return
        overlayCropMode = !overlayCropMode
        onOverlayState(true, overlayCropMode)
        invalidate()
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            val (isTape, s) = undoStack.removeAt(undoStack.lastIndex)
            if (isTape) tapeStrokes.remove(s) else inkStrokes.remove(s)
            redoStack.add(isTape to s)
        } else if (overlays.isNotEmpty()) {
            overlays.removeAt(overlays.lastIndex); selectedOverlay = null; onOverlayState(false, false)
        }
        invalidate()
    }
    fun redo() {
        if (redoStack.isNotEmpty()) {
            val (isTape, s) = redoStack.removeAt(redoStack.lastIndex)
            if (isTape) tapeStrokes.add(s) else inkStrokes.add(s)
            undoStack.add(isTape to s)
            invalidate()
        }
    }

    fun addOverlayBitmap(bmp: Bitmap) {
        val aspect = bmp.width.toFloat() / max(1, bmp.height)
        val w = baseBitmap.width * 0.5f; val h = w / aspect
        val cx = baseBitmap.width / 2f; val cy = baseBitmap.height / 2f
        val item = OverlayItem(bmp, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()))
        overlays.add(item); selectedOverlay = item; mode = Mode.OVERLAY; overlayCropMode = false
        onOverlayState(true, false); invalidate()
    }

    fun addOverlayText(text: String, color: Int, bold: Boolean, fill: Boolean) {
        val w = baseBitmap.width * 0.55f; val h = 160f
        val cx = baseBitmap.width / 2f; val cy = baseBitmap.height / 2f
        val item = OverlayItem(null, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), RectF(), text, color, bold, fill)
        overlays.add(item); selectedOverlay = item; mode = Mode.OVERLAY; overlayCropMode = false
        onOverlayState(false, false); invalidate()
    }

    fun quickCropBase() {
        val nw = (baseBitmap.width * 0.88f).toInt(); val nh = (baseBitmap.height * 0.88f).toInt()
        baseBitmap = Bitmap.createBitmap(baseBitmap, (baseBitmap.width - nw) / 2, (baseBitmap.height - nh) / 2, nw, nh)
        invalidate()
    }

    private fun baseFit(): Triple<Float, Float, Float> {
        val fit = min(width.toFloat() / baseBitmap.width, height.toFloat() / baseBitmap.height)
        return Triple(fit, (width - baseBitmap.width * fit) / 2f, (height - baseBitmap.height * fit) / 2f)
    }

    private fun screenToImage(sx: Float, sy: Float): Pair<Float, Float> {
        val (fit, dx, dy) = baseFit()
        val cx = width / 2f; val cy = height / 2f
        return ((sx - cx - panX) / viewScale + cx - dx) / fit to ((sy - cy - panY) / viewScale + cy - dy) / fit
    }

    private fun drawStroke(canvas: Canvas, s: SmoothStroke) {
        if (s.isEraser) {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR); paint.color = Color.TRANSPARENT
            paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        } else if (s.isTape) {
            paint.xfermode = null; paint.color = Color.parseColor("#F5E6C4"); paint.alpha = 255
            paint.strokeCap = Paint.Cap.BUTT; paint.strokeJoin = Paint.Join.BEVEL
        } else {
            paint.xfermode = null; paint.color = s.color; paint.alpha = s.alpha
            paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        }
        paint.strokeWidth = s.width
        canvas.drawPath(s.path, paint)
    }

    private fun drawWrappedText(canvas: Canvas, ov: OverlayItem) {
        val txt = ov.text ?: return
        val w = max(60, ov.rect.width().toInt())
        if (ov.isFill) {
            canvas.drawRoundRect(ov.rect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ov.textColor })
        }
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (ov.isFill) (if (ov.textColor == Color.WHITE) Color.BLACK else Color.WHITE) else ov.textColor
            textSize = (ov.rect.height() * 0.42f).coerceIn(28f, 90f)
            typeface = if (ov.isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val layout = StaticLayout.Builder.obtain(txt, 0, txt.length, tp, max(40, w - 24))
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        canvas.save()
        canvas.translate(ov.rect.left + 12f, ov.rect.top + max(0f, (ov.rect.height() - layout.height) / 2f))
        layout.draw(canvas)
        canvas.restore()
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

        // Combined layer: Ink first, then BORDERLESS TAPE ON TOP (both erasable!)
        val layer = canvas.saveLayer(0f, 0f, baseBitmap.width.toFloat(), baseBitmap.height.toFloat(), null)
        inkStrokes.forEach { drawStroke(canvas, it) }
        tapeStrokes.forEach { drawStroke(canvas, it) }
        activeStroke?.let { drawStroke(canvas, it) }
        canvas.restoreToCount(layer)

        overlays.forEach { ov ->
            if (ov.bmp != null) {
                val srcInt = Rect(ov.src.left.toInt(), ov.src.top.toInt(), ov.src.right.toInt(), ov.src.bottom.toInt())
                canvas.drawBitmap(ov.bmp!!, srcInt, ov.rect, null)
            } else drawWrappedText(canvas, ov)

            if (ov === selectedOverlay) {
                boxPaint.color = if (overlayCropMode) Color.parseColor("#F5B82E") else Color.parseColor("#38BDF8")
                canvas.drawRect(ov.rect, boxPaint)
                val u = 1f / (fit * viewScale)
                val r = 22f * u; val barLen = 38f * u; val barThick = 8f * u
                canvas.drawRoundRect(ov.rect.left - barThick/2, ov.rect.centerY() - barLen/2, ov.rect.left + barThick/2, ov.rect.centerY() + barLen/2, barThick, barThick, barPaint)
                canvas.drawRoundRect(ov.rect.right - barThick/2, ov.rect.centerY() - barLen/2, ov.rect.right + barThick/2, ov.rect.centerY() + barLen/2, barThick, barThick, barPaint)
                canvas.drawRoundRect(ov.rect.centerX() - barLen/2, ov.rect.top - barThick/2, ov.rect.centerX() + barLen/2, ov.rect.top + barThick/2, barThick, barThick, barPaint)
                canvas.drawRoundRect(ov.rect.centerX() - barLen/2, ov.rect.bottom - barThick/2, ov.rect.centerX() + barLen/2, ov.rect.bottom + barThick/2, barThick, barThick, barPaint)
                canvas.drawCircle(ov.rect.left, ov.rect.top, r, barPaint)
                canvas.drawText("×", ov.rect.left, ov.rect.top + r * 0.35f, iconPaint.apply { textSize = r * 1.3f })
                canvas.drawCircle(ov.rect.right, ov.rect.bottom, r, barPaint)
                canvas.drawText("⤢", ov.rect.right, ov.rect.bottom + r * 0.35f, iconPaint.apply { textSize = r * 1.1f })
            }
        }
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        if (event.pointerCount >= 2) {
            isMultiTouch = true
            val fx = (event.getX(0) + event.getX(1)) / 2f; val fy = (event.getY(0) + event.getY(1)) / 2f
            if (event.actionMasked == MotionEvent.ACTION_MOVE) { panX += fx - lastFocusX; panY += fy - lastFocusY; invalidate() }
            lastFocusX = fx; lastFocusY = fy; return true
        }
        if (isMultiTouch) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) isMultiTouch = false
            return true
        }

        val (x, y) = screenToImage(event.x, event.y)
        val tol = 58f / viewScale

        if (event.action == MotionEvent.ACTION_DOWN) {
            selectedOverlay?.let { sel ->
                if (hypot(x - sel.rect.left, y - sel.rect.top) < tol) {
                    overlays.remove(sel); selectedOverlay = null; overlayCropMode = false
                    onOverlayState(false, false); invalidate(); return true
                }
            }
            val hit = overlays.lastOrNull {
                it.rect.contains(x, y) || hypot(x - it.rect.right, y - it.rect.bottom) < tol ||
                (abs(x - it.rect.left) < tol && abs(y - it.rect.centerY()) < tol) ||
                (abs(x - it.rect.right) < tol && abs(y - it.rect.centerY()) < tol) ||
                (abs(y - it.rect.top) < tol && abs(x - it.rect.centerX()) < tol) ||
                (abs(y - it.rect.bottom) < tol && abs(x - it.rect.centerX()) < tol)
            }
            if (hit != null) {
                selectedOverlay = hit; mode = Mode.OVERLAY; lastX = x; lastY = y
                onOverlayState(hit.bmp != null, overlayCropMode)
                activeHandle = when {
                    hypot(x - hit.rect.right, y - hit.rect.bottom) < tol -> Handle.RESIZE
                    abs(x - hit.rect.left) < tol && abs(y - hit.rect.centerY()) < tol -> Handle.LEFT
                    abs(x - hit.rect.right) < tol && abs(y - hit.rect.centerY()) < tol -> Handle.RIGHT
                    abs(y - hit.rect.top) < tol && abs(x - hit.rect.centerX()) < tol -> Handle.TOP
                    abs(y - hit.rect.bottom) < tol && abs(x - hit.rect.centerX()) < tol -> Handle.BOTTOM
                    else -> Handle.MOVE
                }
                invalidate(); return true
            }
        }

        if (mode == Mode.OVERLAY && selectedOverlay != null) {
            val sel = selectedOverlay!!
            val dx = x - lastX; val dy = y - lastY
            if (event.action == MotionEvent.ACTION_MOVE) {
                if (sel.bmp != null && overlayCropMode) {
                    // CROP mode on side handles
                    val sx = sel.src.width() / max(1f, sel.rect.width())
                    val sy = sel.src.height() / max(1f, sel.rect.height())
                    when (activeHandle) {
                        Handle.LEFT -> {
                            val nl = (sel.rect.left + dx).coerceIn(sel.rect.left - sel.src.left / sx, sel.rect.right - 60f)
                            sel.src.left = (sel.src.left + (nl - sel.rect.left) * sx).coerceIn(0f, sel.src.right - 20f); sel.rect.left = nl
                        }
                        Handle.RIGHT -> {
                            val nr = (sel.rect.right + dx).coerceIn(sel.rect.left + 60f, sel.rect.right + (sel.bmp!!.width - sel.src.right) / sx)
                            sel.src.right = (sel.src.right + (nr - sel.rect.right) * sx).coerceIn(sel.src.left + 20f, sel.bmp!!.width.toFloat()); sel.rect.right = nr
                        }
                        Handle.TOP -> {
                            val nt = (sel.rect.top + dy).coerceIn(sel.rect.top - sel.src.top / sy, sel.rect.bottom - 60f)
                            sel.src.top = (sel.src.top + (nt - sel.rect.top) * sy).coerceIn(0f, sel.src.bottom - 20f); sel.rect.top = nt
                        }
                        Handle.BOTTOM -> {
                            val nb = (sel.rect.bottom + dy).coerceIn(sel.rect.top + 60f, sel.rect.bottom + (sel.bmp!!.height - sel.src.bottom) / sy)
                            sel.src.bottom = (sel.src.bottom + (nb - sel.rect.bottom) * sy).coerceIn(sel.src.top + 20f, sel.bmp!!.height.toFloat()); sel.rect.bottom = nb
                        }
                        Handle.MOVE -> sel.rect.offset(dx, dy)
                        else -> {}
                    }
                } else {
                    // FREE STRETCH / RESIZE / REFLOW TEXT mode (like video!)
                    when (activeHandle) {
                        Handle.MOVE -> sel.rect.offset(dx, dy)
                        Handle.RESIZE -> {
                            sel.rect.right = max(sel.rect.left + 80f, x)
                            sel.rect.bottom = max(sel.rect.top + 80f, y)
                        }
                        Handle.LEFT -> sel.rect.left = min(sel.rect.right - 80f, sel.rect.left + dx)
                        Handle.RIGHT -> sel.rect.right = max(sel.rect.left + 80f, sel.rect.right + dx)
                        Handle.TOP -> sel.rect.top = min(sel.rect.bottom - 80f, sel.rect.top + dy)
                        Handle.BOTTOM -> sel.rect.bottom = max(sel.rect.top + 80f, sel.rect.bottom + dy)
                        Handle.NONE -> {}
                    }
                }
                lastX = x; lastY = y; invalidate()
            } else if (event.action == MotionEvent.ACTION_UP) activeHandle = Handle.NONE
            return true
        }

        if (mode == Mode.TAPE) {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    redoStack.clear(); lastX = x; lastY = y
                    activeStroke = SmoothStroke(Path(), 0, 255, max(38f, baseWidth * 3.8f), false, true)
                }
                MotionEvent.ACTION_MOVE -> {
                    activeStroke?.path?.apply { reset(); moveTo(lastX, lastY); lineTo(x, y) }
                }
                MotionEvent.ACTION_UP -> {
                    activeStroke?.let { tapeStrokes.add(it); undoStack.add(true to it) }; activeStroke = null
                }
            }
            invalidate(); return true
        }

        // Smooth Continuous Bezier Path (ZERO dot-dot!)
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                redoStack.clear()
                val p = Path().apply { moveTo(x, y) }
                val a = if (mode == Mode.HIGHLIGHTER) 105 else 255
                val w = when (mode) {
                    Mode.ERASER -> baseWidth * 3.5f
                    Mode.HIGHLIGHTER -> baseWidth * 2.8f
                    else -> baseWidth
                }
                activeStroke = SmoothStroke(p, penColor, a, w, mode == Mode.ERASER, false)
                lastX = x; lastY = y
            }
            MotionEvent.ACTION_MOVE -> {
                activeStroke?.path?.quadTo(lastX, lastY, (lastX + x) / 2f, (lastY + y) / 2f)
                lastX = x; lastY = y
            }
            MotionEvent.ACTION_UP -> {
                activeStroke?.let {
                    it.path.lineTo(x, y)
                    if (it.isEraser) {
                        tapeStrokes.add(it); undoStack.add(true to it)
                    } else {
                        inkStrokes.add(it); undoStack.add(false to it)
                    }
                }
                activeStroke = null
            }
        }
        invalidate(); return true
    }

    fun exportBitmap(): Bitmap {
        val out = baseBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val layer = c.saveLayer(0f, 0f, baseBitmap.width.toFloat(), baseBitmap.height.toFloat(), null)
        inkStrokes.forEach { drawStroke(c, it) }
        tapeStrokes.forEach { drawStroke(c, it) }
        c.restoreToCount(layer)
        overlays.forEach { ov ->
            if (ov.bmp != null) {
                val srcInt = Rect(ov.src.left.toInt(), ov.src.top.toInt(), ov.src.right.toInt(), ov.src.bottom.toInt())
                c.drawBitmap(ov.bmp!!, srcInt, ov.rect, null)
            } else drawWrappedText(c, ov)
        }
        return out
    }
}
