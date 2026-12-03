package com.supermenpark.dayflowdiary

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class MainActivity : Activity() {

    private val prefs by lazy {
        getSharedPreferences("my_diary", MODE_PRIVATE)
    }

    private val entries = mutableListOf<DiaryEntry>()
    private val photoUris = mutableListOf<String>()
    private val selectedPhotoUris = mutableSetOf<String>()

    private val PHOTO_PICK_REQUEST = 410
    private val BACKUP_CREATE_REQUEST = 610
    private val BACKUP_RESTORE_REQUEST = 611
    private val LOCATION_PERMISSION_REQUEST = 720

    private lateinit var root: FrameLayout
    private lateinit var drawerPanel: LinearLayout
    private lateinit var scrim: View
    private lateinit var menuHandle: TextView
    private lateinit var content: LinearLayout
    private lateinit var titleInput: EditText
    private lateinit var bodyInput: EditText
    private lateinit var dateText: TextView
    private lateinit var diaryWeatherText: TextView

    private var weatherLocationListener: LocationListener? = null

    private var selectedId: Long? = null
    private var currentMode = 0
    private var drawerOpen = false
    private var touchStartX = 0f
    private var touchStartY = 0f

    private val paper = Color.rgb(255, 253, 246)
    private val pageBackground = Color.rgb(244, 240, 229)
    private val ink = Color.rgb(65, 61, 53)
    private val accent = Color.rgb(105, 101, 72)
    private val drawerColor = Color.rgb(62, 59, 47)
    private val drawerWidth = 270

    data class DiaryEntry(
        val id: Long,
        val date: String,
        val title: String,
        val body: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadEntries()
        loadPhotos()
        showScreen()
    }

    override fun onDestroy() {
        removeWeatherLocationUpdates()
        super.onDestroy()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                touchStartX = event.rawX
                touchStartY = event.rawY
            }

            MotionEvent.ACTION_UP -> {
                val dx = event.rawX - touchStartX
                val dy = event.rawY - touchStartY

                if (kotlin.math.abs(dx) > dp(65) &&
                    kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.3f
                ) {
                    if (!drawerOpen && touchStartX < dp(35) && dx > 0) {
                        openDrawer()
                    } else if (drawerOpen && dx < 0 &&
                        touchStartX < dp(drawerWidth + 50)
                    ) {
                        closeDrawer()
                    }
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun showScreen() {
        drawerOpen = false

        root = FrameLayout(this).apply {
            setBackgroundColor(pageBackground)
        }

        val app = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageBackground)
        }

        root.addView(app, FrameLayout.LayoutParams(-1, -1))

        val banner = FrameLayout(this).apply {
            background = rounded(Color.rgb(115, 125, 104), 14)
            clipToOutline = true
        }

        val bannerImage = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.rgb(115, 125, 104))
        }

        banner.addView(bannerImage, FrameLayout.LayoutParams(-1, -1))

        banner.addView(
            View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.BOTTOM_TOP,
                    intArrayOf(
                        0x99000000.toInt(),
                        0x22000000,
                        0x44000000
                    )
                )
            },
            FrameLayout.LayoutParams(-1, -1)
        )

        banner.addView(
            TextView(this).apply {
                text = dailyBannerQuote()
                textSize = 19f
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(12), dp(24), dp(12))
                maxLines = 2
                setShadowLayer(5f, 1f, 2f, Color.BLACK)
            },
            FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)
        )

        app.addView(
            banner,
            LinearLayout.LayoutParams(-1, dp(180)).apply {
                setMargins(dp(18), dp(12), dp(18), dp(12))
            }
        )

        loadDailyBanner(bannerImage)

        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(5), dp(10), dp(12))
        }

        listOf("일기 쓰기", "세로 메모지", "포스트잇 모아보기")
            .forEachIndexed { index, label ->
                menu.addView(
                    TextView(this).apply {
                        text = label
                        textSize = 12f
                        gravity = Gravity.CENTER
                        setPadding(dp(8), dp(12), dp(8), dp(12))
                        setTextColor(
                            if (currentMode == index) Color.WHITE else ink
                        )
                        background = if (currentMode == index) {
                            metallicOlive(12)
                        } else {
                            softSilver(12)
                        }
                        elevation = dp(3).toFloat()
                        setOnClickListener {
                            currentMode = index
                            selectedPhotoUris.clear()
                            showScreen()
                        }
                    },
                    LinearLayout.LayoutParams(0, dp(43), 1f).apply {
                        setMargins(dp(3), 0, dp(3), 0)
                    }
                )
            }

        app.addView(menu)

        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(17), dp(8), dp(17), dp(30))
        }

        scroll.addView(content)
        app.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        when (currentMode) {
            0 -> buildDiary(content)
            1 -> buildMemoCollection(content, false)
            2 -> buildMemoCollection(content, true)
            3 -> buildPhotoAlbum(content)
        }

        buildDrawer()
    }

    private fun dailyBannerQuote(): String {
        val quotes = listOf(
            "오늘도 충분히 잘하고 있어.",
            "천천히 가도 괜찮아. 멈추지만 않으면 돼.",
            "오늘의 작은 걸음이 내일을 바꿔.",
            "너의 하루는 그 자체로 소중해.",
            "잘하려 애쓴 오늘, 그것만으로 충분해.",
            "좋은 일은 생각보다 가까이에 있어.",
            "오늘도 너답게, 편안하게.",
            "지금까지 잘 버텨왔고 앞으로도 잘할 거야.",
            "작은 행복을 놓치지 않는 하루가 되길.",
            "오늘은 어제보다 조금 더 웃어보자.",
            "새로운 하루에는 새로운 기회가 있어.",
            "오늘도 네 편이 되어주자.",
            "조금 느려도 괜찮아. 잘 가고 있어.",
            "마음 편한 하루가 가장 좋은 하루야.",
            "언젠가 오늘을 웃으며 이야기할 거야."
        )

        val key = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

        val index = if (prefs.getString("banner_quote_date", "") == key) {
            prefs.getInt("banner_quote_index", 0).coerceIn(quotes.indices)
        } else {
            val old = prefs.getInt("banner_quote_index", -1)
            var next = Random.nextInt(quotes.size)
            if (next == old) next = (next + 1) % quotes.size

            prefs.edit()
                .putString("banner_quote_date", key)
                .putInt("banner_quote_index", next)
                .apply()

            next
        }

        return quotes[index]
    }

    private fun loadDailyBanner(target: ImageView) {
        val urls = listOf(
            "https://images.unsplash.com/photo-1501785888041-af3ef285b470?w=1200&auto=format&fit=crop",
            "https://images.unsplash.com/photo-1470770841072-f978cf4d019e?w=1200&auto=format&fit=crop",
            "https://images.unsplash.com/photo-1441974231531-c6227db76b6e?w=1200&auto=format&fit=crop",
            "https://images.unsplash.com/photo-1470252649378-9c29740c9fa8?w=1200&auto=format&fit=crop",
            "https://images.unsplash.com/photo-1518837695005-2083093ee35b?w=1200&auto=format&fit=crop",
            "https://images.unsplash.com/photo-1464822759023-fed622ff2c3b?w=1200&auto=format&fit=crop",
            "https://images.unsplash.com/photo-1500534623283-312aade485b7?w=1200&auto=format&fit=crop",
            "https://images.unsplash.com/photo-1500530855697-b586d89ba3ee?w=1200&auto=format&fit=crop"
        )

        val key = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

        val index = if (prefs.getString("banner_date", "") == key) {
            prefs.getInt("banner_index", 0).coerceIn(urls.indices)
        } else {
            val old = prefs.getInt("banner_index", -1)
            var next = Random.nextInt(urls.size)
            if (next == old) next = (next + 1) % urls.size

            prefs.edit()
                .putString("banner_date", key)
                .putInt("banner_index", next)
                .apply()

            next
        }

        Thread {
            var connection: HttpURLConnection? = null
            try {
                connection = URL(urls[index]).openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                connection.connect()

                val bitmap = connection.inputStream.use {
                    BitmapFactory.decodeStream(it)
                }

                if (bitmap != null) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            target.setImageBitmap(bitmap)
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun buildDrawer() {
        scrim = View(this).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }

        root.addView(scrim, FrameLayout.LayoutParams(-1, -1))

        drawerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(35), dp(20), dp(20))
            setBackgroundColor(drawerColor)
            elevation = dp(15).toFloat()
        }

        root.addView(
            drawerPanel,
            FrameLayout.LayoutParams(dp(drawerWidth), -1, Gravity.START)
        )

        drawerPanel.translationX = -dp(drawerWidth).toFloat()

        drawerPanel.addView(
            TextView(this).apply {
                text = "DAYFLOW\nDiary"
                textSize = 25f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                typeface = Typeface.create("serif", Typeface.BOLD)
                setPadding(0, dp(15), 0, dp(35))
            }
        )

        drawerPanel.addView(
            View(this).apply {
                setBackgroundColor(Color.rgb(110, 116, 105))
            },
            LinearLayout.LayoutParams(-1, dp(1))
        )

        addDrawerItem("⌂", "일기 쓰기", 0)
        addDrawerItem("▤", "세로 메모지", 1)
        addDrawerItem("▧", "포스트잇 모아보기", 2)
        addDrawerItem("▣", "사진첩", 3)

        drawerPanel.addView(
            TextView(this).apply {
                text = "⇅    데이터 백업 · 복원"
                textSize = 15f
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(ink)
                setPadding(dp(15), 0, dp(8), 0)
                background = softSilver(12)
                elevation = dp(3).toFloat()
                setOnClickListener {
                    closeDrawer()
                    showBackupRestoreDialog()
                }
            },
            LinearLayout.LayoutParams(-1, dp(57)).apply {
                setMargins(0, dp(7), 0, dp(7))
            }
        )

        drawerPanel.addView(
            TextView(this).apply {
                text = "▣    기록 보기"
                textSize = 16f
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(17), dp(8), dp(17))
                setOnClickListener {
                    closeDrawer()
                    showHistory()
                }
            },
            LinearLayout.LayoutParams(-1, dp(55))
        )

        drawerPanel.addView(
            View(this),
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        drawerPanel.addView(
            View(this).apply {
                setBackgroundColor(Color.rgb(110, 116, 105))
            },
            LinearLayout.LayoutParams(-1, dp(1))
        )

        drawerPanel.addView(
            TextView(this).apply {
                text = "♥\n오늘도 행복한 하루 되세요\n:)"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.LTGRAY)
                setPadding(0, dp(20), 0, dp(20))
            }
        )

        menuHandle = TextView(this).apply {
            text = "›"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = metallicOlive(13)
            elevation = dp(20).toFloat()
            setOnClickListener {
                if (drawerOpen) closeDrawer() else openDrawer()
            }
        }

        root.addView(
            menuHandle,
            FrameLayout.LayoutParams(
                dp(25),
                dp(76),
                Gravity.START or Gravity.CENTER_VERTICAL
            )
        )
    }

    private fun addDrawerItem(icon: String, name: String, mode: Int) {
        drawerPanel.addView(
            TextView(this).apply {
                text = "$icon    $name"
                textSize = 16f
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(15), 0, dp(8), 0)
                setTextColor(
                    if (currentMode == mode) Color.WHITE else Color.LTGRAY
                )
                background = if (currentMode == mode) {
                    metallicOlive(12)
                } else {
                    rounded(drawerColor, 12)
                }
                if (currentMode == mode) elevation = dp(4).toFloat()

                setOnClickListener {
                    currentMode = mode
                    selectedPhotoUris.clear()
                    showScreen()
                }
            },
            LinearLayout.LayoutParams(-1, dp(57)).apply {
                setMargins(0, dp(7), 0, dp(7))
            }
        )
    }

    private fun openDrawer() {
        if (drawerOpen) return
        drawerOpen = true
        scrim.visibility = View.VISIBLE
        menuHandle.text = "‹"

        scrim.animate().alpha(0.48f).setDuration(220).start()
        drawerPanel.animate().translationX(0f).setDuration(240).start()
        menuHandle.animate()
            .translationX(dp(drawerWidth).toFloat())
            .setDuration(240)
            .start()
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        menuHandle.text = "›"

        drawerPanel.animate()
            .translationX(-dp(drawerWidth).toFloat())
            .setDuration(220)
            .start()

        menuHandle.animate()
            .translationX(0f)
            .setDuration(220)
            .start()

        scrim.animate()
            .alpha(0f)
            .setDuration(220)
            .withEndAction {
                scrim.visibility = View.GONE
            }
            .start()
    }

    private fun buildDiary(target: LinearLayout, entry: DiaryEntry? = null) {
        target.removeAllViews()
        selectedId = entry?.id

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(23), dp(25), dp(23), dp(25))
            setBackground(rounded(paper, 8))
            elevation = dp(3).toFloat()
        }

        target.addView(sheet, LinearLayout.LayoutParams(-1, -2))

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(
            TextView(this).apply {
                text = "TODAY'S DIARY"
                textSize = 11f
                letterSpacing = 0.15f
                setTextColor(accent)
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        diaryWeatherText = TextView(this).apply {
            text = "📍 지역 확인 중 · 날씨 확인 중"
            textSize = 12f
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setTextColor(Color.GRAY)
            maxLines = 2
        }

        header.addView(diaryWeatherText)
        sheet.addView(header)

        refreshLocationWeather()

        dateText = TextView(this).apply {
            text = entry?.date ?: today()
            textSize = 14f
            setTextColor(Color.GRAY)
            setPadding(0, dp(15), 0, dp(20))
        }

        sheet.addView(dateText)

        sheet.addView(
            TextView(this).apply {
                text = diaryStreakMessage()
                textSize = 13f
                setTextColor(accent)
                setPadding(0, 0, 0, dp(14))
            }
        )

        titleInput = EditText(this).apply {
            hint = "오늘의 제목을 적어보세요"
            setText(entry?.title ?: "")
            textSize = 23f
            setTextColor(ink)
            setHintTextColor(Color.LTGRAY)
            typeface = Typeface.create("serif", Typeface.BOLD)
            background = null
            setSingleLine(true)
            setPadding(0, dp(8), 0, dp(15))
        }

        sheet.addView(titleInput)

        sheet.addView(
            View(this).apply {
                setBackgroundColor(Color.rgb(225, 220, 207))
            },
            LinearLayout.LayoutParams(-1, dp(1))
        )
        bodyInput = EditText(this).apply {
            hint = "오늘 있었던 일들을 자유롭게 적어보세요.\n\n기억하고 싶은 순간도 좋고,\n마음속에 담아둔 이야기도 좋습니다.\n\n이곳은 나만의 작은 기록 공간입니다."
            setText(entry?.body ?: "")
            textSize = 17f
            setTextColor(ink)
            setHintTextColor(Color.rgb(174, 168, 153))
            gravity = Gravity.TOP
            minLines = 15
            background = null
            setPadding(0, dp(20), 0, dp(15))
            setLineSpacing(dp(5).toFloat(), 1f)
        }

        sheet.addView(bodyInput)

        sheet.addView(
            Button(this).apply {
                text = "기록 저장하기"
                isAllCaps = false
                textSize = 16f
                setTextColor(Color.WHITE)
                background = metallicOlive(10)
                elevation = dp(5).toFloat()
                setOnClickListener { saveDiary() }
            },
            LinearLayout.LayoutParams(-1, dp(52))
        )

        target.addView(
            TextView(this).apply {
                text = "+ 새 일기 쓰기"
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(accent)
                setPadding(dp(10), dp(22), dp(10), dp(15))
                setOnClickListener { buildDiary(target) }
            }
        )
    }

    private fun saveDiary() {
        val title = titleInput.text.toString().trim()
        val body = bodyInput.text.toString().trim()

        if (title.isEmpty() && body.isEmpty()) {
            Toast.makeText(this, "내용을 입력해 주세요.", Toast.LENGTH_SHORT).show()
            return
        }

        val id = selectedId ?: System.currentTimeMillis()

        val item = DiaryEntry(
            id,
            dateText.text.toString(),
            title,
            body
        )

        val index = entries.indexOfFirst { it.id == id }

        if (index >= 0) {
            entries[index] = item
        } else {
            entries.add(0, item)
        }

        persistEntries()

        selectedId = null
        currentMode = 0

        Toast.makeText(
            this,
            "일기가 저장되었습니다.",
            Toast.LENGTH_SHORT
        ).show()

        showScreen()
    }

    private fun buildMemoCollection(target: LinearLayout, sticky: Boolean) {
        target.removeAllViews()

        target.addView(
            TextView(this).apply {
                text = if (sticky) "나의 작은 기록들" else "소중한 하루의 기록"
                textSize = 21f
                typeface = Typeface.create("serif", Typeface.BOLD)
                setTextColor(ink)
                setPadding(dp(5), dp(10), dp(5), dp(8))
            }
        )

        target.addView(
            TextView(this).apply {
                text = if (sticky) {
                    "메모지를 좌우로 넘겨 기록을 살펴보세요."
                } else {
                    "아이보리 종이 위에 쌓인 나의 일기입니다."
                }
                textSize = 13f
                setTextColor(Color.GRAY)
                setPadding(dp(5), 0, dp(5), dp(18))
            }
        )

        target.addView(
            TextView(this).apply {
                text = "+ 새 일기 작성하기"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(ink)
                setPadding(dp(12), dp(13), dp(12), dp(13))
                background = softSilver(10)
                elevation = dp(3).toFloat()
                setOnClickListener {
                    currentMode = 0
                    showScreen()
                }
            },
            LinearLayout.LayoutParams(-1, -2)
        )

        if (entries.isEmpty()) {
            target.addView(
                TextView(this).apply {
                    text = "\n\n아직 기록이 없습니다.\n첫 번째 하루를 기록해 보세요."
                    textSize = 15f
                    gravity = Gravity.CENTER
                    setTextColor(Color.GRAY)
                    setPadding(dp(10), dp(35), dp(10), dp(35))
                }
            )
            return
        }

        val horizontal = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(15), 0, dp(15))
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }

        entries.forEachIndexed { index, item ->
            val color = if (!sticky) {
                paper
            } else {
                when (index % 4) {
                    0 -> Color.rgb(255, 242, 190)
                    1 -> Color.rgb(230, 239, 215)
                    2 -> Color.rgb(246, 226, 218)
                    else -> Color.rgb(232, 231, 245)
                }
            }

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(17), dp(20), dp(17), dp(17))
                setBackground(rounded(color, if (sticky) 5 else 8))
                elevation = dp(3).toFloat()

                setOnClickListener {
                    currentMode = 0
                    showScreen()
                    buildDiary(content, item)
                }
            }

            card.addView(
                TextView(this).apply {
                    text = item.date
                    textSize = 11f
                    setTextColor(accent)
                }
            )

            card.addView(
                TextView(this).apply {
                    text = item.title.ifBlank { "제목 없는 일기" }
                    textSize = if (sticky) 16f else 19f
                    typeface = Typeface.create("serif", Typeface.BOLD)
                    setTextColor(ink)
                    setPadding(0, dp(13), 0, dp(12))
                    maxLines = 2
                }
            )

            card.addView(
                TextView(this).apply {
                    text = item.body.ifBlank { "내용 없음" }
                    textSize = 13f
                    setTextColor(ink)
                    maxLines = if (sticky) 7 else 12
                    setLineSpacing(dp(3).toFloat(), 1f)
                }
            )

            card.addView(
                TextView(this).apply {
                    text = "기록 열기  →"
                    textSize = 12f
                    setTextColor(accent)
                    setPadding(0, dp(15), 0, 0)
                }
            )

            row.addView(
                card,
                LinearLayout.LayoutParams(
                    dp(if (sticky) 155 else 245),
                    dp(if (sticky) 230 else 340)
                ).apply {
                    setMargins(dp(5), dp(5), dp(12), dp(10))
                }
            )
        }

        horizontal.addView(row)
        target.addView(horizontal, LinearLayout.LayoutParams(-1, -2))
    }

    private fun buildPhotoAlbum(target: LinearLayout) {
        target.removeAllViews()

        target.addView(
            TextView(this).apply {
                text = "나의 사진첩"
                textSize = 23f
                typeface = Typeface.create("serif", Typeface.BOLD)
                setTextColor(ink)
                setPadding(dp(5), dp(12), dp(5), dp(6))
            }
        )

        target.addView(
            TextView(this).apply {
                text = "소중한 순간을 사진으로 보관하세요."
                textSize = 13f
                setTextColor(Color.GRAY)
                setPadding(dp(5), 0, dp(5), dp(18))
            }
        )

        // 동영상 전용 화면으로 이동
        target.addView(
            TextView(this).apply {
                text = "▶  나의 동영상첩 열기"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(ink)
                setPadding(dp(12), dp(14), dp(12), dp(14))
                background = softSilver(10)
                elevation = dp(3).toFloat()
                setOnClickListener {
                    startActivity(
                        Intent(
                            this@MainActivity,
                            VideoGalleryActivity::class.java
                        )
                    )
                }
            },
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(10))
            }
        )

        target.addView(
            TextView(this).apply {
                text = "+ 휴대폰에서 사진 가져오기"
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(15), dp(12), dp(15))
                background = metallicOlive(12)
                elevation = dp(4).toFloat()
                setOnClickListener { openPhotoPicker() }
            },
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(18))
            }
        )

        if (photoUris.isEmpty()) {
            target.addView(
                TextView(this).apply {
                    text = "\n\n📷\n\n아직 보관한 사진이 없습니다.\n위 버튼을 눌러 첫 사진을 추가해 보세요."
                    textSize = 15f
                    gravity = Gravity.CENTER
                    setTextColor(Color.GRAY)
                    setPadding(dp(12), dp(35), dp(12), dp(35))
                    background = softSilver(12)
                },
                LinearLayout.LayoutParams(-1, dp(250))
            )
            return
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        bar.addView(
            TextView(this).apply {
                text = if (selectedPhotoUris.isEmpty()) {
                    "사진을 길게 눌러 여러 장을 선택하세요."
                } else {
                    "${selectedPhotoUris.size}장 선택됨"
                }
                textSize = 12f
                setTextColor(Color.GRAY)
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        bar.addView(
            TextView(this).apply {
                text = "선택 삭제"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(13), dp(9), dp(13), dp(9))
                background = metallicOlive(9)
                elevation = dp(3).toFloat()

                visibility = if (selectedPhotoUris.isEmpty()) {
                    View.GONE
                } else {
                    View.VISIBLE
                }

                setOnClickListener {
                    if (selectedPhotoUris.isEmpty()) {
                        return@setOnClickListener
                    }

                    AlertDialog.Builder(this@MainActivity)
                        .setMessage("${selectedPhotoUris.size}장의 사진을 삭제할까요?")
                        .setNegativeButton("취소", null)
                        .setPositiveButton("삭제") { _, _ ->
                            selectedPhotoUris.toList().forEach {
                                deleteStoredPhoto(it)
                                photoUris.remove(it)
                            }

                            selectedPhotoUris.clear()
                            savePhotos()
                            showScreen()

                            Toast.makeText(
                                this@MainActivity,
                                "선택한 사진을 삭제했습니다.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        .show()
                }
            }
        )

        target.addView(bar)

        val grid = android.widget.GridLayout(this).apply {
            columnCount = 3
            alignmentMode = android.widget.GridLayout.ALIGN_BOUNDS
            useDefaultMargins = false
        }

        photoUris.forEach { value ->
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                background = rounded(Color.rgb(230, 226, 215), 7)

                try {
                    setImageBitmap(loadCorrectedPhoto(value, 700))
                } catch (_: Exception) {
                    setBackgroundColor(Color.LTGRAY)
                }

                setOnClickListener {
                    if (selectedPhotoUris.isNotEmpty()) {
                        togglePhotoSelection(value)
                    } else {
                        showPhoto(value)
                    }
                }

                setOnLongClickListener {
                    togglePhotoSelection(value)
                    true
                }

                if (selectedPhotoUris.contains(value)) {
                    foreground = ColorDrawable(0x66000000)
                }
            }

            grid.addView(
                image,
                android.widget.GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(112)
                    columnSpec = android.widget.GridLayout.spec(
                        android.widget.GridLayout.UNDEFINED,
                        1f
                    )
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                }
            )
        }

        target.addView(grid)
    }

    private fun openPhotoPicker() {
        try {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    )
                },
                PHOTO_PICK_REQUEST
            )
        } catch (_: Exception) {
            Toast.makeText(
                this,
                "사진 선택 기능을 열 수 없습니다.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK || data == null) return

        when (requestCode) {
            BACKUP_CREATE_REQUEST -> {
                data.data?.let { createDiaryBackup(it) }
                return
            }

            BACKUP_RESTORE_REQUEST -> {
                data.data?.let { restoreDiaryBackup(it) }
                return
            }

            PHOTO_PICK_REQUEST -> Unit
            else -> return
        }

        val picked = mutableListOf<Uri>()

        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                picked.add(clip.getItemAt(i).uri)
            }
        }

        if (picked.isEmpty()) {
            data.data?.let { picked.add(it) }
        }

        var added = 0

        picked.forEach { photoUri ->
            try {
                val folder = java.io.File(filesDir, "diary_photos")
                if (!folder.exists()) folder.mkdirs()

                val extension = when (
                    contentResolver.getType(photoUri)?.lowercase(Locale.ROOT)
                ) {
                    "image/png" -> ".png"
                    "image/webp" -> ".webp"
                    "image/gif" -> ".gif"
                    else -> ".jpg"
                }

                val destination = java.io.File(
                    folder,
                    "photo_${System.currentTimeMillis()}_${Random.nextInt(100000)}$extension"
                )

                val copied = contentResolver.openInputStream(photoUri)?.use { input ->
                    destination.outputStream().use { output ->
                        input.copyTo(output)
                    }
                    true
                } ?: false

                if (copied && destination.exists() && destination.length() > 0L) {
                    val saved = Uri.fromFile(destination).toString()
                    if (!photoUris.contains(saved)) {
                        photoUris.add(0, saved)
                        added++
                    }
                }
            } catch (_: Exception) {
            }
        }

        selectedPhotoUris.clear()
        savePhotos()
        showScreen()

        Toast.makeText(
            this,
            "${added}장의 사진을 앱에 보관했습니다.",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun togglePhotoSelection(value: String) {
        if (selectedPhotoUris.contains(value)) {
            selectedPhotoUris.remove(value)
        } else {
            selectedPhotoUris.add(value)
        }
        showScreen()
    }

    private fun deleteStoredPhoto(value: String) {
        try {
            val uri = Uri.parse(value)
            if (uri.scheme == "file") {
                uri.path?.let { path ->
                    val file = java.io.File(path)
                    if (file.exists()) file.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    // 사진의 EXIF 방향 정보를 읽어 원래 방향으로 표시
    private fun loadCorrectedPhoto(
        value: String,
        maxSide: Int
    ): android.graphics.Bitmap? {

        val path = Uri.parse(value).path ?: return null

        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }

        BitmapFactory.decodeFile(path, bounds)

        var sample = 1

        while (
            bounds.outWidth / sample > maxSide * 2 ||
            bounds.outHeight / sample > maxSide * 2
        ) {
            sample *= 2
        }

        val bitmap = BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply {
                inSampleSize = sample.coerceAtLeast(1)
            }
        ) ?: return null

        val orientation = try {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_TRANSPOSE -> 90f

            ExifInterface.ORIENTATION_ROTATE_180,
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180f

            ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSVERSE -> 270f

            else -> 0f
        }

        if (degrees == 0f) return bitmap

        val matrix = Matrix().apply {
            postRotate(degrees)
        }

        return android.graphics.Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true
        ).also {
            if (it !== bitmap) bitmap.recycle()
        }
    }

    private fun showPhoto(value: String) {
        val image = ImageView(this).apply {
            setImageBitmap(loadCorrectedPhoto(value, 1800))
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            setBackgroundColor(Color.BLACK)
        }

        AlertDialog.Builder(this)
            .setTitle("사진")
            .setView(image)
            .setPositiveButton("닫기", null)
            .setNegativeButton("사진 삭제") { _, _ ->
                deleteStoredPhoto(value)
                photoUris.remove(value)
                selectedPhotoUris.remove(value)
                savePhotos()
                showScreen()

                Toast.makeText(
                    this@MainActivity,
                    "사진을 사진첩에서 삭제했습니다.",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .show()
    }

    private fun loadPhotos() {
        photoUris.clear()
        try {
            val data = JSONArray(prefs.getString("photos", "[]"))
            for (i in 0 until data.length()) {
                photoUris.add(data.getString(i))
            }
        } catch (_: Exception) {
            photoUris.clear()
        }
    }

    private fun savePhotos() {
        val array = JSONArray()
        photoUris.forEach { array.put(it) }

        prefs.edit()
            .putString("photos", array.toString())
            .apply()
    }

    private fun loadEntries() {
        entries.clear()

        try {
            val data = JSONArray(prefs.getString("entries", "[]"))

            for (i in 0 until data.length()) {
                val item = data.getJSONObject(i)

                entries.add(
                    DiaryEntry(
                        item.optLong("id"),
                        item.optString("date"),
                        item.optString("title"),
                        item.optString("body")
                    )
                )
            }

            entries.sortByDescending { it.id }

        } catch (_: Exception) {
            entries.clear()
        }
    }

    private fun persistEntries() {
        val data = JSONArray()

        entries.forEach { item ->
            data.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("date", item.date)
                    put("title", item.title)
                    put("body", item.body)
                }
            )
        }

        prefs.edit()
            .putString("entries", data.toString())
            .apply()
    }
    // ---------------------------------------------------------
    // 지역 및 날씨 자동 확인
    // ---------------------------------------------------------

    private fun hasLocationPermission(): Boolean {
        val coarse = checkSelfPermission(
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val fine = checkSelfPermission(
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        return coarse || fine
    }

    private fun refreshLocationWeather() {
        if (!::diaryWeatherText.isInitialized) return

        if (!hasLocationPermission()) {
            diaryWeatherText.text = "📍 위치 권한을 허용해 주세요"

            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ),
                LOCATION_PERMISSION_REQUEST
            )
            return
        }

        diaryWeatherText.text = "📍 지역 확인 중 · 날씨 확인 중"

        Thread {
            try {
                val manager =
                    getSystemService(LOCATION_SERVICE) as LocationManager

                val providers = manager.getProviders(true)
                var bestLocation: Location? = null

                for (provider in providers) {
                    try {
                        val candidate = manager.getLastKnownLocation(provider)

                        if (candidate != null &&
                            (bestLocation == null ||
                                candidate.time > bestLocation.time)
                        ) {
                            bestLocation = candidate
                        }
                    } catch (_: SecurityException) {
                    }
                }

                val previous = bestLocation

                if (previous != null) {
                    loadWeatherAndAddress(previous)
                }

                requestFreshLocation(manager)

                runOnUiThread {
                    if (!isFinishing && !isDestroyed &&
                        ::diaryWeatherText.isInitialized &&
                        previous == null
                    ) {
                        diaryWeatherText.text = "📍 현재 위치 확인 중..."
                    }
                }

            } catch (_: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed &&
                        ::diaryWeatherText.isInitialized
                    ) {
                        diaryWeatherText.text =
                            "📍 위치를 확인할 수 없습니다."
                    }
                }
            }
        }.start()
    }

    private fun requestFreshLocation(manager: LocationManager) {
        try {
            if (!hasLocationPermission()) return

            removeWeatherLocationUpdates()

            val providers = manager.getProviders(true)

            val provider = when {
                providers.contains(LocationManager.NETWORK_PROVIDER) ->
                    LocationManager.NETWORK_PROVIDER

                providers.contains(LocationManager.GPS_PROVIDER) ->
                    LocationManager.GPS_PROVIDER

                else -> null
            } ?: return

            val listener = object : LocationListener {

                override fun onLocationChanged(location: Location) {
                    try {
                        manager.removeUpdates(this)
                    } catch (_: Exception) {
                    }

                    weatherLocationListener = null
                    loadWeatherAndAddress(location)
                }

                @Deprecated("Deprecated")
                override fun onStatusChanged(
                    provider: String?,
                    status: Int,
                    extras: Bundle?
                ) {
                }

                override fun onProviderEnabled(provider: String) {
                }

                override fun onProviderDisabled(provider: String) {
                }
            }

            weatherLocationListener = listener

            manager.requestLocationUpdates(
                provider,
                1000L,
                0f,
                listener,
                Looper.getMainLooper()
            )

        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun removeWeatherLocationUpdates() {
        try {
            val listener = weatherLocationListener ?: return
            val manager =
                getSystemService(LOCATION_SERVICE) as LocationManager

            manager.removeUpdates(listener)
            weatherLocationListener = null

        } catch (_: Exception) {
            weatherLocationListener = null
        }
    }

    private fun loadWeatherAndAddress(location: Location) {
        Thread {
            var area = "현재 위치"
            var weather = "날씨 확인 실패"

            try {
                if (Geocoder.isPresent()) {
                    val geocoder = Geocoder(this, Locale.KOREAN)

                    @Suppress("DEPRECATION")
                    val addresses = geocoder.getFromLocation(
                        location.latitude,
                        location.longitude,
                        1
                    )

                    if (!addresses.isNullOrEmpty()) {
                        val address = addresses[0]

                        area = address.subLocality
                            ?: address.locality
                            ?: address.subAdminArea
                            ?: address.adminArea
                            ?: "현재 위치"
                    }
                }
            } catch (_: Exception) {
            }

            var connection: HttpURLConnection? = null

            try {
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast" +
                        "?latitude=${location.latitude}" +
                        "&longitude=${location.longitude}" +
                        "&current=temperature_2m,weather_code" +
                        "&timezone=auto"
                )

                connection = url.openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.requestMethod = "GET"
                connection.connect()

                val response = connection.inputStream
                    .bufferedReader()
                    .use { it.readText() }

                val json = JSONObject(response)
                val current = json.getJSONObject("current")

                val temperature = current.getDouble("temperature_2m")
                val code = current.getInt("weather_code")

                val description = when (code) {
                    0 -> "맑음"
                    1 -> "대체로 맑음"
                    2 -> "구름 조금"
                    3 -> "흐림"
                    45, 48 -> "안개"
                    51, 53, 55 -> "이슬비"
                    56, 57 -> "어는 이슬비"
                    61, 63, 65 -> "비"
                    66, 67 -> "어는 비"
                    71, 73, 75 -> "눈"
                    77 -> "싸락눈"
                    80, 81, 82 -> "소나기"
                    85, 86 -> "눈 소나기"
                    95, 96, 99 -> "뇌우"
                    else -> "날씨 정보"
                }

                weather = "$description ${temperature.toInt()}°C"

            } catch (_: Exception) {
                weather = "날씨 확인 실패"
            } finally {
                connection?.disconnect()
            }

            val result = "📍 $area · $weather"

            runOnUiThread {
                if (!isFinishing && !isDestroyed &&
                    ::diaryWeatherText.isInitialized
                ) {
                    diaryWeatherText.text = result
                }
            }

        }.start()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == LOCATION_PERMISSION_REQUEST) {
            if (grantResults.any {
                    it == PackageManager.PERMISSION_GRANTED
                }
            ) {
                refreshLocationWeather()
            } else {
                if (::diaryWeatherText.isInitialized) {
                    diaryWeatherText.text = "📍 위치 권한이 필요합니다"
                }

                Toast.makeText(
                    this,
                    "지역과 날씨를 표시하려면 위치 권한을 허용해 주세요.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // ---------------------------------------------------------
    // 날짜 및 화면 디자인
    // ---------------------------------------------------------

    private fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun metallicOlive(radius: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(205, 195, 157),
                Color.rgb(139, 134, 96),
                Color.rgb(78, 76, 56)
            )
        ).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), Color.rgb(232, 220, 184))
            setDither(true)
        }

    private fun softSilver(radius: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(255, 254, 248),
                Color.rgb(239, 235, 222),
                Color.rgb(220, 214, 197)
            )
        ).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), Color.rgb(255, 255, 250))
            setDither(true)
        }

    private fun diaryStreakMessage(): String =
        if (entries.isEmpty()) {
            "오늘의 기록을 시작해 보세요."
        } else {
            "오늘도 소중한 하루를 기록해 보세요."
        }

    private fun showHistory() {
        currentMode = 0
        showScreen()
        content.removeAllViews()

        content.addView(
            TextView(this).apply {
                text = "기록 보기"
                textSize = 23f
                setTextColor(ink)
            }
        )

        entries.forEach { item ->
            content.addView(
                TextView(this).apply {
                    text = "${item.date}\n${item.title}\n${item.body.take(100)}"
                    textSize = 15f
                    setTextColor(ink)
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                    background = rounded(paper, 10)
                    elevation = dp(2).toFloat()

                    setOnClickListener {
                        buildDiary(content, item)
                    }
                },
                LinearLayout.LayoutParams(-1, -2).apply {
                    setMargins(0, 0, 0, dp(10))
                }
            )
        }
    }

    // ---------------------------------------------------------
    // 백업 및 복원
    // ---------------------------------------------------------

    private fun showBackupRestoreDialog() {
        AlertDialog.Builder(this)
            .setTitle("데이터 백업 · 복원")
            .setMessage("일기와 사진을 백업하거나 복원합니다.")
            .setPositiveButton("백업하기") { _, _ ->
                startActivityForResult(
                    Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/zip"
                        putExtra(
                            Intent.EXTRA_TITLE,
                            "DAYFLOW_Diary_Backup.zip"
                        )
                    },
                    BACKUP_CREATE_REQUEST
                )
            }
            .setNegativeButton("복원하기") { _, _ ->
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/zip"
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    BACKUP_RESTORE_REQUEST
                )
            }
            .setNeutralButton("취소", null)
            .show()
    }

    private fun createDiaryBackup(uri: Uri) {
        try {
            contentResolver.openOutputStream(uri)?.use { output ->
                ZipOutputStream(output).use { zip ->

                    val data = JSONArray()

                    entries.forEach { item ->
                        data.put(
                            JSONObject().apply {
                                put("id", item.id)
                                put("date", item.date)
                                put("title", item.title)
                                put("body", item.body)
                            }
                        )
                    }

                    zip.putNextEntry(ZipEntry("entries.json"))
                    zip.write(data.toString().toByteArray(Charsets.UTF_8))
                    zip.closeEntry()

                    val folder = java.io.File(filesDir, "diary_photos")

                    folder.listFiles()
                        ?.filter { it.isFile }
                        ?.forEach { file ->
                            zip.putNextEntry(
                                ZipEntry("photos/${file.name}")
                            )

                            file.inputStream().use {
                                it.copyTo(zip)
                            }

                            zip.closeEntry()
                        }
                }
            } ?: throw Exception("백업 파일을 열 수 없습니다.")

            Toast.makeText(
                this,
                "백업 완료",
                Toast.LENGTH_LONG
            ).show()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "백업 실패: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun restoreDiaryBackup(uri: Uri) {
        try {
            val folder = java.io.File(filesDir, "diary_photos")

            if (!folder.exists()) {
                folder.mkdirs()
            }

            val importedEntries = mutableListOf<DiaryEntry>()
            val importedPhotos = mutableListOf<String>()

            contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input).use { zip ->

                    var item = zip.nextEntry

                    while (item != null) {
                        when {
                            item.name == "entries.json" -> {
                                val bytes = ByteArrayOutputStream()
                                zip.copyTo(bytes)

                                val array = JSONArray(
                                    bytes.toString("UTF-8")
                                )

                                for (i in 0 until array.length()) {
                                    val obj = array.getJSONObject(i)

                                    importedEntries.add(
                                        DiaryEntry(
                                            obj.optLong("id"),
                                            obj.optString("date"),
                                            obj.optString("title"),
                                            obj.optString("body")
                                        )
                                    )
                                }
                            }

                            item.name.startsWith("photos/") &&
                                !item.isDirectory -> {

                                val name = item.name
                                    .substringAfterLast("/")
                                    .replace(
                                        Regex("[^A-Za-z0-9._-]"),
                                        "_"
                                    )

                                val file = java.io.File(folder, name)

                                file.outputStream().use {
                                    zip.copyTo(it)
                                }

                                if (file.length() > 0L) {
                                    importedPhotos.add(
                                        Uri.fromFile(file).toString()
                                    )
                                }
                            }
                        }

                        zip.closeEntry()
                        item = zip.nextEntry
                    }
                }
            } ?: throw Exception("백업 파일을 읽을 수 없습니다.")

            // 기존 일기는 유지하고 ID가 같은 항목만 갱신합니다.
            val merged = (entries + importedEntries)
                .associateBy { it.id }
                .values
                .sortedByDescending { it.id }

            entries.clear()
            entries.addAll(merged)
            persistEntries()

            photoUris.addAll(importedPhotos)

            val unique = photoUris.distinct()
            photoUris.clear()
            photoUris.addAll(unique)

            savePhotos()
            showScreen()

            Toast.makeText(
                this,
                "복원 완료",
                Toast.LENGTH_LONG
            ).show()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "복원 실패: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}

