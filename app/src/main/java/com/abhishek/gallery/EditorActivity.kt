package com.abhishek.gallery

import android.app.AlertDialog
import android.content.ContentUris
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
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
    private lateinit var canvasView: OnePlusCanvasView
    private lateinit var modePanelContainer: FrameLayout
    private lateinit var penPopupPill: LinearLayout
    private lateinit var mainSaveBtn: TextView
    private lateinit var cancelBtn: TextView
    private var sourcePath: String = ""
    private var activeTab = Tab.MAIN // MAIN, MARKUP, TEXT, STICKERS

    enum class Tab { MAIN, MARKUP, TEXT, STICKERS }

    private val palette = intArrayOf(
        Color.parseColor("#FF3B30"), Color.parseColor("#FF9500"), Color.parseColor("#FFCC00"),
        Color.parseColor("#34C759"), Color.parseColor("#00C7BE"), Color.parseColor("#007AFF"),
        Color.parseColor("#AF52DE"), Color.WHITE, Color.BLACK
    )
    private var selectedColor = Color.parseColor("#FF3B30")
    private var isTextBold = true
    private var isTextFill = false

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

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        // 1. Full-screen Zoomable Canvas
        val canvasFrame = FrameLayout(this)
        canvasView = OnePlusCanvasView(this, bitmap)
        canvasFrame.addView(canvasView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Floating Thickness + Opacity Pill (hidden until active pen tapped again)
        penPopupPill = buildPenPopupPill()
        penPopupPill.visibility = View.GONE
        canvasFrame.addView(penPopupPill, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = 20 })

        root.addView(canvasFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // 2. Dynamic Mode Panel (Main tools / Markup / Text / Stickers strip)
        modePanelContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            setPadding(0, 12, 0, 8)
        }
        root.addView(modePanelContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // 3. Bottom Action Row (Cancel | Undo | Redo | Save/Done)
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(36, 16, 36, 32)
        }

        cancelBtn = TextView(this).apply {
            text = "Cancel"
            textSize = 15f
            setTextColor(Color.WHITE)
            setOnClickListener {
                if (activeTab == Tab.MAIN) finish() else switchTab(Tab.MAIN)
            }
        }
        bottomRow.addView(cancelBtn)
        bottomRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        val undoBtn = TextView(this).apply {
            text = "↶"
            textSize = 24f
            setTextColor(Color.WHITE)
            setPadding(28, 0, 28, 0)
            setOnClickListener { canvasView.undo() }
        }
        val redoBtn = TextView(this).apply {
            text = "↷"
            textSize = 24f
            setTextColor(Color.parseColor("#88FFFFFF"))
            setPadding(28, 0, 28, 0)
            setOnClickListener { canvasView.redo() }
        }
        bottomRow.addView(undoBtn)
        bottomRow.addView(redoBtn)
        bottomRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        mainSaveBtn = TextView(this).apply {
            text = "Save"
            textSize = 14f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5B82E")) // OnePlus warm gold
                cornerRadius = 40f
            }
            setPadding(44, 14, 44, 14)
            setOnClickListener {
                if (activeTab == Tab.MAIN) saveAndMoveOldToBin() else switchTab(Tab.MAIN)
            }
        }
        bottomRow.addView(mainSaveBtn)
        root.addView(bottomRow)

        setContentView(root)
        switchTab(Tab.MAIN)
    }

    private fun switchTab(tab: Tab) {
        activeTab = tab
        penPopupPill.visibility = View.GONE
        modePanelContainer.removeAllViews()
        if (tab == Tab.MAIN) {
            mainSaveBtn.text = "Save"
            mainSaveBtn.setTextColor(Color.BLACK)
            mainSaveBtn.background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5B82E"))
                cornerRadius = 40f
            }
            modePanelContainer.addView(buildMainToolsBar())
        } else {
            mainSaveBtn.text = "Done"
            mainSaveBtn.setTextColor(Color.parseColor("#F5B82E"))
            mainSaveBtn.background = null
            when (tab) {
                Tab.MARKUP -> {
                    canvasView.setMode(OnePlusCanvasView.Mode.PEN)
                    modePanelContainer.addView(buildMarkupBar())
                }
                Tab.TEXT -> modePanelContainer.addView(buildTextBar())
                Tab.STICKERS -> {
                    canvasView.setMode(OnePlusCanvasView.Mode.OVERLAY)
                    modePanelContainer.addView(buildStickersStrip())
                }
                else -> {}
            }
        }
    }

    private fun buildMainToolsBar(): View {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 8, 20, 8)
        }
        val items = listOf(
            Triple("✂", "Crop") { canvasView.quickCrop() },
            Triple("✎", "Markup") { switchTab(Tab.MARKUP) },
            Triple("T", "Text") {
                switchTab(Tab.TEXT)
                showTextDialog()
            },
            Triple("▭", "Tape") {
                switchTab(Tab.MARKUP)
                canvasView.setMode(OnePlusCanvasView.Mode.TAPE)
            },
            Triple("⧉", "Stickers") { switchTab(Tab.STICKERS) }
        )
        items.forEach { (icon, label, action) ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(26, 4, 26, 4)
                setOnClickListener { action() }
            }
            val circle = TextView(this).apply {
                text = icon
                textSize = 20f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(112, 112)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#1E1E1E"))
                }
            }
            val tv = TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(Color.parseColor("#CCCCCC"))
                setPadding(0, 10, 0, 0)
            }
            col.addView(circle)
            col.addView(tv)
            row.addView(col)
        }
        scroll.addView(row)
        return scroll
    }

    private fun buildMarkupBar(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(20, 16, 20, 16)
        }
        // Color Wheel dot
        val wheel = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(82, 82).apply { rightMargin = 32 }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(selectedColor)
                setStroke(8, Color.parseColor("#00D2D3"))
            }
            setOnClickListener { showColorPickerDialog(this) }
        }
        row.addView(wheel)

        val tools = listOf(
            "✒" to OnePlusCanvasView.Mode.PEN,
            "🖍" to OnePlusCanvasView.Mode.HIGHLIGHTER,
            "▭" to OnePlusCanvasView.Mode.TAPE,
            "⌫" to OnePlusCanvasView.Mode.ERASER
        )
        tools.forEach { (icon, m) ->
            val btn = TextView(this).apply {
                text = icon
                textSize = 22f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, 96, 1f)
                setOnClickListener {
                    if (canvasView.currentMode() == m && m != OnePlusCanvasView.Mode.ERASER) {
                        penPopupPill.visibility = if (penPopupPill.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    } else {
                        penPopupPill.visibility = View.GONE
                        canvasView.setMode(m)
                    }
                }
            }
            row.addView(btn)
        }
        return row
    }

    private fun buildPenPopupPill(): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6222222"))
                cornerRadius = 40f
                setStroke(1, Color.parseColor("#33FFFFFF"))
            }
            setPadding(28, 18, 28, 18)
        }
        val sizesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val widths = floatArrayOf(5f, 9f, 15f, 24f, 34f)
        widths.forEachIndexed { idx, w ->
            sizesRow.addView(TextView(this).apply {
                text = "∿"
                textSize = 16f + idx * 3f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(24, 8, 24, 8)
                setOnClickListener { canvasView.setStrokeWidth(w) }
            })
        }
        box.addView(sizesRow)

        val alphaSeek = SeekBar(this).apply {
            max = 255
            progress = 255
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    canvasView.setStrokeAlpha(max(40, p))
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        box.addView(alphaSeek, LinearLayout.LayoutParams(480, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 })
        return box
    }

    private fun buildTextBar(): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 8, 20, 8)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 14)
        }
        top.addView(makeChip("B Bold") { isTextBold = !isTextBold; canvasView.updateLastTextStyle(isTextBold, isTextFill, selectedColor) })
        top.addView(makeChip("Fill Box") { isTextFill = !isTextFill; canvasView.updateLastTextStyle(isTextBold, isTextFill, selectedColor) })
        top.addView(makeChip("+ Text") { showTextDialog() })
        wrap.addView(top)

        val colorsScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val colorsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        palette.forEach { col ->
            colorsRow.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(64, 64).apply { setMargins(14, 4, 14, 4) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(col)
                    setStroke(3, Color.parseColor("#66FFFFFF"))
                }
                setOnClickListener {
                    selectedColor = col
                    canvasView.updateLastTextStyle(isTextBold, isTextFill, selectedColor)
                }
            })
        }
        colorsScroll.addView(colorsRow)
        wrap.addView(colorsScroll)
        return wrap
    }

    private fun buildStickersStrip(): View {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 10, 16, 10)
        }
        val addBtn = TextView(this).apply {
            text = "+"
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(120, 120).apply { rightMargin = 14 }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A2A2A"))
                cornerRadius = 18f
            }
            setOnClickListener { pickImage.launch("image/*") }
        }
        row.addView(addBtn)

        // Load latest 12 gallery images directly for instant 1-tap overlay
        val projection = arrayOf(MediaStore.Images.Media._ID)
        val sort = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, null, null, sort)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            var count = 0
            while (c.moveToNext() && count < 12) {
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
                val thumb = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(120, 120).apply { rightMargin = 12 }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageURI(uri)
                    setOnClickListener {
                        contentResolver.openInputStream(uri)?.use { s ->
                            BitmapFactory.decodeStream(s)?.let { bmp -> canvasView.addOverlayBitmap(bmp) }
                        }
                    }
                }
                row.addView(thumb)
                count++
            }
        }
        scroll.addView(row)
        return scroll
    }

    private fun makeChip(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 13f
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#2A2A2A"))
            cornerRadius = 30f
        }
        setPadding(28, 12, 28, 12)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(12, 0, 12, 0)
        }
        setOnClickListener { onClick() }
    }

    private fun showColorPickerDialog(dot: View) {
        val names = arrayOf("Red", "Orange", "Yellow", "Green", "Teal", "Blue", "Purple", "White", "Black")
        AlertDialog.Builder(this)
            .setTitle("Pick Color")
            .setItems(names) { _, which ->
                selectedColor = palette[which]
                canvasView.setPenColor(selectedColor)
                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(selectedColor)
                    setStroke(8, Color.parseColor("#00D2D3"))
                }
            }.show()
    }

    private fun showTextDialog() {
        val et = EditText(this).apply { hint = "Please enter text" }
        AlertDialog.Builder(this)
            .setTitle("Add Text")
            .setView(et)
            .setPositiveButton("Done") { _, _ ->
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

class OnePlusCanvasView(context: android.content.Context, private var baseBitmap: Bitmap) : View(context) {
    enum class Mode { PEN, HIGHLIGHTER, TAPE, ERASER, OVERLAY }
    private var mode = Mode.PEN
    fun currentMode() = mode

    private var viewScale = 1f
    private var panX = 0f
    private var panY = 0f
    private var isMultiTouch = false
    private var lastFocusX = 0f
    private var lastFocusY = 0f

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            viewScale = (viewScale * detector.scaleFactor).coerceIn(1f, 6f)
            invalidate()
            return true
        }
    })

    data class InkSeg(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float)
    data class InkStroke(val segments: MutableList<InkSeg>, val color: Int, val alpha: Int, val isEraser: Boolean)
    data class TapeStrip(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val thickness: Float)
    data class OverlayItem(
        var bmp: Bitmap, var rect: RectF, var aspect: Float,
        var text: String? = null, var textColor: Int = Color.RED, var isBold: Boolean = true, var isFill: Boolean = false
    )

    private var penColor = Color.parseColor("#FF3B30")
    private var baseWidth = 9f
    private var penAlpha = 255
    private val strokes = mutableListOf<InkStroke>()
    private val undoneStrokes = mutableListOf<InkStroke>()
    private var activeStroke: InkStroke? = null
    private val tapes = mutableListOf<TapeStrip>()
    private var activeTape: TapeStrip? = null
    private val overlays = mutableListOf<OverlayItem>()
    private var selectedOverlay: OverlayItem? = null

    private var lastX = 0f; private var lastY = 0f; private var lastTime = 0L
    private var resizing = false; private var dragLastX = 0f; private var dragLastY = 0f

    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val tapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F5E6C4"); style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3f }
    private val handleBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val handleIconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 28f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    fun setMode(m: Mode) { mode = m; if (m != Mode.OVERLAY) selectedOverlay = null; invalidate() }
    fun setPenColor(c: Int) { penColor = c }
    fun setStrokeWidth(w: Float) { baseWidth = w }
    fun setStrokeAlpha(a: Int) { penAlpha = a }

    fun undo() {
        if (strokes.isNotEmpty()) undoneStrokes.add(strokes.removeAt(strokes.lastIndex))
        else if (tapes.isNotEmpty()) tapes.removeAt(tapes.lastIndex)
        else if (overlays.isNotEmpty()) { overlays.removeAt(overlays.lastIndex); selectedOverlay = overlays.lastOrNull() }
        invalidate()
    }
    fun redo() {
        if (undoneStrokes.isNotEmpty()) strokes.add(undoneStrokes.removeAt(undoneStrokes.lastIndex))
        invalidate()
    }

    fun addOverlayBitmap(bmp: Bitmap) {
        val aspect = bmp.width.toFloat() / max(1, bmp.height)
        val w = baseBitmap.width * 0.45f
        val h = w / aspect
        val cx = baseBitmap.width / 2f; val cy = baseBitmap.height / 2f
        val item = OverlayItem(bmp, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), aspect)
        overlays.add(item); selectedOverlay = item; mode = Mode.OVERLAY
        invalidate()
    }

    fun addOverlayText(text: String, color: Int, bold: Boolean, fill: Boolean) {
        val bmp = renderTextBitmap(text, color, bold, fill)
        val aspect = bmp.width.toFloat() / max(1, bmp.height)
        val w = baseBitmap.width * 0.55f
        val h = w / aspect
        val cx = baseBitmap.width / 2f; val cy = baseBitmap.height / 2f
        val item = OverlayItem(bmp, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), aspect, text, color, bold, fill)
        overlays.add(item); selectedOverlay = item; mode = Mode.OVERLAY
        invalidate()
    }

    fun updateLastTextStyle(bold: Boolean, fill: Boolean, color: Int) {
        val sel = selectedOverlay ?: overlays.lastOrNull { it.text != null } ?: return
        val t = sel.text ?: return
        sel.isBold = bold; sel.isFill = fill; sel.textColor = color
        sel.bmp = renderTextBitmap(t, color, bold, fill)
        sel.aspect = sel.bmp.width.toFloat() / max(1, sel.bmp.height)
        val cx = sel.rect.centerX(); val cy = sel.rect.centerY()
        val w = sel.rect.width(); val h = w / sel.aspect
        sel.rect.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        selectedOverlay = sel
        invalidate()
    }

    private fun renderTextBitmap(text: String, color: Int, bold: Boolean, fill: Boolean): Bitmap {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = if (fill) (if (color == Color.WHITE) Color.BLACK else Color.WHITE) else color
            textSize = 90f
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val tw = tp.measureText(text).toInt() + 60
        val th = 148
        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (fill) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
            c.drawRoundRect(0f, 0f, tw.toFloat(), th.toFloat(), 24f, 24f, bg)
        }
        c.drawText(text, 30f, 108f, tp)
        return bmp
    }

    fun quickCrop() {
        val nw = (baseBitmap.width * 0.88f).toInt()
        val nh = (baseBitmap.height * 0.88f).toInt()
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val (fit, dx, dy) = baseFit()
        canvas.save()
        canvas.translate(width / 2f + panX, height / 2f + panY)
        canvas.scale(viewScale, viewScale)
        canvas.translate(-width / 2f + dx, -height / 2f + dy)
        canvas.scale(fit, fit)

        canvas.drawBitmap(baseBitmap, 0f, 0f, null)
        tapes.forEach { t -> tapePaint.strokeWidth = t.thickness; canvas.drawLine(t.x1, t.y1, t.x2, t.y2, tapePaint) }
        activeTape?.let { t -> tapePaint.strokeWidth = t.thickness; canvas.drawLine(t.x1, t.y1, t.x2, t.y2, tapePaint) }

        val layer = canvas.saveLayer(0f, 0f, baseBitmap.width.toFloat(), baseBitmap.height.toFloat(), null)
        strokes.forEach { drawStroke(canvas, it) }
        activeStroke?.let { drawStroke(canvas, it) }
        canvas.restoreToCount(layer)

        overlays.forEach { ov ->
            canvas.drawBitmap(ov.bmp, null, ov.rect, null)
            if (ov === selectedOverlay) {
                canvas.drawRect(ov.rect, boxPaint)
                val r = 24f / (fit * viewScale)
                // Top-left Delete (×)
                canvas.drawCircle(ov.rect.left, ov.rect.top, r, handleBgPaint)
                canvas.drawText("×", ov.rect.left, ov.rect.top + r * 0.35f, handleIconPaint.apply { textSize = r * 1.3f })
                // Bottom-right Resize (⤢)
                canvas.drawCircle(ov.rect.right, ov.rect.bottom, r, handleBgPaint)
                canvas.drawText("⤢", ov.rect.right, ov.rect.bottom + r * 0.35f, handleIconPaint.apply { textSize = r * 1.1f })
            }
        }
        canvas.restore()
    }

    private fun drawStroke(canvas: Canvas, s: InkStroke) {
        if (s.isEraser) { inkPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR); inkPaint.color = Color.TRANSPARENT }
        else { inkPaint.xfermode = null; inkPaint.color = s.color; inkPaint.alpha = s.alpha }
        s.segments.forEach { seg -> inkPaint.strokeWidth = seg.width; canvas.drawLine(seg.x1, seg.y1, seg.x2, seg.y2, inkPaint) }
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
        if (event.action == MotionEvent.ACTION_DOWN) {
            selectedOverlay?.let { sel ->
                if (hypot(x - sel.rect.left, y - sel.rect.top) < 65f) {
                    overlays.remove(sel); selectedOverlay = null; invalidate(); return true
                }
            }
            val hit = overlays.lastOrNull { it.rect.contains(x, y) || hypot(x - it.rect.right, y - it.rect.bottom) < 65f }
            if (hit != null) {
                selectedOverlay = hit; mode = Mode.OVERLAY
                resizing = hypot(x - hit.rect.right, y - hit.rect.bottom) < 65f
                dragLastX = x; dragLastY = y; invalidate(); return true
            }
        }

        if (mode == Mode.OVERLAY && selectedOverlay != null) {
            val sel = selectedOverlay!!
            when (event.action) {
                MotionEvent.ACTION_MOVE -> {
                    if (resizing) {
                        val nw = max(80f, x - sel.rect.left)
                        sel.rect.right = sel.rect.left + nw
                        sel.rect.bottom = sel.rect.top + nw / sel.aspect
                    } else { sel.rect.offset(x - dragLastX, y - dragLastY); dragLastX = x; dragLastY = y }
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
            invalidate(); return true
        }

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                undoneStrokes.clear()
                val a = if (mode == Mode.HIGHLIGHTER) 110 else penAlpha
                activeStroke = InkStroke(mutableListOf(), penColor, a, mode == Mode.ERASER)
                lastX = x; lastY = y; lastTime = System.currentTimeMillis()
            }
            MotionEvent.ACTION_MOVE -> {
                val now = System.currentTimeMillis()
                val speed = hypot(x - lastX, y - lastY) / max(1L, now - lastTime).toFloat()
                val w = when (mode) {
                    Mode.ERASER -> baseWidth * 3.2f
                    Mode.HIGHLIGHTER -> baseWidth * 2.8f
                    else -> baseWidth * (1.25f - (speed * 0.25f).coerceIn(0f, 0.55f))
                }
                activeStroke?.segments?.add(InkSeg(lastX, lastY, x, y, w))
                lastX = x; lastY = y; lastTime = now
            }
            MotionEvent.ACTION_UP -> { activeStroke?.let { if (it.segments.isNotEmpty()) strokes.add(it) }; activeStroke = null }
        }
        invalidate()
        return true
    }

    fun exportBitmap(): Bitmap {
        val out = baseBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        tapes.forEach { t -> tapePaint.strokeWidth = t.thickness; c.drawLine(t.x1, t.y1, t.x2, t.y2, tapePaint) }
        strokes.forEach { drawStroke(c, it) }
        overlays.forEach { c.drawBitmap(it.bmp, null, it.rect, null) }
        return out
    }
}
