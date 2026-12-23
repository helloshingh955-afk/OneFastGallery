package com.abhishek.gallery

import android.app.AlertDialog
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

class EditorActivity : AppCompatActivity() {
    private lateinit var canvasView: FastCanvasView
    private var sourcePath: String = ""
    private val penColors = intArrayOf(Color.RED, Color.YELLOW, Color.CYAN)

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

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?.copy(Bitmap.Config.ARGB_8888, true) ?: return finish()

        canvasView = FastCanvasView(this, bitmap)
        root.addView(canvasView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bar1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0B0F1A"))
            setPadding(4, 8, 4, 4)
        }
        val bar2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0B0F1A"))
            setPadding(4, 4, 4, 16)
        }

        penColors.forEachIndexed { idx, _ ->
            bar1.addView(Button(this).apply {
                text = "●"
                textSize = 18f
                setTextColor(penColors[idx])
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener {
                    canvasView.setPen(penColors[idx])
                    showSizeDialog(idx, this)
                }
                setOnLongClickListener {
                    showColorPicker(idx, this)
                    true
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

        bar1.addView(makeBtn("Pix", Color.WHITE) { canvasView.mode = FastCanvasView.Mode.PIXELATE })
        bar1.addView(makeBtn("Era", Color.LTGRAY) { canvasView.setEraser() })
        bar1.addView(makeBtn("Undo", Color.WHITE) { canvasView.undo() })

        bar2.addView(makeBtn("Text", Color.WHITE) { showTextDialog() })
        bar2.addView(makeBtn("Img", Color.WHITE) { pickImage.launch("image/*") })
        bar2.addView(makeBtn("Crop", Color.WHITE) { canvasView.quickCrop() })
        bar2.addView(makeBtn("Save", Color.GREEN) { saveAndMoveOldToBin() })

        root.addView(bar1)
        root.addView(bar2)
        setContentView(root)
    }

    private fun makeBtn(label: String, color: Int, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 12f
            setTextColor(color)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { onClick() }
        }.also { it.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
    }

    private fun showSizeDialog(idx: Int, btn: Button) {
        val sizes = arrayOf("Thin (6)", "Medium (12)", "Thick (22)", "Bold (36)")
        val vals = floatArrayOf(6f, 12f, 22f, 36f)
        AlertDialog.Builder(this)
            .setTitle("Pen Thickness")
            .setItems(sizes) { _, which -> canvasView.setStrokeWidth(vals[which]) }
            .setNeutralButton("Color") { _, _ -> showColorPicker(idx, btn) }
            .show()
    }

    private fun showColorPicker(idx: Int, btn: Button) {
        val names = arrayOf("Red", "Yellow", "Cyan", "Green", "White", "Magenta", "Orange")
        val cols = intArrayOf(Color.RED, Color.YELLOW, Color.CYAN, Color.GREEN, Color.WHITE, Color.MAGENTA, Color.rgb(255, 140, 0))
        AlertDialog.Builder(this)
            .setTitle("Pick Color")
            .setItems(names) { _, which ->
                penColors[idx] = cols[which]
                btn.setTextColor(cols[which])
                canvasView.setPen(cols[which])
            }.show()
    }

    private fun showTextDialog() {
        val et = EditText(this).apply { hint = "Enter text" }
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
        Toast.makeText(this, "Saved! Old photo moved to Bin", Toast.LENGTH_SHORT).show()
        finish()
    }
}

class FastCanvasView(context: android.content.Context, private var baseBitmap: Bitmap) : View(context) {
    enum class Mode { PEN, PIXELATE, ERASER, OVERLAY }
    var mode = Mode.PEN
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.RED
        strokeWidth = 12f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val paths = mutableListOf<Pair<Path, Paint>>()
    private var currentPath: Path? = null

    data class OverlayItem(var bmp: Bitmap, var rect: RectF, val aspect: Float)
    private val overlays = mutableListOf<OverlayItem>()
    private var activeOverlay: OverlayItem? = null
    private var resizing = false
    private var lastX = 0f
    private var lastY = 0f

    fun setPen(color: Int) {
        mode = Mode.PEN
        paint.xfermode = null
        paint.color = color
    }
    fun setEraser() {
        mode = Mode.ERASER
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        paint.strokeWidth = 36f
    }
    fun setStrokeWidth(w: Float) { paint.strokeWidth = w }
    fun undo() {
        if (paths.isNotEmpty()) { paths.removeAt(paths.lastIndex); invalidate() }
        else if (overlays.isNotEmpty()) { overlays.removeAt(overlays.lastIndex); invalidate() }
    }

    fun addOverlayBitmap(bmp: Bitmap) {
        val aspect = bmp.width.toFloat() / max(1, bmp.height)
        val w = baseBitmap.width * 0.4f
        val h = w / aspect
        val cx = baseBitmap.width / 2f
        val cy = baseBitmap.height / 2f
        overlays.add(OverlayItem(bmp, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), aspect))
        mode = Mode.OVERLAY
        invalidate()
    }

    fun addOverlayText(text: String) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.YELLOW
            textSize = 90f
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(8f, 2f, 2f, Color.BLACK)
        }
        val tw = tp.measureText(text).toInt() + 40
        val th = 140
        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawText(text, 20f, 105f, tp)
        addOverlayBitmap(bmp)
    }

    fun quickCrop() {
        val nw = (baseBitmap.width * 0.85f).toInt()
        val nh = (baseBitmap.height * 0.85f).toInt()
        val ox = (baseBitmap.width - nw) / 2
        val oy = (baseBitmap.height - nh) / 2
        baseBitmap = Bitmap.createBitmap(baseBitmap, ox, oy, nw, nh)
        invalidate()
    }

    private fun transform(): Triple<Float, Float, Float> {
        val scale = min(width.toFloat() / baseBitmap.width, height.toFloat() / baseBitmap.height)
        val dx = (width - baseBitmap.width * scale) / 2f
        val dy = (height - baseBitmap.height * scale) / 2f
        return Triple(scale, dx, dy)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val (scale, dx, dy) = transform()
        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)
        canvas.drawBitmap(baseBitmap, 0f, 0f, null)
        val layer = canvas.saveLayer(0f, 0f, baseBitmap.width.toFloat(), baseBitmap.height.toFloat(), null)
        paths.forEach { (p, pt) -> canvas.drawPath(p, pt) }
        currentPath?.let { canvas.drawPath(it, paint) }
        canvas.restoreToCount(layer)
        overlays.forEach { canvas.drawBitmap(it.bmp, null, it.rect, null) }
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val (scale, dx, dy) = transform()
        val x = (event.x - dx) / scale
        val y = (event.y - dy) / scale

        if (mode == Mode.PIXELATE) {
            if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
                NativeEditor.pixelateRegion(baseBitmap, x.toInt(), y.toInt(), 65, 22)
                invalidate()
            }
            return true
        }

        if (mode == Mode.OVERLAY && overlays.isNotEmpty()) {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    activeOverlay = overlays.lastOrNull { it.rect.contains(x, y) }
                    activeOverlay?.let {
                        resizing = (x > it.rect.right - 90f && y > it.rect.bottom - 90f)
                        lastX = x; lastY = y
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    activeOverlay?.let {
                        if (resizing) {
                            val newW = max(100f, x - it.rect.left)
                            val newH = newW / it.aspect
                            it.rect.right = it.rect.left + newW
                            it.rect.bottom = it.rect.top + newH
                        } else {
                            it.rect.offset(x - lastX, y - lastY)
                            lastX = x; lastY = y
                        }
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP -> activeOverlay = null
            }
            return true
        }

        when (event.action) {
            MotionEvent.ACTION_DOWN -> currentPath = Path().apply { moveTo(x, y) }
            MotionEvent.ACTION_MOVE -> currentPath?.lineTo(x, y)
            MotionEvent.ACTION_UP -> {
                currentPath?.let { paths.add(it to Paint(paint)) }
                currentPath = null
            }
        }
        invalidate()
        return true
    }

    fun exportBitmap(): Bitmap {
        val out = baseBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        paths.forEach { (p, pt) -> c.drawPath(p, pt) }
        overlays.forEach { c.drawBitmap(it.bmp, null, it.rect, null) }
        return out
    }
}
