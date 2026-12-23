package com.abhishek.gallery

import android.Manifest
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

data class MediaItem(val uri: Uri, val name: String, val folder: String, val dateTaken: Long, val path: String)

class MainActivity : AppCompatActivity() {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var recycler: RecyclerView
    private lateinit var titleText: TextView
    private lateinit var adapter: PhotoAdapter
    private var allPhotos = listOf<MediaItem>()
    private var currentTab = 0 // 0=Photos, 1=Albums, 2=Bin
    private var selectedAlbum: String? = null
    private val binDir by lazy { File(Environment.getExternalStorageDirectory(), "OneFastGallery/.Bin").apply { mkdirs() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0F1A"))
        }

        titleText = TextView(this).apply {
            text = "Photos"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(32, 40, 32, 20)
        }
        root.addView(titleText)

        recycler = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@MainActivity, 4)
            setHasFixedSize(true)
            setItemViewCacheSize(48)
        }
        adapter = PhotoAdapter { item ->
            if (currentTab == 1 && selectedAlbum == null) {
                selectedAlbum = item.folder
                refreshView()
            } else {
                startActivity(Intent(this, EditorActivity::class.java).apply {
                    putExtra("image_uri", item.uri.toString())
                    putExtra("image_path", item.path)
                })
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
                    currentTab = idx
                    selectedAlbum = null
                    refreshView()
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(nav)
        setContentView(root)
        checkPermsAndLoad()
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
                    MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.DATE_ADDED,
                    MediaStore.Images.Media.DATA
                )
                val sort = "${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_ADDED} DESC"
                contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, null, null, sort)?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                    val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                    val addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    val dataCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
                    while (c.moveToNext()) {
                        val id = c.getLong(idCol)
                        val name = c.getString(nameCol) ?: ""
                        val folder = c.getString(bucketCol) ?: "Other"
                        val taken = c.getLong(takenCol).takeIf { it > 0 } ?: (c.getLong(addedCol) * 1000L)
                        val path = c.getString(dataCol) ?: ""
                        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        list.add(MediaItem(uri, name, folder, taken, path))
                    }
                }
                list
            }
            allPhotos = items
            refreshView()
        }
    }

    private fun refreshView() {
        when (currentTab) {
            0 -> {
                titleText.text = "Photos (${allPhotos.size})"
                adapter.submit(allPhotos, showFolder = false)
            }
            1 -> {
                if (selectedAlbum == null) {
                    val albums = allPhotos.distinctBy { it.folder }
                    titleText.text = "Albums (${albums.size})"
                    adapter.submit(albums, showFolder = true)
                } else {
                    val filtered = allPhotos.filter { it.folder == selectedAlbum }
                    titleText.text = "$selectedAlbum (${filtered.size})"
                    adapter.submit(filtered, showFolder = false)
                }
            }
            2 -> {
                val binFiles = binDir.listFiles()?.sortedByDescending { it.lastModified() }?.map {
                    MediaItem(Uri.fromFile(it), it.name, "Bin", it.lastModified(), it.absolutePath)
                } ?: emptyList()
                titleText.text = "Bin (${binFiles.size})"
                adapter.submit(binFiles, showFolder = false)
            }
        }
    }

    override fun onBackPressed() {
        if (currentTab == 1 && selectedAlbum != null) {
            selectedAlbum = null
            refreshView()
        } else super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        if (allPhotos.isNotEmpty()) loadPhotos()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    class PhotoAdapter(private val onClick: (MediaItem) -> Unit) : RecyclerView.Adapter<PhotoAdapter.VH>() {
        private var items = listOf<MediaItem>()
        private var showFolder = false
        fun submit(newItems: List<MediaItem>, showFolder: Boolean) {
            items = newItems
            this.showFolder = showFolder
            notifyDataSetChanged()
        }
        class VH(val box: FrameLayout, val img: ImageView, val label: TextView) : RecyclerView.ViewHolder(box)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val size = parent.resources.displayMetrics.widthPixels / 4
            val box = FrameLayout(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(size, size)
                setPadding(2, 2, 2, 2)
            }
            val iv = ImageView(parent.context).apply {
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            val tv = TextView(parent.context).apply {
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
                setBackgroundColor(Color.parseColor("#99000000"))
                setTextColor(Color.WHITE)
                textSize = 11f
                setPadding(6, 4, 6, 4)
                maxLines = 1
            }
            box.addView(iv)
            box.addView(tv)
            return VH(box, iv, tv)
        }
        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            Glide.with(holder.img.context)
                .load(item.uri)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .thumbnail(0.15f)
                .into(holder.img)
            holder.label.text = item.folder
            holder.label.visibility = if (showFolder) android.view.View.VISIBLE else android.view.View.GONE
            holder.box.setOnClickListener { onClick(item) }
        }
        override fun getItemCount() = items.size
    }
}
