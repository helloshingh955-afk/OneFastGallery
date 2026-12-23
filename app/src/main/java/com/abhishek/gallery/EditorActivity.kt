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
import kotlin.math.abs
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
    private var activeTab = Tab.MAIN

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
            decodeFastScaled(it, 1400)?.let { bmp -> canvasView.addOverlayBitmap(bmp) }
        }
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

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val canvasFrame = FrameLayout(this)
        canvasView = OnePlusCanvasView(this, bitmap)
        canvasFrame.addView(canvasView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        penPopupPill = buildPenPopupPill()
        penPopupPill.visibility = View.GONE
        canvasFrame.addView(penPopupPill, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = 20 })

        root.addView(canvasFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        modePanelContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            setPadding(0, 12, 0, 8)
        }
        root.addView(modePanelContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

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
            setOnClickListener { if (activeTab == Tab.MAIN) finish() else switchTab(Tab.MAIN) }
        }
        bottomRow.addView(cancelBtn)
        bottomRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        bottomRow.addView(TextView(this).apply {
            text = "↶"; textSize = 24f; setTextColor(Color.WHITE); setPadding(28, 0, 28, 0)
            setOnClickListener { canvasView.undo() }
        })
        bottomRow.addView(TextView(this).apply {
            text = "↷"; textSize = 24f; setTextColor(Color.parseColor("#88FFFFFF")); setPadding(28, 0, 28, 0)
            setOnClickListener { canvasView.redo() }
        })
        bottomRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        mainSaveBtn = TextView(this).apply {
            text = "Save"; textSize = 14f; setTextColor(Color.BLACK); gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(Color.parseColor("#F5B82E")); cornerRadius = 40f }
            setPadding(44, 14, 44, 14)
            setOnClickListener { if (activeTab == Tab.MAIN) saveAndMoveOldToBin() else switchTab(Tab.MAIN) }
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
            mainSaveBtn.background = GradientDrawable().apply { setColor(Color.parseColor("#F5B82E")); cornerRadius = 40f }
            modePanelContainer.addView(buildMainToolsBar())
        } else {
            mainSaveBtn.text = "Done"
            mainSaveBtn.setTextColor(Color.parseColor("#F5B82E"))
            mainSaveBtn.background = null
            when (tab) {
                Tab.MARKUP -> { canvasView.setMode(OnePlusCanvasView.Mode.PEN); modePanelContainer.addView(buildMarkupBar()) }
                Tab.TEXT -> modePanelContainer.addView(buildTextBar())
                Tab.STICKERS -> { canvasView.setMode(OnePlusCanvasView.Mode.OVERLAY); modePanelContainer.addView(buildStickersStrip()) }
                else -> {}
            }
        }
    }

    private fun buildMainToolsBar(): View {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(20, 8, 20, 8) }
        val items = listOf(
            Triple("✂", "Crop") { canvasView.quickCrop() },
            Triple("✎", "Markup") { switchTab(Tab.MARKUP) },
            Triple("T", "Text") { switchTab(Tab.TEXT); showTextDialog() },
            Triple("▭", "Tape") { switchTab(Tab.MARKUP); canvasView.setMode(OnePlusCanvasView.Mode.TAPE) },
            Triple("⧉", "Stickers") { switchTab(Tab.STICKERS) }
        )
        items.forEach { (icon, label, action) ->
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(26, 4, 26, 4); setOnClickListener { action() } }
            val circle = TextView(this).apply {
                text = icon; textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(112, 112)
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#1E1E1E")) }
            }
            val tv = TextView(this).apply { text = label; textSize = 11f; setTextColor(Color.parseColor("#CCCCCC")); setPadding(0, 10, 0, 0) }
            col.addView(circle); col.addView(tv); row.addView(col)
        }
        scroll.addView(row); return scroll
    }

    private fun buildMarkupBar(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(20, 16, 20, 16) }
        val wheel = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(82, 82).apply { rightMargin = 32 }
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(selectedColor); setStroke(8, Color.parseColor("#00D2D3")) }
            setOnClickListener { showColorPickerDialog(this) }
        }
        row.addView(wheel)
        listOf("✒" to OnePlusCanvasView.Mode.PEN, "🖍" to OnePlusCanvasView.Mode.HIGHLIGHTER, "▭" to OnePlusCanvasView.Mode.TAPE, "⌫" to OnePlusCanvasView.Mode.ERASER).forEach { (icon, m) ->
            row.addView(TextView(this).apply {
                text = icon; textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, 96, 1f)
                setOnClickListener {
                    if (canvasView.currentMode() == m && m != OnePlusCanvasView.Mode.ERASER) {
                        penPopupPill.visibility = if (penPopupPill.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    } else {
                        penPopupPill.visibility = View.GONE
                        canvasView.setMode(m)
                    }
                }
            })
        }
        return row
    }

    private fun buildPenPopupPill(): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.parseColor("#E6222222")); cornerRadius = 40f; setStroke(1, Color.parseColor("#33FFFFFF")) }
            setPadding(28, 18, 28, 18)
        }
        val sizesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        floatArrayOf(5f, 9f, 15f, 24f, 34f).forEachIndexed { idx, w ->
            sizesRow.addView(TextView(this).apply {
                text = "∿"; textSize = 16f + idx * 3f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(24, 8, 24, 8)
                setOnClickListener { canvasView.setStrokeWidth(w) }
            })
        }
        box.addView(sizesRow)
        box.addView(SeekBar(this).apply {
            max = 255; progress = 255
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { canvasView.setStrokeAlpha(max(40, p)) }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(480, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 })
        return box
    }

    private fun buildTextBar(): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 8, 20, 8) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, 0, 0, 14) }
        top.addView(makeChip("B Bold") { isTextBold = !isTextBold; canvasView.updateLastTextStyle(isTextBold, isTextFill, selectedColor) })
        top.addView(makeChip("Fill Box") { isTextFill = !isTextFill; canvasView.updateLastTextStyle(isTextBold, isTextFill, selectedColor) })
        top.addView(makeChip("+ Text") { showTextDialog() })
        wrap.addView(top)
        val colorsScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val colorsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        palette.forEach { col ->
            colorsRow.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(64, 64).apply { setMargins(14, 4, 14, 4) }
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(col); setStroke(3, Color.parseColor("#66FFFFFF")) }
                setOnClickListener { selectedColor = col; canvasView.updateLastTextStyle(isTextBold, isTextFill, selectedColor) }
            })
        }
        colorsScroll.addView(colorsRow); wrap.addView(colorsScroll); return wrap
    }

    private fun buildStickersStrip(): View {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(16, 10, 16, 10) }
        row.addView(TextView(this).apply {
            text = "+"; textSize = 28f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(120, 120).apply { rightMargin = 14 }
            background = GradientDrawable().apply { setColor(Color.parseColor("#2A2A2A")); cornerRadius = 18f }
            setOnClickListener { pickImage.launch("image/*") }
        })
        val projection = arrayOf(MediaStore.Images.Media._ID)
        val sort = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, null, null, sort)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            var count = 0
            while (c.moveToNext() && count < 12) {
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
                row.addView(ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(120, 120).apply { rightMargin = 12 }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageURI(uri)
                    setOnClickListener { decodeFastScaled(uri, 1400)?.let { bmp -> canvasView.addOverlayBitmap(bmp) } }
                })
                count++
            }
        }
        scroll.addView(row); return scroll
    }

    private fun makeChip(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 13f; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { setColor(Color.parseColor("#2A2A2A")); cornerRadius = 30f }
        setPadding(28, 12, 28, 12)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(12, 0, 12, 0) }
        setOnClickListener { onClick() }
    }

    private fun showColorPickerDialog(dot: View) {
        val names = arrayOf("Red", "Orange", "Yellow", "Green", "Teal", "Blue", "Purple", "White", "Black")
        AlertDialog.Builder(this).setTitle("Pick Color").setItems(names) { _, which ->
            selectedColor = palette[which]; canvasView.setPenColor(selectedColor)
            dot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(selectedColor); setStroke(8, Color.parseColor("#00D2D3")) }
        }.show()
    }

    private fun showTextDialog() {
        val et = EditText(this).apply { hint = "Please enter text" }
        AlertDialog.Builder(this).setTitle("Add Text").setView(et)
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

    private var viewScale = 1f; private var panX = 0f; private var panY = 0f
    private var isMultiTouch = false; private var lastFocusX = 0f; private var lastFocusY = 0f

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            viewScale = (viewScale * detector.scaleFactor).coerceIn(1f, 6f); invalidate(); return true
        }
    })

    // Unified Drawing Layer: PEN, HIGHLIGHTER, BORDERLESS TAPE & ERASER all in exact order (so Eraser erases Tape too!)
    data class DrawSeg(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float)
    data class DrawOp(val segments: MutableList<DrawSeg>, val color: Int, val alpha: Int, val isEraser: Boolean, val isTape: Boolean)

    // Overlay with direct 4-edge cropping (srcRect) + resize/move (destRect)
    data class OverlayItem(
        var bmp: Bitmap, var rect: RectF, var src: RectF,
        var text: String? = null, var textColor: Int = Color.RED, var isBold: Boolean = true, var isFill: Boolean = false
    )

    private var penColor = Color.parseColor("#FF3B30")
    private var baseWidth = 9f
    private var penAlpha = 255
    private val ops = mutableListOf<DrawOp>()
    private val undoneOps = mutableListOf<DrawOp>()
    private var activeOp: DrawOp? = null
    private val overlays = mutableListOf<OverlayItem>()
    private var selectedOverlay: OverlayItem? = null

    private enum class Handle { NONE, MOVE, RESIZE, CROP_LEFT, CROP_RIGHT, CROP_TOP, CROP_BOTTOM }
    private var activeHandle = Handle.NONE
    private var lastX = 0f; private var lastY = 0f; private var lastTime = 0L

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8"); style = Paint.Style.STROKE; strokeWidth = 4f }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    fun setMode(m: Mode) { mode = m; if (m != Mode.OVERLAY) selectedOverlay = null; invalidate() }
    fun setPenColor(c: Int) { penColor = c }
    fun setStrokeWidth(w: Float) { baseWidth = w }
    fun setStrokeAlpha(a: Int) { penAlpha = a }

    fun undo() {
        if (ops.isNotEmpty()) undoneOps.add(ops.removeAt(ops.lastIndex))
        else if (overlays.isNotEmpty()) { overlays.removeAt(overlays.lastIndex); selectedOverlay = overlays.lastOrNull() }
        invalidate()
    }
    fun redo() {
        if (undoneOps.isNotEmpty()) ops.add(undoneOps.removeAt(undoneOps.lastIndex))
        invalidate()
    }

    fun addOverlayBitmap(bmp: Bitmap) {
        val aspect = bmp.width.toFloat() / max(1, bmp.height)
        val w = baseBitmap.width * 0.48f; val h = w / aspect
        val cx = baseBitmap.width / 2f; val cy = baseBitmap.height / 2f
        val item = OverlayItem(bmp, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()))
        overlays.add(item); selectedOverlay = item; mode = Mode.OVERLAY; invalidate()
    }

    fun addOverlayText(text: String, color: Int, bold: Boolean, fill: Boolean) {
        val bmp = renderTextBitmap(text, color, bold, fill)
        val aspect = bmp.width.toFloat() / max(1, bmp.height)
        val w = baseBitmap.width * 0.55f; val h = w / aspect
        val cx = baseBitmap.width / 2f; val cy = baseBitmap.height / 2f
        val item = OverlayItem(bmp, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()), text, color, bold, fill)
        overlays.add(item); selectedOverlay = item; mode = Mode.OVERLAY; invalidate()
    }

    fun updateLastTextStyle(bold: Boolean, fill: Boolean, color: Int) {
        val sel = selectedOverlay ?: overlays.lastOrNull { it.text != null } ?: return
        val t = sel.text ?: return
        sel.isBold = bold; sel.isFill = fill; sel.textColor = color
        sel.bmp = renderTextBitmap(t, color, bold, fill)
        sel.src.set(0f, 0f, sel.bmp.width.toFloat(), sel.bmp.height.toFloat())
        val aspect = sel.bmp.width.toFloat() / max(1, sel.bmp.height)
        val cx = sel.rect.centerX(); val cy = sel.rect.centerY()
        val w = sel.rect.width(); sel.rect.set(cx - w / 2, cy - (w / aspect) / 2, cx + w / 2, cy + (w / aspect) / 2)
        selectedOverlay = sel; invalidate()
    }

    private fun renderTextBitmap(text: String, color: Int, bold: Boolean, fill: Boolean): Bitmap {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = if (fill) (if (color == Color.WHITE) Color.BLACK else Color.WHITE) else color
            textSize = 90f; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val tw = tp.measureText(text).toInt() + 60; val th = 148
        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (fill) c.drawRoundRect(0f, 0f, tw.toFloat(), th.toFloat(), 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        c.drawText(text, 30f, 108f, tp); return bmp
    }

    fun quickCrop() {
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val (fit, dx, dy) = baseFit()
        canvas.save()
        canvas.translate(width / 2f + panX, height / 2f + panY)
        canvas.scale(viewScale, viewScale)
        canvas.translate(-width / 2f + dx, -height / 2f + dy)
        canvas.scale(fit, fit)

        canvas.drawBitmap(baseBitmap, 0f, 0f, null)

        // Unified Ink + Borderless Tape layer (so Eraser erases Tape cleanly!)
        val layer = canvas.saveLayer(0f, 0f, baseBitmap.width.toFloat(), baseBitmap.height.toFloat(), null)
        ops.forEach { drawOp(canvas, it) }
        activeOp?.let { drawOp(canvas, it) }
        canvas.restoreToCount(layer)

        overlays.forEach { ov ->
            val srcInt = Rect(ov.src.left.toInt(), ov.src.top.toInt(), ov.src.right.toInt(), ov.src.bottom.toInt())
            canvas.drawBitmap(ov.bmp, srcInt, ov.rect, null)
            if (ov === selectedOverlay) {
                canvas.drawRect(ov.rect, boxPaint)
                val u = 1f / (fit * viewScale)
                val r = 22f * u
                val barLen = 36f * u
                val barThick = 8f * u
                // 4 Side-bar crop handles (Left, Right, Top, Bottom)
                canvas.drawRoundRect(ov.rect.left - barThick/2, ov.rect.centerY() - barLen/2, ov.rect.left + barThick/2, ov.rect.centerY() + barLen/2, barThick, barThick, barPaint)
                canvas.drawRoundRect(ov.rect.right - barThick/2, ov.rect.centerY() - barLen/2, ov.rect.right + barThick/2, ov.rect.centerY() + barLen/2, barThick, barThick, barPaint)
                canvas.drawRoundRect(ov.rect.centerX() - barLen/2, ov.rect.top - barThick/2, ov.rect.centerX() + barLen/2, ov.rect.top + barThick/2, barThick, barThick, barPaint)
                canvas.drawRoundRect(ov.rect.centerX() - barLen/2, ov.rect.bottom - barThick/2, ov.rect.centerX() + barLen/2, ov.rect.bottom + barThick/2, barThick, barThick, barPaint)
                // Top-left Delete (×) & Bottom-right Resize (⤢)
                canvas.drawCircle(ov.rect.left, ov.rect.top, r, barPaint)
                canvas.drawText("×", ov.rect.left, ov.rect.top + r * 0.35f, iconPaint.apply { textSize = r * 1.3f })
                canvas.drawCircle(ov.rect.right, ov.rect.bottom, r, barPaint)
                canvas.drawText("⤢", ov.rect.right, ov.rect.bottom + r * 0.35f, iconPaint.apply { textSize = r * 1.1f })
            }
        }
        canvas.restore()
    }

    private fun drawOp(canvas: Canvas, op: DrawOp) {
        if (op.isEraser) {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            paint.color = Color.TRANSPARENT
            paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        } else if (op.isTape) {
            paint.xfermode = null
            paint.color = Color.parseColor("#F5E6C4") // Pure borderless masking paper tape
            paint.alpha = 255
            paint.strokeCap = Paint.Cap.BUTT; paint.strokeJoin = Paint.Join.BEVEL
        } else {
            paint.xfermode = null
            paint.color = op.color; paint.alpha = op.alpha
            paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        }
        op.segments.forEach { s -> paint.strokeWidth = s.width; canvas.drawLine(s.x1, s.y1, s.x2, s.y2, paint) }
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
        val tol = 55f / viewScale

        if (event.action == MotionEvent.ACTION_DOWN) {
            selectedOverlay?.let { sel ->
                if (hypot(x - sel.rect.left, y - sel.rect.top) < tol) {
                    overlays.remove(sel); selectedOverlay = null; invalidate(); return true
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
                activeHandle = when {
                    hypot(x - hit.rect.right, y - hit.rect.bottom) < tol -> Handle.RESIZE
                    abs(x - hit.rect.left) < tol && abs(y - hit.rect.centerY()) < tol -> Handle.CROP_LEFT
                    abs(x - hit.rect.right) < tol && abs(y - hit.rect.centerY()) < tol -> Handle.CROP_RIGHT
                    abs(y - hit.rect.top) < tol && abs(x - hit.rect.centerX()) < tol -> Handle.CROP_TOP
                    abs(y - hit.rect.bottom) < tol && abs(x - hit.rect.centerX()) < tol -> Handle.CROP_BOTTOM
                    else -> Handle.MOVE
                }
                invalidate(); return true
            }
        }

        if (mode == Mode.OVERLAY && selectedOverlay != null) {
            val sel = selectedOverlay!!
            val dx = x - lastX; val dy = y - lastY
            when (event.action) {
                MotionEvent.ACTION_MOVE -> {
                    val sx = sel.src.width() / max(1f, sel.rect.width())
                    val sy = sel.src.height() / max(1f, sel.rect.height())
                    when (activeHandle) {
                        Handle.MOVE -> sel.rect.offset(dx, dy)
                        Handle.RESIZE -> {
                            val nw = max(60f, x - sel.rect.left)
                            val aspect = sel.src.width() / max(1f, sel.src.height())
                            sel.rect.right = sel.rect.left + nw
                            sel.rect.bottom = sel.rect.top + nw / aspect
                        }
                        Handle.CROP_LEFT -> {
                            val newL = (sel.rect.left + dx).coerceIn(sel.rect.left - sel.src.left / sx, sel.rect.right - 60f)
                            sel.src.left = (sel.src.left + (newL - sel.rect.left) * sx).coerceIn(0f, sel.src.right - 20f)
                            sel.rect.left = newL
                        }
                        Handle.CROP_RIGHT -> {
                            val newR = (sel.rect.right + dx).coerceIn(sel.rect.left + 60f, sel.rect.right + (sel.bmp.width - sel.src.right) / sx)
                            sel.src.right = (sel.src.right + (newR - sel.rect.right) * sx).coerceIn(sel.src.left + 20f, sel.bmp.width.toFloat())
                            sel.rect.right = newR
                        }
                        Handle.CROP_TOP -> {
                            val newT = (sel.rect.top + dy).coerceIn(sel.rect.top - sel.src.top / sy, sel.rect.bottom - 60f)
                            sel.src.top = (sel.src.top + (newT - sel.rect.top) * sy).coerceIn(0f, sel.src.bottom - 20f)
                            sel.rect.top = newT
                        }
                        Handle.CROP_BOTTOM -> {
                            val newB = (sel.rect.bottom + dy).coerceIn(sel.rect.top + 60f, sel.rect.bottom + (sel.bmp.height - sel.src.bottom) / sy)
                            sel.src.bottom = (sel.src.bottom + (newB - sel.rect.bottom) * sy).coerceIn(sel.src.top + 20f, sel.bmp.height.toFloat())
                            sel.rect.bottom = newB
                        }
                        Handle.NONE -> {}
                    }
                    lastX = x; lastY = y; invalidate()
                }
                MotionEvent.ACTION_UP -> activeHandle = Handle.NONE
            }
            return true
        }

        if (mode == Mode.TAPE) {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { undoneOps.clear(); lastX = x; lastY = y; activeOp = DrawOp(mutableListOf(), 0, 255, false, true) }
                MotionEvent.ACTION_MOVE -> {
                    activeOp?.segments?.clear()
                    activeOp?.segments?.add(DrawSeg(lastX, lastY, x, y, max(36f, baseWidth * 3.8f)))
                }
                MotionEvent.ACTION_UP -> { activeOp?.let { if (it.segments.isNotEmpty()) ops.add(it) }; activeOp = null }
            }
            invalidate(); return true
        }

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                undoneOps.clear()
                val a = if (mode == Mode.HIGHLIGHTER) 110 else penAlpha
                activeOp = DrawOp(mutableListOf(), penColor, a, mode == Mode.ERASER, false)
                lastX = x; lastY = y; lastTime = System.currentTimeMillis()
            }
            MotionEvent.ACTION_MOVE -> {
                val now = System.currentTimeMillis()
                val speed = hypot(x - lastX, y - lastY) / max(1L, now - lastTime).toFloat()
                val w = when (mode) {
                    Mode.ERASER -> baseWidth * 3.5f
                    Mode.HIGHLIGHTER -> baseWidth * 2.8f
                    else -> baseWidth * (1.25f - (speed * 0.25f).coerceIn(0f, 0.55f))
                }
                activeOp?.segments?.add(DrawSeg(lastX, lastY, x, y, w))
                lastX = x; lastY = y; lastTime = now
            }
            MotionEvent.ACTION_UP -> { activeOp?.let { if (it.segments.isNotEmpty()) ops.add(it) }; activeOp = null }
        }
        invalidate(); return true
    }

    fun exportBitmap(): Bitmap {
        val out = baseBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val layer = c.saveLayer(0f, 0f, baseBitmap.width.toFloat(), baseBitmap.height.toFloat(), null)
        ops.forEach { drawOp(c, it) }
        c.restoreToCount(layer)
        overlays.forEach { ov ->
            val srcInt = Rect(ov.src.left.toInt(), ov.src.top.toInt(), ov.src.right.toInt(), ov.src.bottom.toInt())
            c.drawBitmap(ov.bmp, srcInt, ov.rect, null)
        }
        return out
    }
}
