package com.supermenpark.dayflowdiary

import android.Manifest
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.fragment.app.FragmentActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class MainActivity : FragmentActivity() {

    private val prefs by lazy {
        getSharedPreferences("my_diary", MODE_PRIVATE)
    }

    private val entries = mutableListOf<DiaryEntry>()
    private val photoUris = mutableListOf<String>()
    private val selectedPhotoUris = mutableSetOf<String>()

    private val PHOTO_PICK_REQUEST = 410
    private val BACKUP_CREATE_REQUEST = 610
    private val BACKUP_RESTORE_REQUEST = 611
    private val REINSTALL_RECOVER_REQUEST = 612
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
    private var selectedMood: String = "차분함"
    private var searchQuery: String = ""
    private var currentMode = 0
    private var drawerOpen = false
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var isAuthenticated = false
    private var needsReinstallRecoveryPrompt = false

    private val moodOptions = listOf("차분함", "좋음", "설렘", "피곤함", "감사")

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
        val body: String,
        val mood: String = "차분함"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        loadEntries()
        loadPhotos()

        showBiometricAuthentication()
    }

    private fun getAllowedAuthenticators(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
    }

    private fun showBiometricAuthentication() {
        val authenticators = getAllowedAuthenticators()
        val biometricManager = BiometricManager.from(this)

        when (biometricManager.canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> Unit
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                Toast.makeText(
                    this,
                    "휴대전화 설정에서 지문 또는 화면 잠금을 먼저 등록해 주세요.",
                    Toast.LENGTH_LONG
                ).show()
                finish()
                return
            }
            else -> {
                Toast.makeText(
                    this,
                    "이 기기에서는 생체 인증을 사용할 수 없습니다.",
                    Toast.LENGTH_LONG
                ).show()
                finish()
                return
            }
        }

        val executor = ContextCompat.getMainExecutor(this)

        val biometricPrompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {

                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    super.onAuthenticationSucceeded(result)
                    isAuthenticated = true
                    showScreen()

                    if (needsReinstallRecoveryPrompt) {
                        needsReinstallRecoveryPrompt = false
                        promptReinstallRecovery()
                    }
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    Toast.makeText(
                        this@MainActivity,
                        "지문을 다시 인식해 주세요.",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                override fun onAuthenticationError(
                    errorCode: Int,
                    errString: CharSequence
                ) {
                    super.onAuthenticationError(errorCode, errString)
                    Toast.makeText(
                        this@MainActivity,
                        "인증이 취소되었습니다.",
                        Toast.LENGTH_SHORT
                    ).show()
                    finish()
                }
            }
        )

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("DAYFLOW Diary 잠금")
            .setSubtitle("지문 또는 휴대전화 화면 잠금으로 인증하세요.")
            .setAllowedAuthenticators(authenticators)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            builder.setNegativeButtonText("취소")
        }

        biometricPrompt.authenticate(builder.build())
    }

    override fun onDestroy() {
        removeWeatherLocationUpdates()
        super.onDestroy()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!isAuthenticated) return super.dispatchTouchEvent(event)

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
                        0xB8000000.toInt(),
                        0x55000000,
                        0x77000000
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
                setShadowLayer(6f, 0f, 2f, Color.BLACK)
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
                text = "$icon$name"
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

    private fun formatDateWithWeekday(rawDate: String): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val parsed = parser.parse(rawDate) ?: return rawDate
            val weekday = SimpleDateFormat("E", Locale.KOREAN).format(parsed)
            "$rawDate ($weekday)"
        } catch (_: Exception) {
            rawDate
        }
    }

    private fun extractRawDate(displayDate: String): String {
        return displayDate.substringBefore(" ").trim()
    }

    private fun openDatePickerForDiary() {
        val cal = Calendar.getInstance()
        val parts = extractRawDate(dateText.text.toString()).split("-")
        if (parts.size == 3) {
            parts[0].toIntOrNull()?.let { cal.set(Calendar.YEAR, it) }
            parts[1].toIntOrNull()?.let {
                cal.set(Calendar.MONTH, (it - 1).coerceIn(0, 11))
            }
            parts[2].toIntOrNull()?.let {
                cal.set(Calendar.DAY_OF_MONTH, it.coerceIn(1, 31))
            }
        }

        DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                val mm = String.format(Locale.getDefault(), "%02d", month + 1)
                val dd = String.format(Locale.getDefault(), "%02d", dayOfMonth)
                dateText.text = formatDateWithWeekday("$year-$mm-$dd")
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun confirmDeleteDiary(entryId: Long) {
        AlertDialog.Builder(this)
            .setTitle("일기 삭제")
            .setMessage("이 일기를 삭제할까요?")
            .setNegativeButton("취소", null)
            .setPositiveButton("삭제") { _, _ ->
                entries.removeAll { it.id == entryId }
                persistEntries()
                selectedId = null
                currentMode = 0
                Toast.makeText(this, "일기가 삭제되었습니다.", Toast.LENGTH_SHORT).show()
                showScreen()
            }
            .show()
    }

    private fun buildDiary(target: LinearLayout, entry: DiaryEntry? = null) {
        target.removeAllViews()
        selectedId = entry?.id
        selectedMood = entry?.mood?.ifBlank { "차분함" } ?: "차분함"

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(23), dp(25), dp(23), dp(25))
            background = rounded(paper, 8)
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
            text = formatDateWithWeekday(entry?.date ?: today())
            textSize = 14f
            setTextColor(accent)
            setPadding(0, dp(15), 0, dp(12))
            setOnClickListener { openDatePickerForDiary() }
        }

        sheet.addView(dateText)

        val moodRow = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 0, 0, dp(14))
        }

        val moodContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        moodContainer.addView(
            TextView(this).apply {
                text = "오늘 기분 "
                textSize = 12f
                setTextColor(Color.GRAY)
                setPadding(0, 0, dp(6), 0)
            }
        )

        val moodChipViews = mutableListOf<Pair<String, TextView>>()

        moodOptions.forEach { mood ->
            val chip = TextView(this).apply {
                text = mood
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(11), dp(6), dp(11), dp(6))
                val active = selectedMood == mood
                setTextColor(if (active) Color.WHITE else ink)
                background = if (active) metallicOlive(14) else softSilver(14)
                setOnClickListener {
                    selectedMood = mood
                    moodChipViews.forEach { (label, view) ->
                        val isNowSelected = label == selectedMood
                        view.setTextColor(if (isNowSelected) Color.WHITE else ink)
                        view.background =
                            if (isNowSelected) metallicOlive(14) else softSilver(14)
                    }
                }
            }
            moodChipViews.add(mood to chip)
            moodContainer.addView(
                chip,
                LinearLayout.LayoutParams(-2, -2).apply {
                    setMargins(0, 0, dp(6), 0)
                }
            )
        }

        moodRow.addView(moodContainer)
        sheet.addView(moodRow)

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

        if (entry != null) {
            sheet.addView(
                TextView(this).apply {
                    text = "이 일기 삭제"
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setTextColor(Color.rgb(168, 62, 56))
                    setPadding(dp(10), dp(16), dp(10), dp(4))
                    setOnClickListener { confirmDeleteDiary(entry.id) }
                }
            )
        }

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
        val rawDate = extractRawDate(dateText.text.toString())

        val item = DiaryEntry(
            id,
            rawDate,
            title,
            body,
            selectedMood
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
                setPadding(dp(5), 0, dp(5), dp(14))
            }
        )

        val searchBox = EditText(this).apply {
            hint = "제목, 내용, 날짜, 기분으로 검색..."
            setText(searchQuery)
            textSize = 14f
            setTextColor(ink)
            setHintTextColor(Color.rgb(160, 154, 140))
            setSingleLine(true)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            background = GradientDrawable().apply {
                setColor(paper)
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.rgb(216, 209, 194))
            }
        }

        target.addView(
            searchBox,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(10))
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

        val cardsArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        target.addView(cardsArea, LinearLayout.LayoutParams(-1, -2))

        fun renderFilteredCards(keyword: String) {
            cardsArea.removeAllViews()
            val q = keyword.trim().lowercase(Locale.getDefault())
            val filtered = if (q.isEmpty()) {
                entries
            } else {
                entries.filter {
                    it.title.lowercase(Locale.getDefault()).contains(q) ||
                        it.body.lowercase(Locale.getDefault()).contains(q) ||
                        it.date.lowercase(Locale.getDefault()).contains(q) ||
                        it.mood.lowercase(Locale.getDefault()).contains(q)
                }
            }

            if (filtered.isEmpty()) {
                cardsArea.addView(
                    TextView(this).apply {
                        text = if (entries.isEmpty()) {
                            "\n\n아직 기록이 없습니다.\n첫 번째 하루를 기록해 보세요."
                        } else {
                            "\n\n검색 조건에 맞는 기록이 없습니다."
                        }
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

            filtered.forEachIndexed { index, item ->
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
                    background = rounded(color, if (sticky) 5 else 8)
                    elevation = dp(3).toFloat()

                    setOnClickListener {
                        currentMode = 0
                        showScreen()
                        buildDiary(content, item)
                    }
                }

                card.addView(
                    TextView(this).apply {
                        text = "${formatDateWithWeekday(item.date)} · ${item.mood}"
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
            cardsArea.addView(horizontal, LinearLayout.LayoutParams(-1, -2))
        }

        renderFilteredCards(searchQuery)

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) {
            }

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                searchQuery = s?.toString() ?: ""
                renderFilteredCards(searchQuery)
            }

            override fun afterTextChanged(s: Editable?) {
            }
        })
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

        val allSelected =
            photoUris.isNotEmpty() &&
                selectedPhotoUris.size == photoUris.size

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

        if (selectedPhotoUris.isNotEmpty()) {
            bar.addView(
                TextView(this).apply {
                    text = if (allSelected) "선택 해제" else "전체 선택"
                    textSize = 12f
                    gravity = Gravity.CENTER
                    setTextColor(ink)
                    setPadding(dp(11), dp(9), dp(11), dp(9))
                    background = softSilver(9)
                    elevation = dp(2).toFloat()
                    setOnClickListener {
                        if (allSelected) {
                            selectedPhotoUris.clear()
                        } else {
                            selectedPhotoUris.clear()
                            selectedPhotoUris.addAll(photoUris)
                        }
                        showScreen()
                    }
                },
                LinearLayout.LayoutParams(-2, -2).apply {
                    setMargins(0, 0, dp(6), 0)
                }
            )
        }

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
            val isSelected = selectedPhotoUris.contains(value)

            val frame = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    setColor(Color.rgb(255, 253, 246))
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), Color.rgb(216, 209, 194))
                }
                elevation = dp(3).toFloat()
                setPadding(dp(5), dp(5), dp(5), dp(5))
            }

            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = GradientDrawable().apply {
                    setColor(Color.rgb(244, 240, 229))
                    cornerRadius = dp(6).toFloat()
                }
                clipToOutline = true

                try {
                    setImageBitmap(loadCorrectedPhoto(value, 900))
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
            }

            frame.addView(
                image,
                FrameLayout.LayoutParams(-1, -1)
            )

            if (isSelected) {
                frame.foreground = ColorDrawable(0x55000000)
                frame.addView(
                    TextView(this).apply {
                        text = "✓"
                        textSize = 13f
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            setColor(accent)
                            shape = GradientDrawable.OVAL
                        }
                    },
                    FrameLayout.LayoutParams(
                        dp(22),
                        dp(22),
                        Gravity.TOP or Gravity.END
                    ).apply {
                        setMargins(0, dp(4), dp(4), 0)
                    }
                )
            }

            grid.addView(
                frame,
                android.widget.GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(125)
                    columnSpec = android.widget.GridLayout.spec(
                        android.widget.GridLayout.UNDEFINED,
                        1f
                    )
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            )
        }

        target.addView(grid)
    }

    private fun openPhotoPicker() {
        try {
            @Suppress("DEPRECATION")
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

    private fun publicDiaryDir(): File {
        val docsDir =
            Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOCUMENTS
            )
        return File(docsDir, "DAYFLOW-Diary").apply {
            if (!exists()) mkdirs()
        }
    }

    private fun publicDiaryEntriesFile(): File {
        return File(publicDiaryDir(), "entries.json")
    }

    private fun publicPhotoDir(): File {
        val picturesDir =
            Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES
            )
        return File(picturesDir, "DAYFLOW-Diary").apply {
            if (!exists()) mkdirs()
        }
    }

    private fun isImageFile(file: File): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        val name = file.name.lowercase(Locale.ROOT)
        return name.endsWith(".jpg") ||
            name.endsWith(".jpeg") ||
            name.endsWith(".png") ||
            name.endsWith(".webp") ||
            name.endsWith(".gif")
    }

    private fun promptReinstallRecovery() {
        AlertDialog.Builder(this)
            .setTitle("이전 일기 기록 복원")
            .setMessage(
                "이전에 작성한 일기 백업 파일(Documents/DAYFLOW-Diary/entries.json)이 기기에 남아 있습니다.\n\n" +
                    "안드로이드 보안 정책상 재설치 직후에는 기존 파일을 한 번 선택해 주셔야 일기가 바로 복원됩니다."
            )
            .setNegativeButton("나중에", null)
            .setPositiveButton("이전 일기 불러오기") { _, _ ->
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(
                        Intent.EXTRA_MIME_TYPES,
                        arrayOf("application/json", "text/plain", "application/zip")
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val initialUri = Uri.parse(
                            "content://com.android.externalstorage.documents/document/primary%3ADocuments%2FDAYFLOW-Diary"
                        )
                        putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
                    }
                }
                @Suppress("DEPRECATION")
                startActivityForResult(intent, REINSTALL_RECOVER_REQUEST)
            }
            .show()
    }

    private fun recoverEntriesFromDocumentUri(uri: Uri) {
        try {
            val fileName = uri.lastPathSegment?.lowercase(Locale.ROOT) ?: ""
            if (fileName.endsWith(".zip")) {
                restoreDiaryBackup(uri)
                return
            }

            val raw = contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
