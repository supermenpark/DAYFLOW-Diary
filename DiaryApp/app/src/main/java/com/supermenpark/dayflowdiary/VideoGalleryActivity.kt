package com.supermenpark.dayflowdiary

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.VideoView
import android.widget.MediaController
import android.widget.Toast
import java.io.File
import java.util.Locale

class VideoGalleryActivity : Activity() {
    private val folder by lazy { File(filesDir, "diary_videos") }
    private lateinit var list: LinearLayout

    private val paper = Color.rgb(255, 253, 246)
    private val backgroundColor = Color.rgb(244, 240, 229)
    private val ink = Color.rgb(65, 61, 53)
    private val olive = Color.rgb(105, 101, 72)
    private val border = Color.rgb(216, 209, 194)

    companion object {
        private const val PICK_VIDEO = 901
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!folder.exists()) folder.mkdirs()
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        if (::list.isInitialized) refreshList()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(backgroundColor)
        }

        root.addView(TextView(this).apply {
            text = "나의 동영상"
            textSize = 24f
            typeface = Typeface.create("serif", Typeface.BOLD)
            setTextColor(ink)
            setPadding(dp(3), dp(8), dp(3), dp(5))
        })

        root.addView(TextView(this).apply {
            text = "소중한 순간을 동영상으로 보관하세요."
            textSize = 13f
            setTextColor(Color.GRAY)
            setPadding(dp(3), 0, dp(3), dp(16))
        })

        root.addView(TextView(this).apply {
            text = "+ 휴대폰에서 동영상 가져오기"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(15), dp(12), dp(15))
            background = rounded(olive, 12)
            setOnClickListener { openPicker() }
        }, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, 0, 0, dp(14))
        })

        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        refreshList()
    }

    private fun openPicker() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, PICK_VIDEO)
        } catch (_: Exception) {
            Toast.makeText(this, "동영상 선택 기능을 열 수 없습니다.", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_VIDEO || resultCode != RESULT_OK || data == null) return

        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }

        var added = 0
        uris.forEach { uri ->
            try {
                val name = displayName(uri)
                var ext = name.substringAfterLast(".", "")
                if (ext.isBlank() || ext.length > 8) {
                    ext = when (contentResolver.getType(uri)?.lowercase(Locale.ROOT)) {
                        "video/3gpp" -> "3gp"
                        "video/webm" -> "webm"
                        "video/quicktime" -> "mov"
                        "video/x-matroska" -> "mkv"
                        else -> "mp4"
                    }
                }
                ext = ext.replace(Regex("[^A-Za-z0-9]"), "").ifBlank { "mp4" }
                val output = File(folder, "video_${System.currentTimeMillis()}_${added}.$ext")
                val copied = contentResolver.openInputStream(uri)?.use { input ->
                    output.outputStream().use { out -> input.copyTo(out) }
                    true
                } ?: false
                if (copied && output.length() > 0L) added++ else output.delete()
            } catch (_: Exception) { }
        }

        refreshList()
        Toast.makeText(this, "${added}개의 동영상을 보관했습니다.", Toast.LENGTH_LONG).show()
    }

    private fun displayName(uri: Uri): String {
        var result = "video.mp4"
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) result = it.getString(index) ?: result
            }
        }
        return result
    }

    private fun refreshList() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        val files = folder.listFiles()?.filter { it.isFile && it.length() > 0L }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

        if (files.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "\n\n▶\n\n아직 보관한 동영상이 없습니다.\n위 버튼을 눌러 동영상을 추가해 보세요."
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(Color.GRAY)
                setPadding(dp(12), dp(35), dp(12), dp(35))
                background = rounded(paper, 12, border)
            }, LinearLayout.LayoutParams(-1, dp(230)))
            return
        }

        files.forEach { file ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), dp(12), dp(13), dp(12))
                background = rounded(paper, 12, border)
            }
            card.addView(TextView(this).apply {
                text = "▶  ${file.name.substringAfter("_", file.name)}"
                textSize = 15f
                setTextColor(ink)
                setPadding(dp(3), dp(5), dp(3), dp(10))
                maxLines = 2
                setOnClickListener { play(file) }
            })

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = "동영상 재생"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(15), dp(9), dp(15), dp(9))
                background = rounded(olive, 9)
                setOnClickListener { play(file) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply {
                text = "삭제"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(olive)
                setPadding(dp(15), dp(9), dp(15), dp(9))
                setOnClickListener { confirmDelete(file) }
            })
            card.addView(row)
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(10))
            })
        }
    }

    private fun play(file: File) {
        val player = VideoView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(250))
        }
        val controller = MediaController(this)
        controller.setAnchorView(player)
        player.setMediaController(controller)

        val dialog = AlertDialog.Builder(this)
            .setTitle("동영상 재생")
            .setView(player)
            .setPositiveButton("닫기", null)
            .create()
        dialog.setOnDismissListener { player.stopPlayback() }
        dialog.show()
        player.setVideoURI(Uri.fromFile(file))
        player.setOnPreparedListener { player.start() }
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setMessage("이 동영상을 삭제할까요?")
            .setNegativeButton("취소", null)
            .setPositiveButton("삭제") { _, _ ->
                val ok = file.delete()
                refreshList()
                Toast.makeText(this, if (ok) "동영상을 삭제했습니다." else "삭제하지 못했습니다.", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
