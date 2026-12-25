package com.abhishek.gallery

import android.Manifest
import android.app.AlertDialog
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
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
    private lateinit var multiBar: LinearLayout
    private lateinit var navBar: LinearLayout
    private lateinit var adapter: PhotoAdapter
    private lateinit var gridLayoutManager: GridLayoutManager
    private lateinit var scaleDetector: ScaleGestureDetector
    private var photoSpanCount = 4
    private val albumSpanCount = 3
    private var allPhotos = listOf<MediaItem>()
    private var currentTab = 0 // 0=Photos, 1=Albums, 2=Bin
    private var sortMode = 0   // 0=Latest Added, 1=Date Taken, 2=Oldest First, 3=Month-wise
    private var selectedAlbum: String? = null
    private var multiSelectMode = false
    private val selectedPaths = linkedSetOf<String>()
    private val binDir by lazy { File(Environment.getExternalStorageDirectory(), "OneFastGallery/.Bin").apply { mkdirs() } }
    private val starDir by lazy { File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Starred").apply { mkdirs() } }
    private val prefs by lazy { getSharedPreferences("onefast_prefs", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        photoSpanCount = prefs.getInt("photo_span_count", 4).coerceIn(2, 6)
        sortMode = prefs.getInt("sort_mode", 0).coerceIn(0, 3)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0F1A"))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32, 36, 20, 16)
        }
        titleText = TextView(this).apply { text = "Photos"; textSize = 20f; setTextColor(Color.WHITE) }
        val sortBtn = TextView(this).apply {
            text = "⇅"; textSize = 22f; setTextColor(Color.WHITE); setPadding(24, 8, 24, 8)
            setOnClickListener { showSortDialog() }
        }
        headerRow.addView(titleText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(sortBtn)
        root.addView(headerRow)

        gridLayoutManager = GridLayoutManager(this, photoSpanCount)
        adapter = PhotoAdapter(
            getSpan = { if (currentTab == 1 && selectedAlbum == null) albumSpanCount else photoSpanCount },
            isSelected = { path -> selectedPaths.contains(path) },
            onClick = { item ->
                if (multiSelectMode) {
                    toggleSelect(item.path)
                } else if (currentTab == 1 && selectedAlbum == null) {
                    selectedAlbum = item.folder
                    refreshView()
                } else if (currentTab == 2) {
                    val binList = binDir.listFiles()?.sortedByDescending { it.lastModified() }?.map {
                        MediaItem(Uri.fromFile(it), it.name, "Bin", it.lastModified(), it.lastModified(), it.absolutePath)
                    } ?: listOf(item)
                    MediaSession.items = binList
                    MediaSession.currentIndex = binList.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
                    startActivity(Intent(this, EditorActivity::class.java).apply {
                        putExtra("image_uri", item.uri.toString())
                        putExtra("image_path", item.path)
                    })
                } else {
                    val activeList = if (currentTab == 1 && selectedAlbum != null) allPhotos.filter { it.folder == selectedAlbum } else allPhotos
                    MediaSession.items = activeList
                    MediaSession.currentIndex = activeList.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
                    startActivity(Intent(this, EditorActivity::class.java).apply {
                        putExtra("image_uri", item.uri.toString())
                        putExtra("image_path", item.path)
                    })
                }
            },
            onLongClick = { item ->
                if (currentTab != 1 || selectedAlbum != null) {
                    multiSelectMode = true
                    toggleSelect(item.path)
                    updateBottomBars()
                }
                true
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
                if (event.pointerCount >= 2) {
                    scaleDetector.onTouchEvent(event)
                } else if (multiSelectMode && event.actionMasked == MotionEvent.ACTION_MOVE) {
                    val child = findChildViewUnder(event.x, event.y)
                    if (child != null) {
                        val pos = getChildAdapterPosition(child)
                        val row = this@MainActivity.adapter.getRow(pos)
                        if (row is GridRow.Photo && !selectedPaths.contains(row.item.path)) {
                            selectedPaths.add(row.item.path)
                            this@MainActivity.adapter.notifyItemChanged(pos)
                            titleText.text = "${selectedPaths.size} Selected"
                        }
                    }
                }
                false
            }
        }
        recycler.adapter = adapter
        root.addView(recycler, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        multiBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(8, 12, 8, 20)
            visibility = View.GONE
        }
        listOf(
            "Share" to { shareSelected() },
            "Move" to { batchMoveCopy(move = true) },
            "Copy" to { batchMoveCopy(move = false) },
            "Delete" to { batchDelete() },
            "Cancel" to { exitMultiSelect() }
        ).forEach { (label, act) ->
            multiBar.addView(Button(this).apply {
                text = label; textSize = 11f; setTextColor(Color.WHITE); setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener { act() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(multiBar)

        navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#111827"))
            setPadding(16, 12, 16, 20)
        }
        listOf("Photos" to 0, "Albums" to 1, "Bin" to 2).forEach { (label, idx) ->
            navBar.addView(Button(this).apply {
                text = label; setTextColor(Color.WHITE); setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener { currentTab = idx; selectedAlbum = null; exitMultiSelect(); refreshView() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(navBar)
        setContentView(root)
        checkPermsAndLoad()
    }

    private fun toggleSelect(path: String) {
        if (selectedPaths.contains(path)) selectedPaths.remove(path) else selectedPaths.add(path)
        if (selectedPaths.isEmpty()) exitMultiSelect()
        else { titleText.text = "${selectedPaths.size} Selected"; adapter.notifyDataSetChanged() }
    }

    private fun exitMultiSelect() {
        multiSelectMode = false
        selectedPaths.clear()
        updateBottomBars()
        refreshView()
    }

    private fun updateBottomBars() {
        multiBar.visibility = if (multiSelectMode) View.VISIBLE else View.GONE
        navBar.visibility = if (multiSelectMode) View.GONE else View.VISIBLE
    }

    private fun shareSelected() {
        val uris = ArrayList<Uri>()
        selectedPaths.forEach { p ->
            val item = allPhotos.firstOrNull { it.path == p }
            if (item != null) uris.add(item.uri)
        }
        if (uris.isNotEmpty()) {
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share Images"))
        }
        exitMultiSelect()
    }

    private fun batchMoveCopy(move: Boolean) {
        val albums = MediaSession.allAlbums.toTypedArray()
        if (albums.isEmpty()) return
        val lv = ListView(this).apply {
            adapter = object : ArrayAdapter<String>(this@MainActivity, android.R.layout.simple_list_item_1, albums) {
                override fun getView(pos: Int, cv: View?, p: ViewGroup): View {
                    return (super.getView(pos, cv, p) as TextView).apply { textSize = 13f; setPadding(32, 16, 32, 16) }
                }
            }
        }
        val dlg = AlertDialog.Builder(this).setTitle(if (move) "Move to Album" else "Copy to Album").setView(lv).create()
        lv.setOnItemClickListener { _, _, idx, _ ->
            val folder = albums[idx]
            val destDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), folder).apply { mkdirs() }
            selectedPaths.forEach { p ->
                val src = File(p)
                if (src.exists()) {
                    val dst = File(destDir, src.name)
                    src.copyTo(dst, overwrite = true)
                    if (move && src.absolutePath != dst.absolutePath) {
                        src.delete()
                        MediaScannerConnection.scanFile(this, arrayOf(src.absolutePath), null, null)
                    }
                    MediaScannerConnection.scanFile(this, arrayOf(dst.absolutePath), arrayOf("image/jpeg"), null)
                }
            }
            dlg.dismiss()
            Toast.makeText(this, if (move) "Moved to $folder" else "Copied to $folder", Toast.LENGTH_SHORT).show()
            exitMultiSelect()
            loadPhotos()
        }
        dlg.show()
    }

    private fun batchDelete() {
        selectedPaths.forEach { p ->
            val f = File(p)
            if (f.exists()) {
                if (currentTab == 2) f.delete()
                else {
                    f.copyTo(File(binDir, "${System.currentTimeMillis()}_${f.name}"), overwrite = true)
                    f.delete()
                    MediaScannerConnection.scanFile(this, arrayOf(f.absolutePath), null, null)
                }
            }
        }
        Toast.makeText(this, if (currentTab == 2) "Deleted permanently" else "Moved to Bin", Toast.LENGTH_SHORT).show()
        exitMultiSelect()
        loadPhotos()
    }

    private fun showBinItemDialog(item: MediaItem) {
        val opts = arrayOf("View Photo", "Recover to Pictures/Recovered", "Delete Permanently")
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> {
                        val binList = binDir.listFiles()?.sortedByDescending { it.lastModified() }?.map {
                            MediaItem(Uri.fromFile(it), it.name, "Bin", it.lastModified(), it.lastModified(), it.absolutePath)
                        } ?: listOf(item)
                        MediaSession.items = binList
                        MediaSession.currentIndex = binList.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
                        startActivity(Intent(this, EditorActivity::class.java).apply {
                            putExtra("image_uri", item.uri.toString())
                            putExtra("image_path", item.path)
                        })
                    }
                    1 -> {
                        val f = File(item.path)
                        val destDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Recovered").apply { mkdirs() }
                        val cleanName = f.name.substringAfter("_", f.name)
                        val dst = File(destDir, cleanName)
                        f.copyTo(dst, overwrite = true)
                        f.delete()
                        MediaScannerConnection.scanFile(this, arrayOf(dst.absolutePath), arrayOf("image/jpeg"), null)
                        Toast.makeText(this, "Recovered to Pictures/Recovered", Toast.LENGTH_SHORT).show()
                        refreshView()
                    }
                    2 -> {
                        File(item.path).delete()
                        Toast.makeText(this, "Deleted permanently", Toast.LENGTH_SHORT).show()
                        refreshView()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSortDialog() {
        val options = arrayOf("Latest Added (Default)", "Date Taken", "Oldest First", "Month-wise")
        AlertDialog.Builder(this)
            .setTitle("Sort Photos")
            .setSingleChoiceItems(options, sortMode) { d, which ->
                sortMode = which; prefs.edit().putInt("sort_mode", sortMode).apply(); d.dismiss(); loadPhotos()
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
                    MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED,
                    MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATA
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
            MediaSession.allAlbums = items.map { it.folder }.distinct().sorted()
            refreshView()
        }
    }

    private fun buildGroupedRows(items: List<MediaItem>): List<GridRow> {
        val rows = mutableListOf<GridRow>()
        val fmt = if (sortMode == 3) SimpleDateFormat("MMMM yyyy", Locale.getDefault())
                  else SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        val today = fmt.format(Date())
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterday = fmt.format(cal.time)
        var lastHeader = ""
        items.forEach { item ->
            val ts = if (sortMode == 1) item.dateTaken else item.dateAdded
            val raw = fmt.format(Date(ts))
            val header = if (sortMode == 3) raw else when (raw) { today -> "Today"; yesterday -> "Yesterday"; else -> raw }
            if (header != lastHeader) { rows.add(GridRow.Header(header)); lastHeader = header }
            rows.add(GridRow.Photo(item))
        }
        return rows
    }

    private fun refreshView() {
        when (currentTab) {
            0 -> {
                gridLayoutManager.spanCount = photoSpanCount
                titleText.text = "Photos (${allPhotos.size})"
                adapter.submit(buildGroupedRows(allPhotos), showFolder = false)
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
                    adapter.submit(buildGroupedRows(filtered), showFolder = false)
                }
            }
            2 -> {
                gridLayoutManager.spanCount = photoSpanCount
                val binFiles = binDir.listFiles()?.sortedByDescending { it.lastModified() }?.map {
                    MediaItem(Uri.fromFile(it), it.name, "Bin", it.lastModified(), it.lastModified(), it.absolutePath)
                } ?: emptyList()
                titleText.text = "Bin (${binFiles.size})"
                adapter.submit(buildGroupedRows(binFiles), showFolder = false)
            }
        }
    }

    override fun onBackPressed() {
        if (multiSelectMode) exitMultiSelect()
        else if (currentTab == 1 && selectedAlbum != null) { selectedAlbum = null; refreshView() }
        else super.onBackPressed()
    }

    override fun onResume() { super.onResume(); if (allPhotos.isNotEmpty()) loadPhotos() }
    override fun onDestroy() { super.onDestroy(); scope.cancel() }

    class PhotoAdapter(
        private val getSpan: () -> Int,
        private val isSelected: (String) -> Boolean,
        private val onClick: (MediaItem) -> Unit,
        private val onLongClick: (MediaItem) -> Boolean
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var rows = listOf<GridRow>()
        private var showFolder = false
        fun submit(newRows: List<GridRow>, showFolder: Boolean) { rows = newRows; this.showFolder = showFolder; notifyDataSetChanged() }
        fun isHeader(pos: Int) = rows.getOrNull(pos) is GridRow.Header
        fun getRow(pos: Int) = rows.getOrNull(pos)
        override fun getItemViewType(position: Int) = if (isHeader(position)) 0 else 1

        class HeaderVH(val tv: TextView) : RecyclerView.ViewHolder(tv)
        class PhotoVH(val box: FrameLayout, val img: ImageView, val label: TextView, val tick: TextView) : RecyclerView.ViewHolder(box)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == 0) {
                HeaderVH(TextView(parent.context).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    setTextColor(Color.parseColor("#CBD5E1")); textSize = 14f; setPadding(24, 28, 24, 10)
                })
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
                val tick = TextView(parent.context).apply {
                    text = "✓"; textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                    setBackgroundColor(Color.parseColor("#CC10B981"))
                    layoutParams = FrameLayout.LayoutParams(44, 44, Gravity.TOP or Gravity.END).apply { setMargins(4, 4, 4, 4) }
                }
                box.addView(iv); box.addView(tv); box.addView(tick); PhotoVH(box, iv, tv, tick)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows[position]
            if (holder is HeaderVH && row is GridRow.Header) holder.tv.text = row.title
            else if (holder is PhotoVH && row is GridRow.Photo) {
                val size = holder.box.resources.displayMetrics.widthPixels / getSpan()
                holder.box.layoutParams = ViewGroup.LayoutParams(size, size)
                Glide.with(holder.img.context).load(row.item.uri).diskCacheStrategy(DiskCacheStrategy.ALL).override(256).format(com.bumptech.glide.load.DecodeFormat.PREFER_RGB_565).thumbnail(0.15f).into(holder.img)
                holder.label.text = row.item.folder
                holder.label.visibility = if (showFolder) View.VISIBLE else View.GONE
                holder.tick.visibility = if (isSelected(row.item.path)) View.VISIBLE else View.GONE
                holder.box.setOnClickListener { onClick(row.item) }
                holder.box.setOnLongClickListener { onLongClick(row.item) }
            }
        }

        override fun getItemCount() = rows.size
    }
}
