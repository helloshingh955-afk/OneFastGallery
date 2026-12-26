package com.abhishek.gallery

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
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

enum class UiIcon {
    CLOSE, STAR_OUTLINE, STAR_FILLED, FOLDER, UNDO, REDO,
    CLEAR_ALL, DELETE_TRASH, LOCK, UNLOCK, HIGHLIGHTER,
    TAPE, ERASER, TEXT_T, IMAGE, CROP
}

class VectorIconView(
    context: Context,
    var icon: UiIcon,
    var tintColor: Int = Color.WHITE,
    var strokeDp: Float = 2.1f
) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()

    fun setIcon(newIcon: UiIcon, newTint: Int = tintColor) {
        icon = newIcon
        tintColor = newTint
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val cx = width / 2f
        val cy = height / 2f
        val s = min(width, height) * 0.28f
        p.color = tintColor
        p.strokeWidth = strokeDp * density
        fillP.color = tintColor
        path.reset()

        when (icon) {
            UiIcon.CLOSE -> {
                c.drawLine(cx - s * 0.7f, cy - s * 0.7f, cx + s * 0.7f, cy + s * 0.7f, p)
                c.drawLine(cx + s * 0.7f, cy - s * 0.7f, cx - s * 0.7f, cy + s * 0.7f, p)
            }
            UiIcon.STAR_OUTLINE, UiIcon.STAR_FILLED -> {
                val outer = s * 0.95f
                val inner = s * 0.42f
                for (i in 0..9) {
                    val angle = Math.toRadians((-90 + i * 36).toDouble())
                    val r = if (i % 2 == 0) outer else inner
                    val px = (cx + Math.cos(angle) * r).toFloat()
                    val py = (cy + Math.sin(angle) * r).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                c.drawPath(path, if (icon == UiIcon.STAR_FILLED) fillP else p)
            }
            UiIcon.FOLDER -> {
                path.moveTo(cx - s * 0.95f, cy - s * 0.65f)
                path.lineTo(cx - s * 0.25f, cy - s * 0.65f)
                path.lineTo(cx - s * 0.05f, cy - s * 0.35f)
                path.lineTo(cx + s * 0.95f, cy - s * 0.35f)
                path.lineTo(cx + s * 0.95f, cy + s * 0.7f)
                path.lineTo(cx - s * 0.95f, cy + s * 0.7f)
                path.close()
                c.drawPath(path, p)
            }
            UiIcon.UNDO -> {
                val rect = RectF(cx - s * 0.6f, cy - s * 0.25f, cx + s * 0.8f, cy + s * 0.85f)
                c.drawArc(rect, 180f, 180f, false, p)
                c.drawLine(cx - s * 0.6f, cy + s * 0.3f, cx - s * 0.95f, cy - s * 0.1f, p)
                c.drawLine(cx - s * 0.6f, cy + s * 0.3f, cx - s * 0.2f, cy - s * 0.1f, p)
            }
            UiIcon.REDO -> {
                val rect = RectF(cx - s * 0.8f, cy - s * 0.25f, cx + s * 0.6f, cy + s * 0.85f)
                c.drawArc(rect, 180f, 180f, false, p)
                c.drawLine(cx + s * 0.6f, cy + s * 0.3f, cx + s * 0.95f, cy - s * 0.1f, p)
                c.drawLine(cx + s * 0.6f, cy + s * 0.3f, cx + s * 0.2f, cy - s * 0.1f, p)
            }
            UiIcon.CLEAR_ALL -> {
                c.drawLine(cx - s * 0.85f, cy + s * 0.55f, cx + s * 0.35f, cy - s * 0.65f, p)
                c.drawLine(cx - s * 0.2f, cy + s * 0.55f, cx + s * 0.85f, cy - s * 0.15f, p)
                c.drawLine(cx - s * 0.9f, cy + s * 0.8f, cx + s * 0.9f, cy + s * 0.8f, p)
                c.drawLine(cx - s * 0.75f, cy - s * 0.75f, cx - s * 0.35f, cy - s * 0.35f, p)
                c.drawLine(cx - s * 0.35f, cy - s * 0.75f, cx - s * 0.75f, cy - s * 0.35f, p)
            }
            UiIcon.DELETE_TRASH -> {
                c.drawLine(cx - s * 0.95f, cy - s * 0.55f, cx + s * 0.95f, cy - s * 0.55f, p)
                c.drawLine(cx - s * 0.35f, cy - s * 0.9f, cx + s * 0.35f, cy - s * 0.9f, p)
                c.drawLine(cx - s * 0.7f, cy - s * 0.35f, cx - s * 0.52f, cy + s * 0.88f, p)
                c.drawLine(cx + s * 0.7f, cy - s * 0.35f, cx + s * 0.52f, cy + s * 0.88f, p)
                c.drawLine(cx - s * 0.52f, cy + s * 0.88f, cx + s * 0.52f, cy + s * 0.88f, p)
                c.drawLine(cx - s * 0.2f, cy - s * 0.15f, cx - s * 0.15f, cy + s * 0.58f, p)
                c.drawLine(cx + s * 0.2f, cy - s * 0.15f, cx + s * 0.15f, cy + s * 0.58f, p)
            }
            UiIcon.LOCK, UiIcon.UNLOCK -> {
                val body = RectF(cx - s * 0.7f, cy - s * 0.1f, cx + s * 0.7f, cy + s * 0.85f)
                c.drawRoundRect(body, s * 0.2f, s * 0.2f, p)
                val shackle = RectF(cx - s * 0.42f, cy - s * 0.82f, cx + s * 0.42f, cy - s * 0.05f)
                if (icon == UiIcon.LOCK) {
                    c.drawArc(shackle, 180f, 180f, false, p)
                } else {
                    c.drawArc(shackle, 180f, 145f, false, p)
                }
                c.drawCircle(cx, cy + s * 0.36f, s * 0.12f, fillP)
            }
            UiIcon.HIGHLIGHTER -> {
                path.moveTo(cx - s * 0.25f, cy + s * 0.5f)
                path.lineTo(cx + s * 0.45f, cy - s * 0.8f)
                path.lineTo(cx + s * 0.85f, cy - s * 0.45f)
                path.lineTo(cx + s * 0.15f, cy + s * 0.75f)
                path.close()
                c.drawPath(path, p)
                c.drawLine(cx - s * 0.55f, cy + s * 0.8f, cx + s * 0.1f, cy + s * 0.8f, p)
                c.drawLine(cx - s * 0.45f, cy + s * 0.75f, cx - s * 0.2f, cy + s * 0.45f, p)
            }
            UiIcon.TAPE -> {
                val r = RectF(cx - s * 0.95f, cy - s * 0.42f, cx + s * 0.95f, cy + s * 0.42f)
                c.drawRoundRect(r, s * 0.12f, s * 0.12f, p)
                c.drawLine(cx - s * 0.6f, cy - s * 0.42f, cx - s * 0.6f, cy + s * 0.42f, p)
                c.drawLine(cx + s * 0.6f, cy - s * 0.42f, cx + s * 0.6f, cy + s * 0.42f, p)
            }
            UiIcon.ERASER -> {
                path.moveTo(cx - s * 0.8f, cy + s * 0.25f)
                path.lineTo(cx + s * 0.15f, cy - s * 0.7f)
                path.lineTo(cx + s * 0.85f, cy)
                path.lineTo(cx - s * 0.1f, cy + s * 0.85f)
                path.lineTo(cx - s * 0.55f, cy + s * 0.85f)
                path.close()
                c.drawPath(path, p)
                c.drawLine(cx - s * 0.25f, cy + s * 0.85f, cx + s * 0.8f, cy + s * 0.85f, p)
            }
            UiIcon.TEXT_T -> {
                c.drawLine(cx - s * 0.72f, cy - s * 0.7f, cx + s * 0.72f, cy - s * 0.7f, p)
                c.drawLine(cx, cy - s * 0.7f, cx, cy + s * 0.78f, p)
                c.drawLine(cx - s * 0.3f, cy + s * 0.78f, cx + s * 0.3f, cy + s * 0.78f, p)
            }
            UiIcon.IMAGE -> {
                val frame = RectF(cx - s * 0.88f, cy - s * 0.72f, cx + s * 0.88f, cy + s * 0.72f)
                c.drawRoundRect(frame, s * 0.18f, s * 0.18f, p)
                c.drawCircle(cx - s * 0.4f, cy - s * 0.28f, s * 0.14f, fillP)
                path.moveTo(cx - s * 0.75f, cy + s * 0.52f)
                path.lineTo(cx - s * 0.2f, cy)
                path.lineTo(cx + s * 0.18f, cy + s * 0.38f)
                path.lineTo(cx + s * 0.48f, cy + s * 0.08f)
                path.lineTo(cx + s * 0.75f, cy + s * 0.52f)
                c.drawPath(path, p)
            }
            UiIcon.CROP -> {
                c.drawLine(cx - s * 0.48f, cy - s * 0.85f, cx - s * 0.48f, cy + s * 0.48f, p)
                c.drawLine(cx - s * 0.48f, cy + s * 0.48f, cx + s * 0.85f, cy + s * 0.48f, p)
                c.drawLine(cx - s * 0.85f, cy - s * 0.48f, cx + s * 0.48f, cy - s * 0.48f, p)
                c.drawLine(cx + s * 0.48f, cy - s * 0.48f, cx + s * 0.48f, cy + s * 0.85f, p)
            }
        }
    }
}

class EditorActivity : AppCompatActivity() {
    private lateinit var canvasView: ProOneCanvasView
    private lateinit var overlayCropBtn: VectorIconView
    private lateinit var highBtn: VectorIconView
    private lateinit var tapeBtn: VectorIconView
    private lateinit var imgBtn: VectorIconView
    private lateinit var lockBtn: VectorIconView
    private lateinit var starBtn: VectorIconView
    private lateinit var counterText: TextView
    private lateinit var dot1: View
    private lateinit var dot2: View
    private lateinit var dot3: View

    private val prefs by lazy { getSharedPreferences("onefast_editor_prefs", MODE_PRIVATE) }
    private val holdHandler = Handler(Looper.getMainLooper())
    private var sourcePath: String = ""
    private val starDir by lazy {
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Starred").apply { mkdirs() }
    }

    private val quickColors = IntArray(3)
    private var activeQuickIdx = 0
    private val penSizes = floatArrayOf(8f, 4f, 6f)
    private var highColor = Color.parseColor("#FFEB3B")
    private var highSize = 24f
    private var tapeColor = Color.parseColor("#F5EEDC")
    private var tapeSize = 42f

    private val colorBoxes = intArrayOf(
        Color.parseColor("#7F1D1D"), Color.parseColor("#DC2626"), Color.parseColor("#EF4444"), Color.parseColor("#F87171"), Color.parseColor("#FCA5A5"), Color.parseColor("#FF3B30"), Color.parseColor("#FF6B6B"),
        Color.parseColor("#7C2D12"), Color.parseColor("#EA580C"), Color.parseColor("#F97316"), Color.parseColor("#FB923C"), Color.parseColor("#F59E0B"), Color.parseColor("#FACC15"), Color.parseColor("#FFEB3B"),
        Color.parseColor("#14532D"), Color.parseColor("#16A34A"), Color.parseColor("#22C55E"), Color.parseColor("#4ADE80"), Color.parseColor("#84CC16"), Color.parseColor("#10B981"), Color.parseColor("#2DD4BF"),
        Color.parseColor("#164E63"), Color.parseColor("#0891B2"), Color.parseColor("#06B6D4"), Color.parseColor("#38BDF8"), Color.parseColor("#2563EB"), Color.parseColor("#3B82F6"), Color.parseColor("#6366F1"),
        Color.parseColor("#4C1D95"), Color.parseColor("#7C3AED"), Color.parseColor("#A855F7"), Color.parseColor("#EC4899"), Color.WHITE, Color.parseColor("#94A3B8"), Color.parseColor("#0F172A")
    )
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
        return contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadPrefs()

        val uri: Uri = if (intent.action == Intent.ACTION_SEND) {
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: return finish()
        } else {
            val uriStr = intent.getStringExtra("image_uri") ?: return finish()
            sourcePath = intent.getStringExtra("image_path") ?: ""
            Uri.parse(uriStr)
        }

        val bitmap = decodeFastScaled(uri, 2048)?.copy(Bitmap.Config.ARGB_8888, true) ?: return finish()

        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#090D16")) }

        canvasView = ProOneCanvasView(
            this,
            bitmap,
            onOverlayState = { hasImageOverlay, isCropMode ->
                overlayCropBtn.visibility = if (hasImageOverlay) View.VISIBLE else View.GONE
                overlayCropBtn.background = makePillBg(if (isCropMode) "#F5B82E" else "#33FFFFFF", 24f)
                overlayCropBtn.setIcon(UiIcon.CROP, if (isCropMode) Color.BLACK else Color.WHITE)
            },
            onSwipe = { dir ->
                val list = MediaSession.items
                val nextIdx = MediaSession.currentIndex + dir
                if (list.isNotEmpty() && nextIdx in list.indices) {
                    MediaSession.currentIndex = nextIdx
                    val nextItem = list[nextIdx]
                    startActivity(Intent(this, EditorActivity::class.java).apply {
                        putExtra("image_uri", nextItem.uri.toString())
                        putExtra("image_path", nextItem.path)
                        addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    })
                    if (dir > 0) overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                    else overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
                    finish()
                    if (dir > 0) overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                    else overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
                }
            }
        )
        canvasView.setPenColor(quickColors[activeQuickIdx])
        canvasView.setPenSize(penSizes[activeQuickIdx])
        canvasView.setHighConfig(highColor, highSize)
        canvasView.setTapeConfig(tapeColor, tapeSize)

        root.addView(canvasView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Top Bar with pure Vector Icons + status bar safe padding
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 12, 16, 12)
        }
        topBar.addView(makeTopIconBtn(UiIcon.CLOSE, "#CC1E293B", Color.WHITE) { finish() })

        val total = MediaSession.items.size
        val cur = if (total > 0) (MediaSession.currentIndex + 1).coerceIn(1, total) else 1
        counterText = TextView(this).apply {
            text = if (total > 0) "$cur / $total" else ""
            textSize = 13f; setTextColor(Color.WHITE); setPadding(14, 0, 10, 0)
        }
        topBar.addView(counterText)
        topBar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        starBtn = makeTopIconBtn(
            if (isStarred()) UiIcon.STAR_FILLED else UiIcon.STAR_OUTLINE,
            "#CC1E293B",
            if (isStarred()) Color.parseColor("#FACC15") else Color.WHITE
        ) { toggleStar() }
        topBar.addView(starBtn)
        topBar.addView(View(this), LinearLayout.LayoutParams(6, 1))
        topBar.addView(makeTopIconBtn(UiIcon.FOLDER, "#CC1E293B", Color.WHITE) { showMoveCopyDialog() })
        topBar.addView(View(this), LinearLayout.LayoutParams(6, 1))
        topBar.addView(makeTopIconBtn(UiIcon.UNDO, "#CC1E293B", Color.WHITE) { canvasView.undo() })
        topBar.addView(View(this), LinearLayout.LayoutParams(6, 1))
        topBar.addView(makeTopIconBtn(UiIcon.REDO, "#CC1E293B", Color.WHITE) { canvasView.redo() })
        topBar.addView(View(this), LinearLayout.LayoutParams(6, 1))
        // Separate Clear All Drawings Vector Icon
        topBar.addView(makeTopIconBtn(UiIcon.CLEAR_ALL, "#CCF59E0B", Color.WHITE) {
            canvasView.clearAll()
            Toast.makeText(this, "Drawings cleared", Toast.LENGTH_SHORT).show()
        })

        topBar.addView(View(this), LinearLayout.LayoutParams(8, 1))
        topBar.addView(TextView(this).apply {
            text = "Save"; textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = makePillBg("#10B981", 44f); setPadding(26, 14, 26, 14)
            setOnClickListener { saveAndMoveOldToBin() }
        })
        root.addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // Bottom Dock with pure Vector Icons
        val bottomDock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(8, 0, 8, 26)
        }
        val toolBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#E60F172A"), Color.parseColor("#E61E293B"))
            ).apply { cornerRadius = 56f; setStroke(2, Color.parseColor("#33FFFFFF")) }
            setPadding(14, 10, 14, 10)
        }

        // 1. Lock Vector Icon
        lockBtn = VectorIconView(this, UiIcon.LOCK, Color.parseColor("#F5B82E")).apply {
            layoutParams = LinearLayout.LayoutParams(74, 74)
            setOnClickListener {
                val unlock = (icon == UiIcon.LOCK)
                setIcon(if (unlock) UiIcon.UNLOCK else UiIcon.LOCK, if (unlock) Color.parseColor("#22C55E") else Color.parseColor("#F5B82E"))
                canvasView.setMode(if (unlock) ProOneCanvasView.Mode.PEN else ProOneCanvasView.Mode.VIEW)
                updateToolHighlights()
            }
        }
        toolBar.addView(lockBtn)

        // 2. 3 Quick Color Dots
        dot1 = makeColorDot(0)
        dot2 = makeColorDot(1)
        dot3 = makeColorDot(2)
        toolBar.addView(dot1); toolBar.addView(dot2); toolBar.addView(dot3)

        // 3. Highlighter Vector Icon
        highBtn = makeHoldVectorBtn(UiIcon.HIGHLIGHTER, highColor, 200L,
            onTap = { unlockIfNeeded(); canvasView.setMode(ProOneCanvasView.Mode.HIGHLIGHTER); updateToolHighlights() },
            onHold = { showUnifiedPicker("Highlighter Color & Size", highColor, highSize.toInt(), 10, 70) { c, s ->
                highColor = c; highSize = s.toFloat()
                savePrefs(); highBtn.setIcon(UiIcon.HIGHLIGHTER, highColor)
                canvasView.setHighConfig(highColor, highSize)
            }}
        )
        toolBar.addView(highBtn)

        // 4. Tape Vector Icon (300ms hold = Soft Tape Eraser)
        tapeBtn = makeHoldVectorBtn(UiIcon.TAPE, tapeColor, 300L,
            onTap = { unlockIfNeeded(); canvasView.setMode(ProOneCanvasView.Mode.TAPE); updateToolHighlights() },
            onHold = {
                unlockIfNeeded()
                canvasView.setMode(ProOneCanvasView.Mode.TAPE_ERASER)
                updateToolHighlights()
                Toast.makeText(this, "Soft Tape Eraser ON", Toast.LENGTH_SHORT).show()
            }
        )
        toolBar.addView(tapeBtn)

        // 5. Eraser Vector Icon (250ms hold = Tape Color & Size Picker)
        toolBar.addView(makeHoldVectorBtn(UiIcon.ERASER, Color.WHITE, 250L,
            onTap = { unlockIfNeeded(); canvasView.setMode(ProOneCanvasView.Mode.ERASER); updateToolHighlights() },
            onHold = { showUnifiedPicker("Tape Color & Size", tapeColor, tapeSize.toInt(), 18, 90) { c, s ->
                tapeColor = c; tapeSize = s.toFloat()
                savePrefs(); tapeBtn.setIcon(UiIcon.TAPE, tapeColor)
                canvasView.setTapeConfig(tapeColor, tapeSize)
            }}
        ))

        // 6. Text Vector Icon
        toolBar.addView(makeHoldVectorBtn(UiIcon.TEXT_T, Color.WHITE, 250L, { unlockIfNeeded(); showTextDialog() }, {}))

        // 7. Image Overlay Vector Icon (300ms hold = Toggle Crop Mode)
        imgBtn = makeHoldVectorBtn(UiIcon.IMAGE, Color.WHITE, 300L,
            onTap = { unlockIfNeeded(); pickImage.launch("image/*") },
            onHold = {
                unlockIfNeeded()
                canvasView.toggleOverlayCropMode()
                Toast.makeText(this, "Crop Mode toggled", Toast.LENGTH_SHORT).show()
            }
        )
        toolBar.addView(imgBtn)

        // 8. Crop Vector Icon
        overlayCropBtn = VectorIconView(this, UiIcon.CROP, Color.WHITE).apply {
            layoutParams = LinearLayout.LayoutParams(72, 72)
            visibility = View.GONE
            background = makePillBg("#33FFFFFF", 24f)
            setOnClickListener { canvasView.toggleOverlayCropMode() }
        }
        toolBar.addView(overlayCropBtn)

        bottomDock.addView(toolBar)
        root.addView(bottomDock, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        // Serious Delete Photo button isolated at bottom-right with safe space
        val delFloat = makeTopIconBtn(UiIcon.DELETE_TRASH, "#E6EF4444", Color.WHITE) {
            deletePhotoToBin()
        }.apply {
            layoutParams = FrameLayout.LayoutParams(84, 84, Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, 18, 28)
            }
            background = makePillBg("#E6EF4444", 42f)
        }
        root.addView(delFloat)
        setContentView(root)
    }

    private fun makeTopIconBtn(icon: UiIcon, bg: String, tint: Int, onClick: () -> Unit): VectorIconView {
        return VectorIconView(this, icon, tint).apply {
            layoutParams = LinearLayout.LayoutParams(92, 92)
            background = makePillBg(bg, 46f)
            setOnClickListener { onClick() }
        }
    }

    private fun makeHoldVectorBtn(icon: UiIcon, tint: Int, delayMs: Long, onTap: () -> Unit, onHold: () -> Unit): VectorIconView {
        return VectorIconView(this, icon, tint).apply {
            layoutParams = LinearLayout.LayoutParams(74, 74)
            var held = false
            val r = Runnable { held = true; onHold() }
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { held = false; holdHandler.postDelayed(r, delayMs); true }
                    MotionEvent.ACTION_UP -> { holdHandler.removeCallbacks(r); if (!held) onTap(); true }
                    MotionEvent.ACTION_CANCEL -> { holdHandler.removeCallbacks(r); true }
                    else -> false
                }
            }
        }
    }

    private fun isStarred(): Boolean {
        if (sourcePath.isEmpty()) return false
        return File(starDir, File(sourcePath).name).exists()
    }

    private fun toggleStar() {
        if (sourcePath.isEmpty()) return
        val orig = File(sourcePath)
        if (!orig.exists()) return
        val target = File(starDir, orig.name)
        if (target.exists()) {
            target.delete(); starBtn.setIcon(UiIcon.STAR_OUTLINE, Color.WHITE)
            MediaScannerConnection.scanFile(this, arrayOf(target.absolutePath), null, null)
            Toast.makeText(this, "Removed from Starred", Toast.LENGTH_SHORT).show()
        } else {
            orig.copyTo(target, overwrite = true); starBtn.setIcon(UiIcon.STAR_FILLED, Color.parseColor("#FACC15"))
            MediaScannerConnection.scanFile(this, arrayOf(target.absolutePath), arrayOf("image/jpeg"), null)
            Toast.makeText(this, "Added to Starred", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showMoveCopyDialog() {
        if (sourcePath.isEmpty()) return
        val orig = File(sourcePath)
        if (!orig.exists()) return
        val albums = MediaSession.allAlbums.ifEmpty { MediaSession.items.map { it.folder }.distinct().sorted() }.toTypedArray()
        if (albums.isEmpty()) return
        val lv = ListView(this).apply {
            adapter = object : ArrayAdapter<String>(this@EditorActivity, android.R.layout.simple_list_item_1, albums) {
                override fun getView(pos: Int, cv: View?, p: ViewGroup): View {
                    return (super.getView(pos, cv, p) as TextView).apply { textSize = 13f; setPadding(32, 16, 32, 16) }
                }
            }
        }
        val dlg = AlertDialog.Builder(this).setTitle("Choose Album").setView(lv).create()
        lv.setOnItemClickListener { _, _, idx, _ ->
            dlg.dismiss()
            val folderName = albums[idx]
            AlertDialog.Builder(this)
                .setTitle(folderName)
                .setPositiveButton("Move") { _, _ -> moveOrCopy(orig, folderName, move = true) }
                .setNeutralButton("Copy") { _, _ -> moveOrCopy(orig, folderName, move = false) }
                .setNegativeButton("Cancel", null)
                .show()
        }
        dlg.show()
    }

    private fun moveOrCopy(orig: File, folderName: String, move: Boolean) {
        val destDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), folderName).apply { mkdirs() }
        val destFile = File(destDir, orig.name)
        orig.copyTo(destFile, overwrite = true)
        if (move && orig.absolutePath != destFile.absolutePath) {
            orig.delete(); sourcePath = destFile.absolutePath
            MediaScannerConnection.scanFile(this, arrayOf(orig.absolutePath), null, null)
        }
        MediaScannerConnection.scanFile(this, arrayOf(destFile.absolutePath), arrayOf("image/jpeg"), null)
        Toast.makeText(this, if (move) "Moved to $folderName" else "Copied to $folderName", Toast.LENGTH_SHORT).show()
    }

    private fun unlockIfNeeded() {
        if (lockBtn.icon == UiIcon.LOCK) { lockBtn.setIcon(UiIcon.UNLOCK, Color.parseColor("#22C55E")) }
    }

    private fun updateToolHighlights() {
        val m = canvasView.currentMode()
        tapeBtn.background = if (m == ProOneCanvasView.Mode.TAPE_ERASER) makePillBg("#66EF4444", 18f) else null
        imgBtn.background = if (m == ProOneCanvasView.Mode.IMAGE_ERASER) makePillBg("#66EF4444", 18f) else null
    }

    private fun loadPrefs() {
        quickColors[0] = prefs.getInt("pen_c0", Color.parseColor("#FF3B30"))
        quickColors[1] = prefs.getInt("pen_c1", Color.parseColor("#111827"))
        quickColors[2] = prefs.getInt("pen_c2", Color.parseColor("#2563EB"))
        activeQuickIdx = prefs.getInt("pen_idx", 0).coerceIn(0, 2)
        penSizes[0] = prefs.getFloat("pen_s0", prefs.getFloat("pen_size", 8f))
        penSizes[1] = prefs.getFloat("pen_s1", prefs.getFloat("pen_size", 4f))
        penSizes[2] = prefs.getFloat("pen_s2", prefs.getFloat("pen_size", 6f))
        highColor = prefs.getInt("high_color", Color.parseColor("#FFEB3B"))
        highSize = prefs.getFloat("high_size", 24f)
        tapeColor = prefs.getInt("tape_color", Color.parseColor("#F5EEDC"))
        tapeSize = prefs.getFloat("tape_size", 42f)
    }

    private fun savePrefs() {
        prefs.edit()
            .putInt("pen_c0", quickColors[0]).putInt("pen_c1", quickColors[1]).putInt("pen_c2", quickColors[2])
            .putInt("pen_idx", activeQuickIdx).putFloat("pen_s0", penSizes[0]).putFloat("pen_s1", penSizes[1]).putFloat("pen_s2", penSizes[2])
            .putInt("high_color", highColor).putFloat("high_size", highSize)
            .putInt("tape_color", tapeColor).putFloat("tape_size", tapeSize)
            .apply()
    }

    private fun makeColorDot(idx: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(52, 52).apply { setMargins(6, 6, 8, 6) }
        background = dotBg(quickColors[idx], idx == activeQuickIdx)
        var held = false
        val r = Runnable {
            held = true; activeQuickIdx = idx; refreshDots(); savePrefs()
            showUnifiedPicker("Pen ${idx + 1} Color & Size", quickColors[idx], penSizes[idx].toInt(), 1, 28) { c, s ->
                quickColors[idx] = c; penSizes[idx] = s.toFloat()
                savePrefs(); refreshDots()
                canvasView.setPenColor(c); canvasView.setPenSize(penSizes[activeQuickIdx])
            }
        }
        setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { held = false; holdHandler.postDelayed(r, 200L); true }
                MotionEvent.ACTION_UP -> {
                    holdHandler.removeCallbacks(r)
                    if (!held) {
                        unlockIfNeeded(); activeQuickIdx = idx; refreshDots(); savePrefs()
                        canvasView.setPenColor(quickColors[idx]); canvasView.setPenSize(penSizes[idx]); canvasView.setMode(ProOneCanvasView.Mode.PEN); updateToolHighlights()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> { holdHandler.removeCallbacks(r); true }
                else -> false
            }
        }
    }

    private fun dotBg(color: Int, selected: Boolean) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(color)
        setStroke(if (selected) 5 else 2, if (selected) Color.WHITE else Color.parseColor("#66FFFFFF"))
    }

    private fun refreshDots() {
        dot1.background = dotBg(quickColors[0], activeQuickIdx == 0)
        dot2.background = dotBg(quickColors[1], activeQuickIdx == 1)
        dot3.background = dotBg(quickColors[2], activeQuickIdx == 2)
    }

    private fun showUnifiedPicker(title: String, initialColor: Int, initialSize: Int, minSize: Int, maxSize: Int, onApply: (Int, Int) -> Unit) {
        var chosenColor = initialColor; var chosenSize = initialSize
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 12, 20, 16) }
        val grid = GridLayout(this).apply { columnCount = 7 }
        colorBoxes.forEach { col ->
            grid.addView(View(this).apply {
                layoutParams = GridLayout.LayoutParams().apply { width = 90; height = 90; setMargins(2, 2, 2, 2) }
                setBackgroundColor(col)
                setOnClickListener { chosenColor = col; onApply(chosenColor, chosenSize) }
            })
        }
        wrap.addView(grid)
        val sizeLabel = TextView(this).apply { text = "Size: $chosenSize"; setTextColor(Color.WHITE); setPadding(8, 20, 8, 4) }
        val seek = SeekBar(this).apply {
            max = maxSize - minSize; progress = (chosenSize - minSize).coerceIn(0, maxSize - minSize)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    chosenSize = minSize + p; sizeLabel.text = "Size: $chosenSize"; onApply(chosenColor, chosenSize)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        wrap.addView(sizeLabel); wrap.addView(seek)
        AlertDialog.Builder(this).setTitle(title).setView(wrap).setPositiveButton("Done", null).show()
    }

    private fun makePillBg(hex: String, r: Float) = GradientDrawable().apply {
        setColor(Color.parseColor(hex)); cornerRadius = r; setStroke(1, Color.parseColor("#33FFFFFF"))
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
                if (t.isNotEmpty()) canvasView.addOverlayText(t, quickColors[activeQuickIdx], isTextBold, isTextFill)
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
            } else {
                val outDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "OneFastGallery").apply { mkdirs() }
                val outFile = File(outDir, "Edit_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { edited.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                MediaScannerConnection.scanFile(this, arrayOf(outFile.absolutePath), arrayOf("image/jpeg"), null)
            }
        }.start()
        lockBtn.setIcon(UiIcon.LOCK, Color.parseColor("#F5B82E"))
        canvasView.setMode(ProOneCanvasView.Mode.VIEW)
        updateToolHighlights()
        Toast.makeText(this, "Saved!", Toast.LENGTH_SHORT).show()
    }

    private fun deletePhotoToBin() {
        if (sourcePath.isEmpty()) {
            Toast.makeText(this, "Shared image cannot be deleted", Toast.LENGTH_SHORT).show()
            return
        }
        val orig = File(sourcePath)
        if (!orig.exists()) { finish(); return }
        val binDir = File(Environment.getExternalStorageDirectory(), "OneFastGallery/.Bin").apply { mkdirs() }
        orig.copyTo(File(binDir, "${System.currentTimeMillis()}_${orig.name}"), overwrite = true)
        orig.delete()
        MediaScannerConnection.scanFile(this, arrayOf(orig.absolutePath), null, null)
        Toast.makeText(this, "Photo moved to Bin", Toast.LENGTH_SHORT).show()

        val list = MediaSession.items.filter { it.path != sourcePath }
        MediaSession.items = list
        if (list.isNotEmpty()) {
            val nextIdx = MediaSession.currentIndex.coerceIn(0, list.lastIndex)
            MediaSession.currentIndex = nextIdx
            val nextItem = list[nextIdx]
            startActivity(Intent(this, EditorActivity::class.java).apply {
                putExtra("image_uri", nextItem.uri.toString())
                putExtra("image_path", nextItem.path)
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            })
            overridePendingTransition(0, 0)
        }
        finish()
        overridePendingTransition(0, 0)
    }
}

class ProOneCanvasView(
    context: Context,
    private var baseBitmap: Bitmap,
    private val onOverlayState: (hasImage: Boolean, isCropMode: Boolean) -> Unit,
    private val onSwipe: (dir: Int) -> Unit = {}
) : View(context) {
    enum class Mode { VIEW, PEN, HIGHLIGHTER, TAPE, ERASER, TAPE_ERASER, IMAGE_ERASER, OVERLAY }
    private var mode = Mode.VIEW
    fun currentMode() = mode
    private var overlayCropMode = false

    private var viewScale = 1f; private var panX = 0f; private var panY = 0f
    private var isMultiTouch = false; private var lastFocusX = 0f; private var lastFocusY = 0f
    private var swipeDownX = 0f; private var swipeDownY = 0f

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val oldScale = viewScale
            val newScale = (viewScale * detector.scaleFactor).coerceIn(1f, 6f)
            val ratio = newScale / oldScale
            val cx = width / 2f; val cy = height / 2f
            panX = (panX - (detector.focusX - cx)) * ratio + (detector.focusX - cx)
            panY = (panY - (detector.focusY - cy)) * ratio + (detector.focusY - cy)
            viewScale = newScale
            clampPan()
            invalidate()
            return true
        }
    })

    private fun clampPan() {
        if (viewScale <= 1.02f) { panX = 0f; panY = 0f; return }
        val (fit, _, _) = baseFit()
        val drawnW = baseBitmap.width * fit * viewScale
        val drawnH = baseBitmap.height * fit * viewScale
        val maxX = max(0f, (drawnW - width) / 2f)
        val maxY = max(0f, (drawnH - height) / 2f)
        panX = panX.coerceIn(-maxX, maxX)
        panY = panY.coerceIn(-maxY, maxY)
    }

    private val workLayer = Bitmap.createBitmap(baseBitmap.width, baseBitmap.height, Bitmap.Config.ARGB_8888)
    private val workCanvas = Canvas(workLayer)

    private val undoStack = ArrayDeque<Bitmap>()
    private val redoStack = ArrayDeque<Bitmap>()

    private fun pushSnapshot() {
        redoStack.clear()
        if (undoStack.size >= 12) undoStack.removeFirst()
        undoStack.addLast(workLayer.copy(Bitmap.Config.ARGB_8888, false))
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            redoStack.addLast(workLayer.copy(Bitmap.Config.ARGB_8888, false))
            workCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            workCanvas.drawBitmap(undoStack.removeLast(), 0f, 0f, null)
            invalidate()
        } else if (overlays.isNotEmpty()) {
            overlays.removeAt(overlays.lastIndex); selectedOverlay = null; onOverlayState(false, false); invalidate()
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            undoStack.addLast(workLayer.copy(Bitmap.Config.ARGB_8888, false))
            workCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            workCanvas.drawBitmap(redoStack.removeLast(), 0f, 0f, null)
            invalidate()
        }
    }

    private var penColor = Color.parseColor("#FF3B30")
    private var penSize = 8f
    private var highColor = Color.parseColor("#FFEB3B")
    private var highSize = 24f
    private var tapeColor = Color.parseColor("#F5EEDC")
    private var tapeSize = 42f

    private var activePath: Path? = null
    private var smoothX = 0f; private var smoothY = 0f
    private var lastX = 0f; private var lastY = 0f
    private var lastNibW = 4f

    private val bitmapFilterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val highPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val tapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT; strokeJoin = Paint.Join.BEVEL }

    private val softErasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }

    private fun stampSoftEraser(target: Canvas, cx: Float, cy: Float, radius: Float) {
        val r = max(8f, radius)
        softErasePaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(Color.argb(255, 0, 0, 0), Color.argb(140, 0, 0, 0), Color.argb(0, 0, 0, 0)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        target.drawCircle(cx, cy, r, softErasePaint)
    }

    private fun stampSoftEraserLine(target: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, radius: Float) {
        val dist = hypot(x2 - x1, y2 - y1)
        val step = max(3f, radius * 0.25f)
        val steps = max(1, (dist / step).toInt())
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            stampSoftEraser(target, x1 + (x2 - x1) * t, y1 + (y2 - y1) * t, radius)
        }
    }

    data class OverlayItem(
        var bmp: Bitmap?, var rect: RectF, var src: RectF,
        var text: String? = null, var textColor: Int = Color.RED, var isBold: Boolean = true, var isFill: Boolean = false
    )
    private val overlays = mutableListOf<OverlayItem>()
    private var selectedOverlay: OverlayItem? = null
    private enum class Handle { NONE, MOVE, RESIZE, LEFT, RIGHT, TOP, BOTTOM }
    private var activeHandle = Handle.NONE

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8"); style = Paint.Style.STROKE; strokeWidth = 4f }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val tickBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#10B981"); style = Paint.Style.FILL }
    private val tickTxtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    fun setMode(m: Mode) {
        mode = m
        if (m != Mode.OVERLAY && m != Mode.IMAGE_ERASER) { selectedOverlay = null; overlayCropMode = false; onOverlayState(false, false) }
        invalidate()
    }
    fun setPenColor(c: Int) { penColor = c }
    fun setPenSize(s: Float) { penSize = s }
    fun setHighConfig(c: Int, s: Float) { highColor = c; highSize = s }
    fun setTapeConfig(c: Int, s: Float) { tapeColor = c; tapeSize = s }
    fun toggleOverlayCropMode() {
        val sel = selectedOverlay ?: return
        if (sel.bmp == null) return
        overlayCropMode = !overlayCropMode
        onOverlayState(true, overlayCropMode)
        invalidate()
    }

    fun clearAll() {
        pushSnapshot()
        workCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        overlays.clear(); selectedOverlay = null; overlayCropMode = false
        onOverlayState(false, false); invalidate()
    }

    fun addOverlayBitmap(bmp: Bitmap) {
        val mut = bmp.copy(Bitmap.Config.ARGB_8888, true)
        val aspect = mut.width.toFloat() / max(1, mut.height)
        val w = baseBitmap.width * 0.5f; val h = w / aspect
        val cx = baseBitmap.width / 2f; val cy = baseBitmap.height / 2f
        val item = OverlayItem(mut, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), RectF(0f, 0f, mut.width.toFloat(), mut.height.toFloat()))
        overlays.add(item); selectedOverlay = item; mode = Mode.OVERLAY; overlayCropMode = true
        onOverlayState(true, true); invalidate()
    }

    fun addOverlayText(text: String, color: Int, bold: Boolean, fill: Boolean) {
        val w = baseBitmap.width * 0.55f; val h = 160f
        val cx = baseBitmap.width / 2f; val cy = baseBitmap.height / 2f
        val item = OverlayItem(null, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), RectF(), text, color, bold, fill)
        overlays.add(item); selectedOverlay = item; mode = Mode.OVERLAY; overlayCropMode = false
        onOverlayState(false, false); invalidate()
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

    private fun drawWrappedText(canvas: Canvas, ov: OverlayItem) {
        val txt = ov.text ?: return
        val w = max(60, ov.rect.width().toInt())
        if (ov.isFill) canvas.drawRoundRect(ov.rect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ov.textColor })
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (ov.isFill) (if (ov.textColor == Color.WHITE) Color.BLACK else Color.WHITE) else ov.textColor
            textSize = (ov.rect.height() * 0.42f).coerceIn(28f, 90f)
            typeface = if (ov.isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val layout = StaticLayout.Builder.obtain(txt, 0, txt.length, tp, max(40, w - 24)).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        canvas.save()
        canvas.translate(ov.rect.left + 12f, ov.rect.top + max(0f, (ov.rect.height() - layout.height) / 2f))
        layout.draw(canvas); canvas.restore()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val (fit, dx, dy) = baseFit()
        canvas.save()
        canvas.translate(width / 2f + panX, height / 2f + panY)
        canvas.scale(viewScale, viewScale)
        canvas.translate(-width / 2f + dx, -height / 2f + dy)
        canvas.scale(fit, fit)

        canvas.drawBitmap(baseBitmap, 0f, 0f, bitmapFilterPaint)
        canvas.drawBitmap(workLayer, 0f, 0f, bitmapFilterPaint)

        activePath?.let { p ->
            when (mode) {
                Mode.HIGHLIGHTER -> { highPaint.color = highColor; highPaint.alpha = 110; highPaint.strokeWidth = highSize; canvas.drawPath(p, highPaint) }
                Mode.TAPE -> { tapePaint.color = tapeColor; tapePaint.strokeWidth = tapeSize; canvas.drawPath(p, tapePaint) }
                else -> {}
            }
        }

        overlays.forEach { ov ->
            if (ov.bmp != null) {
                val srcInt = Rect(ov.src.left.toInt(), ov.src.top.toInt(), ov.src.right.toInt(), ov.src.bottom.toInt())
                canvas.drawBitmap(ov.bmp!!, srcInt, ov.rect, bitmapFilterPaint)
            } else drawWrappedText(canvas, ov)

            if (ov === selectedOverlay && mode != Mode.IMAGE_ERASER) {
                boxPaint.color = if (overlayCropMode) Color.parseColor("#F5B82E") else Color.parseColor("#38BDF8")
                canvas.drawRect(ov.rect, boxPaint)
                if (overlayCropMode) {
                    val u2 = 1f / (fit * viewScale)
                    val len = 46f * u2
                    val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        style = Paint.Style.STROKE
                        strokeWidth = 9f * u2
                        strokeCap = Paint.Cap.SQUARE
                    }
                    // Top-Left L
                    canvas.drawLine(ov.rect.left, ov.rect.top, ov.rect.left + len, ov.rect.top, cornerPaint)
                    canvas.drawLine(ov.rect.left, ov.rect.top, ov.rect.left, ov.rect.top + len, cornerPaint)
                    // Top-Right L
                    canvas.drawLine(ov.rect.right, ov.rect.top, ov.rect.right - len, ov.rect.top, cornerPaint)
                    canvas.drawLine(ov.rect.right, ov.rect.top, ov.rect.right, ov.rect.top + len, cornerPaint)
                    // Bottom-Left L
                    canvas.drawLine(ov.rect.left, ov.rect.bottom, ov.rect.left + len, ov.rect.bottom, cornerPaint)
                    canvas.drawLine(ov.rect.left, ov.rect.bottom, ov.rect.left, ov.rect.bottom - len, cornerPaint)
                    // Bottom-Right L
                    canvas.drawLine(ov.rect.right, ov.rect.bottom, ov.rect.right - len, ov.rect.bottom, cornerPaint)
                    canvas.drawLine(ov.rect.right, ov.rect.bottom, ov.rect.right, ov.rect.bottom - len, cornerPaint)
                }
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
                canvas.drawCircle(ov.rect.right, ov.rect.top, r, tickBgPaint)
                canvas.drawText("✓", ov.rect.right, ov.rect.top + r * 0.35f, tickTxtPaint.apply { textSize = r * 1.2f })
            }
        }
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        if (event.pointerCount >= 2) {
            isMultiTouch = true; activePath = null
            val fx = (event.getX(0) + event.getX(1)) / 2f; val fy = (event.getY(0) + event.getY(1)) / 2f
            if (event.actionMasked == MotionEvent.ACTION_MOVE && lastFocusX != 0f && lastFocusY != 0f) {
                if (!scaleDetector.isInProgress) {
                    panX += (fx - lastFocusX); panY += (fy - lastFocusY)
                    clampPan(); invalidate()
                }
            }
            lastFocusX = fx; lastFocusY = fy; return true
        }
        if (isMultiTouch) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                isMultiTouch = false; lastFocusX = 0f; lastFocusY = 0f
            }
            return true
        }

        if (mode == Mode.VIEW) {
            if (viewScale <= 1.05f && !isMultiTouch) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { swipeDownX = event.x; swipeDownY = event.y }
                    MotionEvent.ACTION_UP -> {
                        val dx = event.x - swipeDownX; val dy = event.y - swipeDownY
                        if (abs(dx) > 120f && abs(dx) > abs(dy) * 1.4f) onSwipe(if (dx < 0) 1 else -1)
                    }
                }
            }
            return true
        }

        val (x, y) = screenToImage(event.x, event.y)
        val tol = 58f / viewScale

        if (mode == Mode.IMAGE_ERASER) {
            val target = selectedOverlay ?: overlays.lastOrNull { it.bmp != null && it.rect.contains(x, y) }
            if (target?.bmp != null) {
                val bmp = target.bmp!!
                val sx = target.src.width() / max(1f, target.rect.width())
                val sy = target.src.height() / max(1f, target.rect.height())
                val bx = target.src.left + (x - target.rect.left) * sx
                val by = target.src.top + (y - target.rect.top) * sy
                if (event.action == MotionEvent.ACTION_DOWN) {
                    lastX = bx; lastY = by
                    stampSoftEraser(Canvas(bmp), bx, by, max(24f, penSize * 2.5f) * sx); invalidate()
                } else if (event.action == MotionEvent.ACTION_MOVE) {
                    stampSoftEraserLine(Canvas(bmp), lastX, lastY, bx, by, max(24f, penSize * 2.5f) * sx)
                    lastX = bx; lastY = by; invalidate()
                }
            } else {
                val r = max(20f, penSize * 2.5f)
                if (event.action == MotionEvent.ACTION_DOWN) { pushSnapshot(); lastX = x; lastY = y; stampSoftEraser(workCanvas, x, y, r) }
                else if (event.action == MotionEvent.ACTION_MOVE) { stampSoftEraserLine(workCanvas, lastX, lastY, x, y, r); lastX = x; lastY = y }
                invalidate()
            }
            return true
        }

        if (event.action == MotionEvent.ACTION_DOWN) {
            selectedOverlay?.let { sel ->
                if (hypot(x - sel.rect.left, y - sel.rect.top) < tol) {
                    overlays.remove(sel); selectedOverlay = null; overlayCropMode = false
                    onOverlayState(false, false); invalidate(); return true
                }
                if (hypot(x - sel.rect.right, y - sel.rect.top) < tol) {
                    pushSnapshot()
                    if (sel.bmp != null) {
                        val srcInt = Rect(sel.src.left.toInt(), sel.src.top.toInt(), sel.src.right.toInt(), sel.src.bottom.toInt())
                        workCanvas.drawBitmap(sel.bmp!!, srcInt, sel.rect, bitmapFilterPaint)
                    } else drawWrappedText(workCanvas, sel)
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
                    when (activeHandle) {
                        Handle.MOVE -> sel.rect.offset(dx, dy)
                        Handle.RESIZE -> { sel.rect.right = max(sel.rect.left + 80f, x); sel.rect.bottom = max(sel.rect.top + 80f, y) }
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
                MotionEvent.ACTION_DOWN -> { pushSnapshot(); lastX = x; lastY = y; activePath = Path() }
                MotionEvent.ACTION_MOVE -> activePath?.apply { reset(); moveTo(lastX, lastY); lineTo(x, y) }
                MotionEvent.ACTION_UP -> {
                    activePath?.let { tapePaint.color = tapeColor; tapePaint.strokeWidth = tapeSize; workCanvas.drawPath(it, tapePaint) }
                    activePath = null
                }
            }
            invalidate(); return true
        }

        if (mode == Mode.ERASER || mode == Mode.TAPE_ERASER) {
            val r = if (mode == Mode.TAPE_ERASER) max(22f, tapeSize * 0.6f) else max(18f, penSize * 2.2f)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { pushSnapshot(); lastX = x; lastY = y; stampSoftEraser(workCanvas, x, y, r) }
                MotionEvent.ACTION_MOVE -> { stampSoftEraserLine(workCanvas, lastX, lastY, x, y, r); lastX = x; lastY = y }
            }
            invalidate(); return true
        }

        if (mode == Mode.HIGHLIGHTER) {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { pushSnapshot(); smoothX = x; smoothY = y; activePath = Path().apply { moveTo(x, y) } }
                MotionEvent.ACTION_MOVE -> {
                    val nx = smoothX + (x - smoothX) * 0.42f; val ny = smoothY + (y - smoothY) * 0.42f
                    activePath?.quadTo(smoothX, smoothY, (smoothX + nx) / 2f, (smoothY + ny) / 2f)
                    smoothX = nx; smoothY = ny
                }
                MotionEvent.ACTION_UP -> {
                    activePath?.let {
                        it.lineTo(smoothX, smoothY)
                        highPaint.color = highColor; highPaint.alpha = 110; highPaint.strokeWidth = highSize
                        workCanvas.drawPath(it, highPaint)
                    }
                    activePath = null
                }
            }
            invalidate(); return true
        }

        when (event.action) {
            MotionEvent.ACTION_DOWN -> { pushSnapshot(); smoothX = x; smoothY = y; lastNibW = penSize * 0.4f; inkPaint.color = penColor }
            MotionEvent.ACTION_MOVE -> {
                val nx = smoothX + (x - smoothX) * 0.48f; val ny = smoothY + (y - smoothY) * 0.48f
                val dy = ny - smoothY; val dist = max(0.5f, hypot(nx - smoothX, ny - smoothY))
                val downFactor = ((dy / dist) + 1f) * 0.5f
                val minW = max(1.0f, penSize * 0.22f); val maxW = penSize * 1.65f
                val targetW = minW + (maxW - minW) * (downFactor * downFactor)
                val w = lastNibW + (targetW - lastNibW) * 0.35f
                inkPaint.strokeWidth = w
                workCanvas.drawLine(smoothX, smoothY, nx, ny, inkPaint)
                smoothX = nx; smoothY = ny; lastNibW = w
            }
        }
        invalidate(); return true
    }

    fun exportBitmap(): Bitmap {
        val out = baseBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        c.drawBitmap(workLayer, 0f, 0f, bitmapFilterPaint)
        overlays.forEach { ov ->
            if (ov.bmp != null) {
                val srcInt = Rect(ov.src.left.toInt(), ov.src.top.toInt(), ov.src.right.toInt(), ov.src.bottom.toInt())
                c.drawBitmap(ov.bmp!!, srcInt, ov.rect, bitmapFilterPaint)
            } else drawWrappedText(c, ov)
        }
        return out
    }
}