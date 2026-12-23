package com.abhishek.gallery

import android.Manifest
import android.app.AlertDialog
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import kotlinx.coroutines.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

data class MediaItem(val uri: Uri, val name: String, val folder: String, val dateAdded: Long, val dateTaken: Long, val path: String)
sealed class GridRow {
    data class Header(val title: String) : GridRow()
    data class Photo(val item: MediaItem) : GridRow()
}

class MainActivity : AppCompatActivity() {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var recycler: RecyclerView
    private lateinit var titleText: TextView
    private lateinit var adapter: PhotoAdapter
    private lateinit var gridLayoutManager: GridLayoutManager
    private lateinit var scaleDetector: ScaleGestureDetector
    private var photoSpanCount = 4
    private val albumSpanCount = 3
    private var allPhotos = listOf<MediaItem>()
    private var currentTab = 0 // 0=Photos, 1=Albums, 2=Bin
    private var sortMode = 0   // 0=Latest Added, 1=Date Taken, 2=Oldest First
    private var selectedAlbum: String? = null
    private val binDir by lazy { File(Environment.getExternalStorageDirectory(), "OneFastGallery/.Bin").apply { mkdirs() } }
    val starDir by lazy { File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Starred").apply { mkdirs() } }
    private val prefs by lazy { getSharedPreferences("onefast_prefs", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        photoSpanCount = prefs.getInt("photo_span_count", 4).coerceIn(2, 6)
        sortMode = prefs.getInt("sort_mode", 0).coerceIn(0, 2)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0F1A"))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32, 36, 20, 16)
        }
        titleText = TextView(this).apply {
            text = "Photos"
            textSize = 20f
            setTextColor(Color.WHITE)
        }
        val sortBtn = TextView(this).apply {
            text = "⇅"
            textSize = 22f
            setTextColor(Color.WHITE)
            setPadding(24, 8, 24, 8)
            setOnClickListener { showSortDialog() }
        }
        headerRow.addView(titleText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(sortBtn)
        root.addView(headerRow)

        gridLayoutManager = GridLayoutManager(this, photoSpanCount)
        adapter = PhotoAdapter(
            getSpan = { if (currentTab == 1 && selectedAlbum == null) albumSpanCount else photoSpanCount },
            onClick = { item ->
                if (currentTab == 1 && selectedAlbum == null) {
                    selectedAlbum = item.folder
                    refreshView()
                } else {
                    val activeList = when (currentTab) {
                        1 -> if (selectedAlbum != null) allPhotos.filter { it.folder == selectedAlbum } else allPhotos
                        2 -> binDir.listFiles()?.sortedByDescending { it.lastModified() }?.map {
                            MediaItem(Uri.fromFile(it), it.name, "Bin", it.lastModified(), it.lastModified(), it.absolutePath)
                        } ?: emptyList()
                        else -> allPhotos
                    }
                    MediaSession.items = activeList
                    MediaSession.currentIndex = activeList.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
                    startActivity(Intent(this, EditorActivity::class.java).apply {
                        putExtra("image_uri", item.uri.toString())
                        putExtra("image_path", item.path)
                    })
                }
            }
        )
        gridLayoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                val activeSpan = if (currentTab == 1 && selectedAlbum == null) albumSpanCount else photoSpanCount
                return if (adapter.isHeader(position)) activeSpan else 1
            }
        }

        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (currentTab == 1 && selectedAlbum == null) return false
                if (detector.scaleFactor > 1.15f && photoSpanCount > 2) {
                    photoSpanCount--; prefs.edit().putInt("photo_span_count", photoSpanCount).apply()
                    gridLayoutManager.spanCount = photoSpanCount; adapter.notifyDataSetChanged(); return true
                } else if (detector.scaleFactor < 0.85f && photoSpanCount < 6) {
                    photoSpanCount++; prefs.edit().putInt("photo_span_count", photoSpanCount).apply()
                    gridLayoutManager.spanCount = photoSpanCount; adapter.notifyDataSetChanged(); return true
                }
                return false
            }
        })

        recycler = RecyclerView(this).apply {
            layoutManager = gridLayoutManager
            setHasFixedSize(true)
            setItemViewCacheSize(48)
            setOnTouchListener { _, event ->
                if (event.pointerCount >= 2) scaleDetector.onTouchEvent(event)
                false
            }
        }
        recycler.adapter = adapter
        root.addView(recycler, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#111827"))
            setPadding(16, 12, 16, 20)
        }
        listOf("Photos" to 0, "Albums" to 1, "Bin" to 2).forEach { (label, idx) ->
            nav.addView(Button(this).apply {
                text = label
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener {
                    currentTab = idx; selectedAlbum = null; refreshView()
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(nav)
        setContentView(root)
        checkPermsAndLoad()
    }

    private fun showSortDialog() {
        val options = arrayOf("Latest Added (Default)", "Date Taken", "Oldest First")
        AlertDialog.Builder(this)
            .setTitle("Sort Photos")
            .setSingleChoiceItems(options, sortMode) { d, which ->
                sortMode = which
                prefs.edit().putInt("sort_mode", sortMode).apply()
                d.dismiss()
                loadPhotos()
            }.show()
    }

    private fun checkPermsAndLoad() {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(perm), 101)
        } else loadPhotos()

        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: Exception) {}
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        loadPhotos()
    }

    private fun loadPhotos() {
        scope.launch {
            val items = withContext(Dispatchers.IO) {
                val list = mutableListOf<MediaItem>()
                val projection = arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_ADDED,
                    MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.DATA
                )
                val sort = when (sortMode) {
                    1 -> "${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_ADDED} DESC"
                    2 -> "${MediaStore.Images.Media.DATE_ADDED} ASC"
                    else -> "${MediaStore.Images.Media.DATE_ADDED} DESC"
                }
                contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, null, null, sort)?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                    val addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                    val dataCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
                    while (c.moveToNext()) {
                        val id = c.getLong(idCol)
                        val name = c.getString(nameCol) ?: ""
                        val folder = c.getString(bucketCol) ?: "Other"
                        val addedMs = c.getLong(addedCol) * 1000L
                        val takenMs = c.getLong(takenCol).takeIf { it > 0 } ?: addedMs
                        val path = c.getString(dataCol) ?: ""
                        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        list.add(MediaItem(uri, name, folder, addedMs, takenMs, path))
                    }
                }
                list
            }
            allPhotos = items
            refreshView()
        }
    }

    private fun buildDateGroupedRows(items: List<MediaItem>): List<GridRow> {
        val rows = mutableListOf<GridRow>()
        val fmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        val today = fmt.format(Date())
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterday = fmt.format(cal.time)
        var lastHeader = ""
        items.forEach { item ->
            val ts = if (sortMode == 1) item.dateTaken else item.dateAdded
            val rawDate = fmt.format(Date(ts))
            val header = when (rawDate) {
                today -> "Today"
                yesterday -> "Yesterday"
                else -> rawDate
            }
            if (header != lastHeader) {
                rows.add(GridRow.Header(header))
                lastHeader = header
            }
            rows.add(GridRow.Photo(item))
        }
        return rows
    }

    private fun refreshView() {
        when (currentTab) {
            0 -> {
                gridLayoutManager.spanCount = photoSpanCount
                titleText.text = "Photos (${allPhotos.size})"
                adapter.submit(buildDateGroupedRows(allPhotos), showFolder = false)
            }
            1 -> {
                if (selectedAlbum == null) {
                    gridLayoutManager.spanCount = albumSpanCount
                    val albums = allPhotos.distinctBy { it.folder }.map { GridRow.Photo(it) }
                    titleText.text = "Albums (${albums.size})"
                    adapter.submit(albums, showFolder = true)
                } else {
                    gridLayoutManager.spanCount = photoSpanCount
                    val filtered = allPhotos.filter { it.folder == selectedAlbum }
                    titleText.text = "$selectedAlbum (${filtered.size})"
                    adapter.submit(buildDateGroupedRows(filtered), showFolder = false)
                }
            }
            2 -> {
                gridLayoutManager.spanCount = photoSpanCount
                val binFiles = binDir.listFiles()?.sortedByDescending { it.lastModified() }?.map {
                    MediaItem(Uri.fromFile(it), it.name, "Bin", it.lastModified(), it.lastModified(), it.absolutePath)
                } ?: emptyList()
                titleText.text = "Bin (${binFiles.size})"
                adapter.submit(buildDateGroupedRows(binFiles), showFolder = false)
            }
        }
    }

    override fun onBackPressed() {
        if (currentTab == 1 && selectedAlbum != null) { selectedAlbum = null; refreshView() }
        else super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        if (allPhotos.isNotEmpty()) loadPhotos()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    class PhotoAdapter(
        private val getSpan: () -> Int,
        private val onClick: (MediaItem) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var rows = listOf<GridRow>()
        private var showFolder = false

        fun submit(newRows: List<GridRow>, showFolder: Boolean) {
            rows = newRows; this.showFolder = showFolder; notifyDataSetChanged()
        }

        fun isHeader(pos: Int) = rows.getOrNull(pos) is GridRow.Header
        override fun getItemViewType(position: Int) = if (isHeader(position)) 0 else 1

        class HeaderVH(val tv: TextView) : RecyclerView.ViewHolder(tv)
        class PhotoVH(val box: FrameLayout, val img: ImageView, val label: TextView) : RecyclerView.ViewHolder(box)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == 0) {
                val tv = TextView(parent.context).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    setTextColor(Color.parseColor("#CBD5E1")); textSize = 14f; setPadding(24, 28, 24, 10)
                }
                HeaderVH(tv)
            } else {
                val box = FrameLayout(parent.context).apply { setPadding(2, 2, 2, 2) }
                val iv = ImageView(parent.context).apply {
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                val tv = TextView(parent.context).apply {
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
                    setBackgroundColor(Color.parseColor("#99000000")); setTextColor(Color.WHITE); textSize = 11f; setPadding(6, 4, 6, 4); maxLines = 1
                }
                box.addView(iv); box.addView(tv); PhotoVH(box, iv, tv)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows[position]
            if (holder is HeaderVH && row is GridRow.Header) holder.tv.text = row.title
            else if (holder is PhotoVH && row is GridRow.Photo) {
                val size = holder.box.resources.displayMetrics.widthPixels / getSpan()
                holder.box.layoutParams = ViewGroup.LayoutParams(size, size)
                Glide.with(holder.img.context).load(row.item.uri).diskCacheStrategy(DiskCacheStrategy.ALL).thumbnail(0.15f).into(holder.img)
                holder.label.text = row.item.folder
                holder.label.visibility = if (showFolder) View.VISIBLE else View.GONE
                holder.box.setOnClickListener { onClick(row.item) }
            }
        }

        override fun getItemCount() = rows.size
    }
}
