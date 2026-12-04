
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
import android.widget.*
import java.io.File
import java.util.Locale

class VideoGalleryActivity : Activity() {

    private val folder by lazy { File(filesDir, "diary_videos") }
    private lateinit var list: LinearLayout

    private val paper = Color.rgb(255, 253, 246)
    private val page = Color.rgb(244, 240, 229)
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
            setBackgroundColor(page)
        }

        root.addView(TextView(this).apply {
            text = "나의 동영상첩"
            textSize = 25f
            typeface = Typeface.create("serif", Typeface.BOLD)
            setTextColor(ink)
            setPadding(dp(4), dp(10), dp(4), dp(5))
        })

        root.addView(TextView(this).apply {
            text = "소중한 순간을 영화처럼 간직하세요."
            textSize = 13f
            setTextColor(Color.GRAY)
            setPadding(dp(4), 0, dp(4), dp(18))
        })

        root.addView(TextView(this).apply {
            text = "+ 동영상 가져오기"
            gravity = Gravity.CENTER
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(16), dp(12), dp(16))
            background = metallicOlive()
            elevation = dp(4).toFloat()
            setOnClickListener { openPicker() }
        }, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, 0, 0, dp(18))
        })

        val scroll = ScrollView(this)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        refreshList()
    }

    private fun openPicker() {
        try {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "video/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                },
                PICK_VIDEO
            )
        } catch (_: Exception) {
            toast("동영상 선택 기능을 열 수 없습니다.")
        }
    }

    @Deprecated("Deprecated")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode != PICK_VIDEO ||
            resultCode != RESULT_OK || data == null
        ) return

        val uris = mutableListOf<Uri>()

        data.clipData?.let {
            for (i in 0 until it.itemCount) {
                uris.add(it.getItemAt(i).uri)
            }
        }

        if (uris.isEmpty()) data.data?.let { uris.add(it) }

        var added = 0

        uris.forEach { uri ->
            try {
                val name = displayName(uri)
                var ext = name.substringAfterLast(".", "")

                if (ext.isBlank() || ext.length > 8) {
                    ext = when (
                        contentResolver.getType(uri)?.lowercase(Locale.ROOT)
                    ) {
                        "video/3gpp" -> "3gp"
                        "video/webm" -> "webm"
                        "video/quicktime" -> "mov"
                        else -> "mp4"
                    }
                }

                ext = ext.replace(
                    Regex("[^A-Za-z0-9]"), ""
                ).ifBlank { "mp4" }

                val output = File(
                    folder,
                    "video_${System.currentTimeMillis()}_${added}.$ext"
                )

                val copied = contentResolver.openInputStream(uri)?.use {
                    input ->
                    output.outputStream().use { out ->
                        input.copyTo(out)
                    }
                    true
                } ?: false

                if (copied && output.length() > 0L) {
                    added++
                } else {
                    output.delete()
                }
            } catch (_: Exception) {
            }
        }

        refreshList()
        toast("${added}개의 동영상을 보관했습니다.")
    }

    private fun displayName(uri: Uri): String {
        var name = "video.mp4"

        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null, null, null
        )?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(
                    OpenableColumns.DISPLAY_NAME
                )
                if (index >= 0) {
                    name = it.getString(index) ?: name
                }
            }
        }

        return name
    }

    private fun refreshList() {
        if (!::list.isInitialized) return

        list.removeAllViews()

        val files = folder.listFiles()
            ?.filter { it.isFile && it.length() > 0L }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

        if (files.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "\n\n▶\n\n아직 동영상이 없습니다.\n소중한 영상을 추가해 보세요."
                gravity = Gravity.CENTER
                textSize = 15f
                setTextColor(Color.GRAY)
                background = frameBackground()
                setPadding(dp(15), dp(30), dp(15), dp(30))
            }, LinearLayout.LayoutParams(-1, dp(250)))
            return
        }

        files.forEach { file ->

            val outer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(7), dp(7), dp(7), dp(7))
                background = frameBackground()
                elevation = dp(4).toFloat()
            }

            val frame = FrameLayout(this).apply {
                background = rounded(
                    Color.rgb(65, 62, 52), 12
                )
                clipToOutline = true
            }

            val preview = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(20), dp(10), dp(20))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(
                        Color.rgb(83, 79, 65),
                        Color.rgb(39, 38, 32)
                    )
                )
                setOnClickListener { play(file) }
            }

            preview.addView(TextView(this).apply {
                text = "▶"
                textSize = 38f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(235, 222, 183))
            })

            preview.addView(TextView(this).apply {
                text = "VIDEO"
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(225, 217, 192))
                letterSpacing = 0.2f
            })

            frame.addView(
                preview,
                FrameLayout.LayoutParams(-1, dp(155))
            )

            outer.addView(
                frame,
                LinearLayout.LayoutParams(-1, -2)
            )

            outer.addView(TextView(this).apply {
                text = file.name.substringAfter("_", file.name)
                textSize = 14f
                typeface = Typeface.create(
                    "serif", Typeface.BOLD
                )
                setTextColor(ink)
                setPadding(dp(9), dp(13), dp(9), dp(10))
                maxLines = 2
                setOnClickListener { play(file) }
            })

            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            actions.addView(TextView(this).apply {
                text = "▶ 재생하기"
                gravity = Gravity.CENTER
                textSize = 13f
                setTextColor(Color.WHITE)
                background = metallicOlive()
                setPadding(dp(15), dp(10), dp(15), dp(10))
                setOnClickListener { play(file) }
            }, LinearLayout.LayoutParams(0, -2, 1f))

            actions.addView(TextView(this).apply {
                text = "삭제"
                gravity = Gravity.CENTER
                textSize = 13f
                setTextColor(olive)
                setPadding(dp(20), dp(10), dp(20), dp(10))
                setOnClickListener { confirmDelete(file) }
            })

            outer.addView(
                actions,
                LinearLayout.LayoutParams(-1, -2)
            )

            list.addView(
                outer,
                LinearLayout.LayoutParams(-1, -2).apply {
                    setMargins(0, 0, 0, dp(16))
                }
            )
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

        dialog.setOnDismissListener {
            player.stopPlayback()
        }

        dialog.show()
        player.setVideoURI(Uri.fromFile(file))
        player.setOnPreparedListener {
            player.start()
        }
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle("동영상 삭제")
            .setMessage("이 동영상을 삭제할까요?")
            .setNegativeButton("취소", null)
            .setPositiveButton("삭제") { _, _ ->
                val success = file.delete()
                refreshList()
                toast(
                    if (success) "동영상을 삭제했습니다."
                    else "삭제하지 못했습니다."
                )
            }
            .show()
    }

    private fun frameBackground() = GradientDrawable().apply {
        setColor(paper)
        cornerRadius = dp(15).toFloat()
        setStroke(dp(1), border)
    }

    private fun rounded(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun metallicOlive() = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(
            Color.rgb(190, 180, 143),
            Color.rgb(105, 101, 72),
            Color.rgb(78, 76, 56)
        )
    ).apply {
        cornerRadius = dp(10).toFloat()
        setStroke(dp(1), Color.rgb(225, 216, 185))
    }

    private fun toast(message: String) {
        Toast.makeText(
            this, message, Toast.LENGTH_SHORT
        ).show()
    }

    private fun dp(value: Int) =
        (value * resources.displayMetrics.density).toInt()
}


