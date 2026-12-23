package com.supermenpark.dayflowdiary

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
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
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.LinkedHashMap
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class MainActivity : FragmentActivity() {

    private val prefs by lazy { getSharedPreferences("my_diary", MODE_PRIVATE) }

    private val entries = mutableListOf<DiaryEntry>()
    private val photoUris = mutableListOf<String>()
    private val selectedPhotoUris = mutableSetOf<String>()
    private val entryPhotoUris = mutableListOf<String>()
    private val entryPhotoMap = LinkedHashMap<Long, MutableList<String>>()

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

    private var drawerTitleView: GoldShimmerTextView? = null
    private var lockTitleView: GoldShimmerTextView? = null
    private var weatherLocationListener: LocationListener? = null

    private var selectedId: Long? = null
    private var selectedMood = "차분함"
    private var searchQuery = ""
    private var currentMode = 0
    private var drawerOpen = false

    private var touchStartX = 0f
    private var touchStartY = 0f

    private var isAuthenticated = false
    private var authInProgress = false
    private var waitingAllFilesGrant = false
    private var pendingAuth = false
    private var externalFlowInProgress = false
    private var showingCrashReport = false

    private var lockCover: FrameLayout? = null
    private var biometricPrompt: BiometricPrompt? = null

    private var moodYear = Calendar.getInstance().get(Calendar.YEAR)

    private var bannerBitmap: Bitmap? = null
    private var bannerLoading = false

    private var draftTitle = ""
    private var draftBody = ""
    private var draftDate: String? = null

    private var listDialog: AlertDialog? = null

    private val moodOptions = listOf("차분함", "좋음", "설렘", "피곤함", "감사")

    private val paper = Color.rgb(255, 251, 240)
    private val pageBackground = Color.rgb(239, 233, 220)
    private val ink = Color.rgb(67, 55, 43)
    private val accent = Color.rgb(157, 124, 70)
    private val drawerColor = Color.rgb(57, 48, 37)
    private val drawerWidth = 284

    data class DiaryEntry(
        val id: Long,
        val date: String,
        val title: String,
        val body: String,
        val mood: String = "차분함"
    )

    private fun captureDraft() {
        if (::titleInput.isInitialized) draftTitle = titleInput.text.toString()
        if (::bodyInput.isInitialized) draftBody = bodyInput.text.toString()
        if (::dateText.isInitialized) draftDate = dateText.text.toString()
    }

    private fun loadEntryState(date: String) {
        val entry = entries.firstOrNull { it.date == date }
        selectedId = entry?.id
        selectedMood = entry?.mood ?: "차분함"
        draftDate = date
        draftTitle = entry?.title ?: ""
        draftBody = entry?.body ?: ""

        entryPhotoUris.clear()
        if (entry != null) {
            entryPhotoUris.addAll(entryPhotoMap[entry.id] ?: emptyList())
        }

        if (::titleInput.isInitialized) titleInput.setText(draftTitle)
        if (::bodyInput.isInitialized) bodyInput.setText(draftBody)
        if (::dateText.isInitialized) dateText.text = date
    }

    // 금빛 글자 애니메이션

    private class GoldShimmerTextView(context: Context) : TextView(context) {

        private val matrixMove = Matrix()
        private var goldShader: LinearGradient? = null

        init {
            typeface = Typeface.create("serif", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setShadowLayer(9f, 0f, 1f, Color.argb(175, 255, 205, 90))
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w <= 0) return

            val deepGold = Color.rgb(173, 119, 30)
            val gold = Color.rgb(226, 174, 63)
            val light = Color.rgb(255, 252, 220)

            goldShader = LinearGradient(
                0f, 0f, w.toFloat(), h * 0.5f,
                intArrayOf(deepGold, gold, light, gold, deepGold),
                floatArrayOf(0f, 0.38f, 0.5f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        override fun onDraw(canvas: Canvas) {
            val shader = goldShader
            if (shader != null) {
                val t = (android.os.SystemClock.uptimeMillis() % 2600L) / 2600f * 2f - 1f
                matrixMove.setTranslate(width * t, 0f)
                shader.setLocalMatrix(matrixMove)
                paint.shader = shader
            }
            super.onDraw(canvas)
            if (isAttachedToWindow) postInvalidateOnAnimation()
        }

        fun stopAnimation() {
            goldShader = null
            invalidate()
        }
    }

    // 금빛 테두리 애니메이션

    private class GoldBorderBox(
        context: Context,
        private val radiusPx: Float,
        private val strokePx: Float
    ) : FrameLayout(context) {

        private val borderPaint =
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = strokePx
            }

        private val rect = android.graphics.RectF()
        private val rotate = Matrix()
        private var sweep: android.graphics.SweepGradient? = null

        init {
            setWillNotDraw(false)
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w <= 0 || h <= 0) return

            val dark = Color.rgb(125, 82, 20)
            val gold = Color.rgb(232, 177, 63)
            val light = Color.rgb(255, 252, 214)

            sweep = android.graphics.SweepGradient(
                w / 2f, h / 2f,
                intArrayOf(dark, gold, light, gold, dark, dark),
                floatArrayOf(0f, 0.18f, 0.28f, 0.38f, 0.58f, 1f)
            )
            borderPaint.shader = sweep

            val half = strokePx / 2f
            rect.set(half, half, w - half, h - half)
        }

        override fun dispatchDraw(canvas: Canvas) {
            super.dispatchDraw(canvas)

            val angle = (android.os.SystemClock.uptimeMillis() % 3000L) / 3000f * 360f
            rotate.setRotate(angle, width / 2f, height / 2f)
            sweep?.setLocalMatrix(rotate)

            canvas.drawRoundRect(rect, radiusPx, radiusPx, borderPaint)

            if (isAttachedToWindow) postInvalidateOnAnimation()
        }
    }

    // 앱 시작

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val crashPrefs = getSharedPreferences("crash_log", MODE_PRIVATE)
        val savedCrash = crashPrefs.getString("trace", null)

        if (!savedCrash.isNullOrBlank()) {
            showingCrashReport = true
            showCrashReport(savedCrash)
            return
        }

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                crashPrefs.edit()
                    .putString("trace", error.stackTraceToString().take(3500))
                    .commit()
            } catch (_: Throwable) {
            }
            previousHandler?.uncaughtException(thread, error)
        }

        setContentView(FrameLayout(this).apply {
            setBackgroundColor(pageBackground)
        })

        try {
            loadEntries()
            loadPhotos()
            loadEntryPhotoMap()
        } catch (_: Throwable) {
        }

        pendingAuth = true
    }

    // 오류 화면

    private fun showCrashReport(trace: String) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(30, 80, 30, 30)
        }

        layout.addView(TextView(this).apply {
            text = "이전 실행에서 앱이 멈춘 원인입니다.\n이 화면을 캡처해서 보내주세요."
            textSize = 15f
            setTextColor(Color.BLACK)
            setPadding(0, 0, 0, 20)
        })

        layout.addView(Button(this).apply {
            text = "기록 지우고 앱 다시 시작"
            isAllCaps = false
            setOnClickListener {
                getSharedPreferences("crash_log", MODE_PRIVATE)
                    .edit().remove("trace").commit()
                recreate()
            }
        })

        val scroll = ScrollView(this)
        scroll.addView(TextView(this).apply {
            text = trace
            textSize = 11f
            setTextColor(Color.BLACK)
            setTextIsSelectable(true)
        })

        layout.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(layout)
    }

    private fun showErrorScreen(message: String) {
        setContentView(TextView(this).apply {
            text = message
            textSize = 14f
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.WHITE)
            setTextIsSelectable(true)
            setPadding(40, 100, 40, 40)
        })
    }

    // 잠금 화면

    private fun ensureLockCover(): FrameLayout {
        lockCover?.let { return it }

        val created = FrameLayout(this).apply {
            setBackgroundColor(pageBackground)
            isClickable = true
            isFocusable = true
            elevation = dp(100).toFloat()
        }

        if (::root.isInitialized && root.parent != null) {
            try {
                root.addView(created, FrameLayout.LayoutParams(-1, -1))
            } catch (_: Throwable) {
            }
        }

        lockCover = created
        return created
    }

    private fun showLockScreen(message: String, allowCredential: Boolean = false) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(pageBackground)
            setPadding(dp(30), dp(30), dp(30), dp(30))
        }

        val titleView = GoldShimmerTextView(this).apply {
            text = "DAYFLOW\nDiary"
            textSize = 28f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(24))
        }

        lockTitleView = titleView
        layout.addView(titleView)

        layout.addView(TextView(this).apply {
            text = message
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.GRAY)
            setPadding(0, 0, 0, dp(24))
        })

        layout.addView(Button(this).apply {
            text = "다시 인증하기"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = metallicOlive(10)
            elevation = dp(4).toFloat()
            setOnClickListener { startAuthentication() }
        }, LinearLayout.LayoutParams(-1, dp(52)))

        if (allowCredential) {
            layout.addView(Button(this).apply {
                text = "화면 잠금(PIN·패턴)으로 열기"
                isAllCaps = false
                setTextColor(ink)
                background = softSilver(10)
                elevation = dp(3).toFloat()
                setOnClickListener { startCredentialAuthentication() }
            }, LinearLayout.LayoutParams(-1, dp(52)).apply {
                setMargins(0, dp(12), 0, 0)
            })
        }

        if (::root.isInitialized && root.parent != null) {
            val cover = ensureLockCover()
            cover.removeAllViews()
            cover.addView(layout, FrameLayout.LayoutParams(-1, -1))
        } else {
            setContentView(layout)
        }
    }

    private fun openApp() {
        if (isAuthenticated) return

        isAuthenticated = true
        authInProgress = false

        try {
            showScreen()
        } catch (e: Throwable) {
            showErrorScreen("화면 오류\n$e\n\n" + e.stackTrace.take(8).joinToString("\n"))
            return
        }

        val waiting = try {
            ensureRuntimePermissions()
        } catch (_: Throwable) {
            false
        }

        if (!waiting) {
            window.decorView.post { startAutoRecovery(false) }
        }
    }

    private fun lockApp() {
        if (!isAuthenticated) return
        if (!::root.isInitialized || !root.isAttachedToWindow) return

        isAuthenticated = false
        authInProgress = false
        pendingAuth = true

        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(root.windowToken, 0)
        } catch (_: Throwable) {
        }

        ensureLockCover()
    }

    private fun unlockApp() {
        isAuthenticated = true
        authInProgress = false
        pendingAuth = false

        val cover = lockCover
        lockCover = null

        lockTitleView?.stopAnimation()
        lockTitleView = null

        if (cover != null && ::root.isInitialized) {
            try {
                root.removeView(cover)
            } catch (_: Throwable) {
            }
        }
    }

    // 지문 인증

    private fun startAuthentication() {
        if (isAuthenticated || authInProgress) return

        try {
            val manager = BiometricManager.from(this)
            val strongType = BiometricManager.Authenticators.BIOMETRIC_STRONG
            val weakType = BiometricManager.Authenticators.BIOMETRIC_WEAK

            if (manager.canAuthenticate(strongType) == BiometricManager.BIOMETRIC_SUCCESS) {
                authenticateWithBiometricPrompt(strongType, false)
                return
            }

            val weak = manager.canAuthenticate(weakType)

            if (weak == BiometricManager.BIOMETRIC_SUCCESS) {
                authenticateWithBiometricPrompt(weakType, false)
                return
            }

            val message = when (weak) {
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                    "이 기기는 생체 인증을 지원하지 않습니다."
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                    "생체 인증 장치를 사용할 수 없습니다.\n잠시 후 다시 시도해 주세요."
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                    "등록된 지문 또는 생체 정보가 없습니다.\n휴대전화 설정에서 지문을 먼저 등록해 주세요."
                BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                    "보안 업데이트가 필요합니다."
                BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED ->
                    "이 기기에서는 지원되는 생체 인증을 사용할 수 없습니다."
                else ->
                    "생체 인증을 사용할 수 없습니다.\n휴대전화 설정을 확인해 주세요."
            }

            val missing =
                weak == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ||
                    weak == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ||
                    weak == BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED

            showLockScreen(message, missing && canUseDeviceCredential())

        } catch (e: Throwable) {
            showLockScreen("생체 인증을 시작하지 못했습니다.\n" + e.javaClass.simpleName)
        }
    }

    private fun canUseDeviceCredential(): Boolean {
        return try {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                BiometricManager.from(this).canAuthenticate(
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                ) == BiometricManager.BIOMETRIC_SUCCESS
        } catch (_: Throwable) {
            false
        }
    }

    private fun startCredentialAuthentication() {
        if (isAuthenticated || authInProgress) return

        try {
            authenticateWithBiometricPrompt(
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                true
            )
        } catch (e: Throwable) {
            showLockScreen("인증을 시작하지 못했습니다.\n" + e.javaClass.simpleName)
        }
    }

    private fun authenticateWithBiometricPrompt(authenticators: Int, useCredential: Boolean) {
        val executor = ContextCompat.getMainExecutor(this)

        val callback = object : BiometricPrompt.AuthenticationCallback() {

            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                authInProgress = false
                if (lockCover != null) unlockApp() else openApp()
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                toast("지문을 다시 인식해 주세요.")
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                authInProgress = false

                if (isAuthenticated || isFinishing || isDestroyed) return

                showLockScreen(
                    when (errorCode) {
                        BiometricPrompt.ERROR_CANCELED,
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON ->
                            "인증이 취소되었습니다.\n일기를 열려면 다시 인증해 주세요."
                        BiometricPrompt.ERROR_LOCKOUT ->
                            "인증 시도가 많아 잠시 잠겼습니다.\n잠시 후 다시 시도해 주세요."
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
                            "생체 인증이 잠겼습니다.\n휴대전화 설정에서 생체 정보를 확인해 주세요."
                        else -> "생체 인증 오류\n$errString"
                    }
                )
            }
        }

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("DAYFLOW Diary 잠금")
            .setAllowedAuthenticators(authenticators)

        if (useCredential) {
            builder.setSubtitle("휴대전화 화면 잠금으로 인증해 주세요.")
        } else {
            builder.setSubtitle("등록된 지문으로 인증해 주세요.")
                .setDescription("본인 확인 후 일기장을 열 수 있습니다.")
                .setNegativeButtonText("취소")
        }

        val prompt = BiometricPrompt(this, executor, callback)
        biometricPrompt = prompt
        authInProgress = true

        try {
            prompt.authenticate(builder.build())
        } catch (e: Throwable) {
            authInProgress = false
            throw e
        }
    }

    // 앱 생명주기

    override fun onStart() {
        super.onStart()
        if (!isAuthenticated && !authInProgress && !showingCrashReport) {
            pendingAuth = true
        }
    }

    override fun onResume() {
        super.onResume()
        externalFlowInProgress = false

        if (waitingAllFilesGrant && isAuthenticated) {
            waitingAllFilesGrant = false
            try {
                if (hasAllFilesAccess() && !autoRecover()) {
                    toast("자동으로 찾은 이전 기록이 없습니다.\n백업 파일을 직접 선택해 주세요.")
                    openRecoveryFilePicker()
                }
            } catch (_: Throwable) {
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)

        if (hasFocus && pendingAuth && !isAuthenticated && !authInProgress &&
            !showingCrashReport && !isFinishing && !isDestroyed
        ) {
            pendingAuth = false
            startAuthentication()
        }
    }

    override fun onStop() {
        super.onStop()

        if (isAuthenticated && !externalFlowInProgress &&
            !isChangingConfigurations && !isFinishing
        ) {
            lockApp()
        }
    }

    override fun onDestroy() {
        removeWeatherLocationUpdates()
        drawerTitleView?.stopAnimation()
        lockTitleView?.stopAnimation()
        biometricPrompt = null
        lockCover = null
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
                    } else if (drawerOpen && dx < 0 && touchStartX < dp(drawerWidth + 50)) {
                        closeDrawer()
                    }
                }
            }
        }

        return super.dispatchTouchEvent(event)
    }

    // 권한 및 자동 복원

    private fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            Environment.isExternalStorageManager()

    private fun ensureRuntimePermissions(): Boolean {
        val needed = mutableListOf<String>()

        if (!hasLocationPermission()) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            listOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ).forEach {
                if (checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(it)
                }
            }
        }

        if (needed.isEmpty()) return false

        externalFlowInProgress = true
        requestPermissions(needed.toTypedArray(), LOCATION_PERMISSION_REQUEST)
        return true
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        externalFlowInProgress = false

        if (requestCode != LOCATION_PERMISSION_REQUEST || !isAuthenticated) return

        try {
            refreshLocationWeather()
        } catch (_: Throwable) {
        }

        startAutoRecovery(false)
    }

    private fun normalizeEntriesJson(raw: String): String {
        val trimmed = raw.trim()

        return if (trimmed.startsWith("{")) {
            JSONObject(trimmed).optJSONArray("entries")?.toString() ?: "[]"
        } else {
            trimmed
        }
    }

    private fun findLatestBackupZip(): File? {
        val dirs = listOfNotNull(
            try { publicDiaryDir() } catch (_: Exception) { null },
            try {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            } catch (_: Exception) { null }
        )

        return dirs.flatMap { dir ->
            dir.listFiles()?.filter { file ->
                val name = file.name.lowercase(Locale.ROOT)
                file.isFile && file.length() > 0L &&
                    name.endsWith(".zip") && name.contains("dayflow")
            } ?: emptyList()
        }.maxByOrNull { it.lastModified() }
    }

    private fun autoRecover(): Boolean {
        var recovered = false

        if (entries.isEmpty()) {
            val raw = readEntriesFromPublicStorage()

            if (!raw.isNullOrBlank()) {
                try {
                    parseEntriesJson(normalizeEntriesJson(raw))
                    if (entries.isNotEmpty()) {
                        persistEntries()
                        recovered = true
                    }
                } catch (_: Exception) {
                    entries.clear()
                }
            }
        }

        if (entries.isEmpty()) {
            val zip = findLatestBackupZip()
            if (zip != null && restoreDiaryBackup(Uri.fromFile(zip), silent = true)) {
                recovered = true
            }
        }

        val before = photoUris.size
        try {
            loadPhotos()
            loadEntryPhotoMap()
        } catch (_: Exception) {
        }

        if (photoUris.size > before) recovered = true

        if (recovered) {
            draftDate = null
            showScreen()
            toast("이전 일기 ${entries.size}개와 사진 ${photoUris.size}장을 복원했습니다.")
        }

        return recovered
    }

    private fun startAutoRecovery(force: Boolean) {
        try {
            if (autoRecover()) return
            if (!force) {
                if (entries.isNotEmpty()) return
                if (prefs.getBoolean("recovery_prompt_done", false)) return
            }
            showRecoveryChoiceDialog()
        } catch (_: Throwable) {
        }
    }

    private fun showRecoveryChoiceDialog() {
        prefs.edit().putBoolean("recovery_prompt_done", true).apply()

        val builder = AlertDialog.Builder(this).setTitle("이전 일기 가져오기")

        if (!hasAllFilesAccess()) {
            builder.setMessage(
                "앱을 다시 설치하셨다면 이전 일기와 사진을 자동으로 찾아올 수 있어요.\n\n" +
                    "다음 화면에서 'DAYFLOW Diary'의 파일 접근을 허용하고 돌아오면 바로 복원됩니다."
            )
                .setPositiveButton("자동으로 찾기") { _, _ -> openAllFilesSettings() }
                .setNeutralButton("파일 직접 선택") { _, _ -> openRecoveryFilePicker() }
        } else {
            builder.setMessage(
                "자동으로 찾을 수 있는 이전 기록이 없습니다.\n" +
                    "백업 파일(ZIP 또는 JSON)이 있다면 직접 선택해 불러올 수 있어요."
            )
                .setPositiveButton("파일 선택") { _, _ -> openRecoveryFilePicker() }
        }

        builder.setNegativeButton("나중에", null).show()
    }

    private fun openAllFilesSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

        waitingAllFilesGrant = true
        externalFlowInProgress = true

        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            } catch (_: Exception) {
                waitingAllFilesGrant = false
                externalFlowInProgress = false
                toast("설정 화면을 열 수 없습니다. 파일 직접 선택을 이용해 주세요.")
            }
        }
    }

    private fun openRecoveryFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("application/json", "text/plain", "application/zip")
            )
            putExtra(
                DocumentsContract.EXTRA_INITIAL_URI,
                Uri.parse(
                    "content://com.android.externalstorage.documents/" +
                        "document/primary%3ADocuments%2FDAYFLOW-Diary"
                )
            )
        }

        launch(intent, REINSTALL_RECOVER_REQUEST)
    }    // 메인 화면 구성

    private fun showScreen() {
        drawerOpen = false

        root = FrameLayout(this).apply {
            setBackgroundColor(pageBackground)
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageBackground)
        }

        val scroll = ScrollView(this).apply {
            tag = "main_scroll"
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(content, ViewGroup.LayoutParams(-1, -2))
        }

        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))

        scrim = View(this).apply {
            setBackgroundColor(Color.argb(110, 0, 0, 0))
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }

        root.addView(scrim, FrameLayout.LayoutParams(-1, -1))

        drawerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(drawerColor)
            elevation = dp(18).toFloat()
            visibility = View.GONE
            isClickable = true
        }

        root.addView(
            drawerPanel,
            FrameLayout.LayoutParams(dp(drawerWidth), -1, Gravity.START)
        )

        setContentView(root)
        buildDrawer()

        if (draftDate == null) loadEntryState(today())

        buildDiary()

        if (lockCover != null) unlockApp()
    }

    private fun scrollMainToTop() {
        if (!::root.isInitialized) return
        val sv = root.findViewWithTag<ScrollView>("main_scroll") ?: return
        sv.post { sv.smoothScrollTo(0, 0) }
    }

    // 저장 버튼을 일기 작성 영역 바로 아래에 배치하고,
    // 기분 기록 달력은 그 아래에 표시합니다.
    private fun buildDiary() {
        captureDraft()
        content.removeAllViews()

        content.addView(buildTopBar(), LinearLayout.LayoutParams(-1, dp(58)))
        content.addView(bannerCard(), marginParams(16, 8, 16, 12))
        content.addView(todayHeading(), marginParams(18, 8, 18, 12))
        content.addView(dateSelector(), marginParams(16, 4, 16, 12))
        content.addView(diaryEditor(), marginParams(16, 4, 16, 12))

        content.addView(bottomActions(), marginParams(16, 4, 16, 18))

        memoryCard()?.let {
            content.addView(it, marginParams(16, 4, 16, 12))
        }

        content.addView(moodYearCard(), marginParams(16, 4, 16, 18))

        refreshLocationWeather()
    }

    // 상단 메뉴

    private fun buildTopBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), 0, dp(18), 0)
            setBackgroundColor(paper)
        }

        menuHandle = TextView(this).apply {
            text = "☰"
            textSize = 25f
            setTextColor(ink)
            gravity = Gravity.CENTER
            setOnClickListener { openDrawer() }
        }

        bar.addView(menuHandle, LinearLayout.LayoutParams(dp(48), -1))

        bar.addView(
            TextView(this).apply {
                text = "DAYFLOW Diary"
                textSize = 19f
                typeface = Typeface.create("serif", Typeface.BOLD)
                setTextColor(ink)
                gravity = Gravity.CENTER_VERTICAL
            },
            LinearLayout.LayoutParams(0, -1, 1f)
        )

        bar.addView(
            TextView(this).apply {
                text = "⌕"
                textSize = 29f
                setTextColor(accent)
                gravity = Gravity.CENTER
                setOnClickListener { showSearchDialog() }
            },
            LinearLayout.LayoutParams(dp(42), -1)
        )

        return bar
    }

    // 서랍 메뉴: 올리브 + 금빛의 고급스러운 세로 메뉴

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun buildDrawer() {
        drawerPanel.removeAllViews()

        val gold = Color.rgb(212, 184, 124)
        val ivory = Color.rgb(247, 241, 226)
        val muted = Color.rgb(184, 174, 148)

        drawerPanel.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(61, 69, 48), Color.rgb(40, 46, 32))
        ).apply {
            setStroke(dp(1), withAlpha(gold, 150))
        }

        // 머리: 금빛 제목 + 장식선
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(40), dp(18), dp(14))
        }

        val titleView = GoldShimmerTextView(this).apply {
            text = "DAYFLOW\nDiary"
            textSize = 25f
            gravity = Gravity.CENTER
        }
        drawerTitleView = titleView
        header.addView(titleView, LinearLayout.LayoutParams(-1, dp(82)))

        header.addView(
            TextView(this).apply {
                text = "나만의 하루를 기록하는 공간"
                textSize = 11f
                letterSpacing = 0.08f
                setTextColor(muted)
                gravity = Gravity.CENTER
            }
        )

        fun hairline(): View {
            val v = View(this)
            v.setBackgroundColor(withAlpha(gold, 130))
            return v
        }

        val ornament = LinearLayout(this)
        ornament.orientation = LinearLayout.HORIZONTAL
        ornament.gravity = Gravity.CENTER_VERTICAL
        ornament.setPadding(dp(20), dp(16), dp(20), 0)
        ornament.addView(hairline(), LinearLayout.LayoutParams(0, dp(1), 1f))

        val diamond = TextView(this)
        diamond.text = "◆"
        diamond.textSize = 9f
        diamond.setTextColor(gold)
        diamond.setPadding(dp(10), 0, dp(10), 0)
        ornament.addView(diamond)

        ornament.addView(hairline(), LinearLayout.LayoutParams(0, dp(1), 1f))
        header.addView(ornament, LinearLayout.LayoutParams(-1, -2))

        drawerPanel.addView(header)

        // 메뉴 목록 (작은 화면에서는 스크롤)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(12), dp(2), dp(12), dp(12))

        fun group(title: String) {
            list.addView(drawerGroupTitle(title, gold))
        }

        fun item(icon: String, title: String, desc: String, action: () -> Unit) {
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.setMargins(0, dp(4), 0, dp(4))
            list.addView(
                drawerItem(icon, title, desc, gold, ivory, muted) {
                    closeDrawer()
                    action()
                },
                lp
            )
        }

        group("기록")
        item("✍", "일기 쓰기", "오늘의 하루를 적어요") { showDiaryHome() }
        item("📖", "기록 보기", "지난 일기를 한눈에") { showRecordList() }

        group("모아보기")
        item("📝", "세로 메모지", "일기를 메모지로 봐요") { showMemoCollection(true) }
        item("📌", "포스트잇", "색색의 메모로 봐요") { showMemoCollection(false) }
        item("🖼", "사진첩", "일기에 담은 사진들") { showPhotoAlbum() }
        item("🎞", "동영상", "영상을 골라 봐요") { openVideoGallery() }

        group("관리")
        item("💾", "백업 · 복원", "소중한 기록을 지켜요") { showBackupRestoreDialog() }

        val scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(list)
        drawerPanel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // 바닥
        val footer = LinearLayout(this)
        footer.orientation = LinearLayout.VERTICAL
        footer.gravity = Gravity.CENTER
        footer.setPadding(dp(16), dp(10), dp(16), dp(22))

        val lockLine = TextView(this)
        lockLine.text = "🔒 지문으로 보호되는 일기장"
        lockLine.textSize = 10.5f
        lockLine.setTextColor(withAlpha(gold, 210))
        lockLine.gravity = Gravity.CENTER
        footer.addView(lockLine)

        val brandLine = TextView(this)
        brandLine.text = "DAYFLOW Diary  ·  Private Journal"
        brandLine.textSize = 9f
        brandLine.letterSpacing = 0.04f
        brandLine.setTextColor(muted)
        brandLine.gravity = Gravity.CENTER
        brandLine.setPadding(0, dp(4), 0, 0)
        footer.addView(brandLine)

        drawerPanel.addView(footer)
    }

    private fun drawerGroupTitle(label: String, gold: Int): View {
        val v = TextView(this)
        v.text = label
        v.textSize = 10.5f
        v.letterSpacing = 0.18f
        v.typeface = Typeface.DEFAULT_BOLD
        v.setTextColor(withAlpha(gold, 190))
        v.setPadding(dp(8), dp(14), 0, dp(4))
        return v
    }

    // 금테 동그라미 아이콘 + 이름 + 설명이 있는 메뉴 한 칸
    private fun drawerItem(
        icon: String,
        title: String,
        desc: String,
        gold: Int,
        ivory: Int,
        muted: Int,
        onClick: () -> Unit
    ): View {
        val base = GradientDrawable()
        base.cornerRadius = dp(14).toFloat()
        base.setColor(Color.argb(38, 255, 248, 225))
        base.setStroke(dp(1), withAlpha(gold, 70))

        val mask = GradientDrawable()
        mask.cornerRadius = dp(14).toFloat()
        mask.setColor(Color.WHITE)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(10), dp(9), dp(10), dp(9))
        row.isClickable = true
        row.isFocusable = true
        row.background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(withAlpha(gold, 70)),
            base,
            mask
        )
        row.setOnClickListener { onClick() }

        val ring = GradientDrawable()
        ring.shape = GradientDrawable.OVAL
        ring.setColor(Color.argb(60, 0, 0, 0))
        ring.setStroke(dp(1), withAlpha(gold, 200))

        val badge = TextView(this)
        badge.text = icon
        badge.textSize = 17f
        badge.gravity = Gravity.CENTER
        badge.background = ring
        val blp = LinearLayout.LayoutParams(dp(40), dp(40))
        blp.rightMargin = dp(12)
        row.addView(badge, blp)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL

        val name = TextView(this)
        name.text = title
        name.textSize = 14.5f
        name.typeface = Typeface.DEFAULT_BOLD
        name.setTextColor(ivory)
        col.addView(name)

        val sub = TextView(this)
        sub.text = desc
        sub.textSize = 10.5f
        sub.setTextColor(muted)
        sub.setPadding(0, dp(2), 0, 0)
        col.addView(sub)

        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))

        val chevron = TextView(this)
        chevron.text = "›"
        chevron.textSize = 20f
        chevron.setTextColor(withAlpha(gold, 200))
        row.addView(chevron)

        return row
    }

    private fun openDrawer() {
        if (drawerOpen) return

        drawerOpen = true
        scrim.visibility = View.VISIBLE
        drawerPanel.visibility = View.VISIBLE
        drawerPanel.translationX = -dp(drawerWidth).toFloat()

        drawerPanel.animate().translationX(0f).setDuration(220).start()
    }

    private fun closeDrawer() {
        if (!drawerOpen) return

        drawerOpen = false

        drawerPanel.animate()
            .translationX(-dp(drawerWidth).toFloat())
            .setDuration(180)
            .withEndAction {
                drawerPanel.visibility = View.GONE
                scrim.visibility = View.GONE
            }
            .start()
    }

    private fun showDiaryHome() {
        currentMode = 0
        buildDiary()
    }

    // 상단 자연 배경 배너

    private fun bannerCard(): View {
        val frame = FrameLayout(this).apply {
            background = rounded(Color.rgb(75, 79, 58), 18)
            clipToOutline = true
            minimumHeight = dp(150)
        }

        val backgroundImage = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.rgb(75, 79, 58))
            bannerBitmap?.let { setImageBitmap(it) }
        }

        frame.addView(backgroundImage, FrameLayout.LayoutParams(-1, -1))

        val shade = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.argb(90, 20, 28, 18),
                    Color.argb(155, 25, 29, 19)
                )
            )
        }

        frame.addView(shade, FrameLayout.LayoutParams(-1, -1))

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }

        val quote = prefs.getString(
            "daily_quote",
            "오늘도 나만의 속도로,\n천천히 걸어가면 충분합니다."
        ) ?: "오늘도 나만의 속도로,\n천천히 걸어가면 충분합니다."

        box.addView(
            TextView(this).apply {
                text = "A QUIET MOMENT"
                textSize = 10f
                letterSpacing = 0.2f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(226, 199, 143))
            }
        )

        box.addView(
            TextView(this).apply {
                text = quote
                textSize = 17f
                gravity = Gravity.CENTER
                typeface = Typeface.create("serif", Typeface.NORMAL)
                setTextColor(Color.rgb(255, 249, 231))
                setPadding(0, dp(12), 0, dp(10))
            }
        )

        val weather = TextView(this).apply {
            text = lastWeatherText ?: "날씨 정보를 확인하고 있어요."
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(226, 216, 188))
        }

        diaryWeatherText = weather
        box.addView(weather)

        frame.addView(box, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))

        loadBannerImage(backgroundImage)

        return frame
    }

    private fun loadBannerImage(target: ImageView) {
        bannerBitmap?.let {
            target.setImageBitmap(it)
            return
        }

        if (bannerLoading) return
        bannerLoading = true

        Thread {
            var connection: HttpURLConnection? = null

            try {
                val imageUrl = URL(
                    "https://images.unsplash.com/" +
                        "photo-1441974231531-c6227db76b6e" +
                        "?auto=format&fit=crop&w=1200&q=85"
                )

                connection = imageUrl.openConnection() as HttpURLConnection
                connection.connectTimeout = 7000
                connection.readTimeout = 7000
                connection.doInput = true
                connection.connect()

                val bitmap = connection.inputStream.use {
                    BitmapFactory.decodeStream(it)
                }

                if (bitmap != null) {
                    bannerBitmap = bitmap

                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && target.isAttachedToWindow) {
                            target.setImageBitmap(bitmap)
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                connection?.disconnect()
                bannerLoading = false
            }
        }.start()
    }

    // TODAY'S DIARY

    private fun todayHeading(): View {
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(8))
        }

        heading.addView(
            GoldShimmerTextView(this).apply {
                text = "TODAY'S DIARY"
                textSize = 22f
                gravity = Gravity.CENTER
                letterSpacing = 0.13f
            }
        )

        heading.addView(
            TextView(this).apply {
                text = "나의 하루를 기록합니다"
                textSize = 11f
                setTextColor(Color.rgb(137, 119, 89))
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            }
        )

        return heading
    }

    // 날짜 선택

    private fun dateSelector(): View {
        val box = GoldBorderBox(this, dp(13).toFloat(), dp(2).toFloat()).apply {
            background = rounded(paper, 13)
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(14), 0)
        }

        dateText = TextView(this).apply {
            text = draftDate ?: today()
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            gravity = Gravity.CENTER_VERTICAL
        }

        row.addView(
            TextView(this).apply {
                text = "▣"
                textSize = 18f
                setTextColor(accent)
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(dp(35), dp(52))
        )

        row.addView(dateText, LinearLayout.LayoutParams(0, dp(52), 1f))

        row.addView(
            TextView(this).apply {
                text = "날짜 변경  ›"
                textSize = 12f
                setTextColor(accent)
                gravity = Gravity.CENTER
                setOnClickListener { showDatePicker() }
            }
        )

        box.addView(row, FrameLayout.LayoutParams(-1, -1))
        box.setOnClickListener { showDatePicker() }

        return box
    }

    // 연·월·일 날짜 휠 선택

    private fun showDatePicker() {
        val parts = dateText.text.toString().split("-")
        val cal = Calendar.getInstance()

        val initialYear = parts.getOrNull(0)?.toIntOrNull() ?: cal.get(Calendar.YEAR)
        val initialMonth = parts.getOrNull(1)?.toIntOrNull() ?: (cal.get(Calendar.MONTH) + 1)
        val initialDay = parts.getOrNull(2)?.toIntOrNull() ?: cal.get(Calendar.DAY_OF_MONTH)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(paper, 14)
        }

        panel.addView(
            TextView(this).apply {
                text = "기록할 날짜를 선택하세요"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(ink)
                setPadding(0, dp(4), 0, dp(10))
            }
        )

        val wheelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        fun makeWheel(min: Int, max: Int, value: Int, suffix: String): NumberPicker {
            return NumberPicker(this).apply {
                minValue = min
                maxValue = max
                this.value = value.coerceIn(min, max)
                wrapSelectorWheel = true
                descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
                setFormatter { number ->
                    String.format(Locale.KOREA, "%02d$suffix", number)
                }
            }
        }

        val yearPicker = makeWheel(1900, 2100, initialYear, "년")
        val monthPicker = makeWheel(1, 12, initialMonth, "월")
        val dayPicker = makeWheel(1, 31, initialDay, "일")

        fun updateDayRange() {
            val selectedCalendar = Calendar.getInstance().apply {
                set(Calendar.YEAR, yearPicker.value)
                set(Calendar.MONTH, monthPicker.value - 1)
                set(Calendar.DAY_OF_MONTH, 1)
            }

            val maxDay = selectedCalendar.getActualMaximum(Calendar.DAY_OF_MONTH)
            val oldDay = dayPicker.value
            dayPicker.maxValue = maxDay
            dayPicker.value = oldDay.coerceAtMost(maxDay)
        }

        updateDayRange()

        yearPicker.setOnValueChangedListener { _, _, _ -> updateDayRange() }
        monthPicker.setOnValueChangedListener { _, _, _ -> updateDayRange() }

        wheelRow.addView(yearPicker, LinearLayout.LayoutParams(0, dp(145), 1.35f))
        wheelRow.addView(monthPicker, LinearLayout.LayoutParams(0, dp(145), 1f))
        wheelRow.addView(dayPicker, LinearLayout.LayoutParams(0, dp(145), 1f))

        panel.addView(wheelRow)

        AlertDialog.Builder(this)
            .setTitle("날짜 선택")
            .setView(panel)
            .setPositiveButton("선택 완료") { _, _ ->
                val selected = String.format(
                    Locale.KOREA,
                    "%04d-%02d-%02d",
                    yearPicker.value,
                    monthPicker.value,
                    dayPicker.value
                )
                loadEntryForDate(selected)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // 일기 작성 영역

    private fun diaryEditor(): View {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(paper, 15)
            setPadding(dp(14), dp(14), dp(14), dp(16))
            elevation = dp(2).toFloat()
        }

        outer.addView(
            TextView(this).apply {
                text = "오늘의 기분"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
                setPadding(0, 0, 0, dp(10))
            }
        )

        outer.addView(buildMoodSelector())

        outer.addView(
            TextView(this).apply {
                text = "제목"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
                setPadding(0, dp(18), 0, dp(8))
            }
        )

        val titleFrame = GoldBorderBox(this, dp(10).toFloat(), dp(2.5f).toFloat()).apply {
            background = rounded(Color.WHITE, 10)
        }

        titleInput = EditText(this).apply {
            setText(draftTitle)
            hint = "오늘을 한 문장으로 남겨보세요."
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(Color.rgb(173, 163, 145))
            background = ColorDrawable(Color.TRANSPARENT)
            setSingleLine(true)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        titleFrame.addView(titleInput, FrameLayout.LayoutParams(-1, dp(52)))
        outer.addView(titleFrame, LinearLayout.LayoutParams(-1, dp(56)))

        outer.addView(
            TextView(this).apply {
                text = "오늘의 이야기"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
                setPadding(0, dp(18), 0, dp(8))
            }
        )

        val bodyFrame = GoldBorderBox(this, dp(12).toFloat(), dp(2).toFloat()).apply {
            background = rounded(Color.WHITE, 12)
        }

        bodyInput = EditText(this).apply {
            setText(draftBody)
            hint = "오늘 있었던 일과 마음을 자유롭게 적어보세요."
            textSize = 14f
            gravity = Gravity.TOP
            minLines = 9
            setTextColor(ink)
            setHintTextColor(Color.rgb(173, 163, 145))
            background = ColorDrawable(Color.TRANSPARENT)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        bodyFrame.addView(bodyInput, FrameLayout.LayoutParams(-1, -1))
        outer.addView(bodyFrame, LinearLayout.LayoutParams(-1, dp(230)))

        outer.addView(
            TextView(this).apply {
                text = "사진 첨부"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
                setPadding(0, dp(18), 0, dp(8))
            }
        )

        outer.addView(buildPhotoAttachRow())

        return outer
    }

    private fun buildMoodSelector(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        moodOptions.forEach { mood ->
            val button = TextView(this).apply {
                text = mood
                textSize = 11f
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(10), dp(5), dp(10))
                setTextColor(if (selectedMood == mood) Color.WHITE else ink)
                background = rounded(
                    if (selectedMood == mood) Color.rgb(113, 104, 72)
                    else Color.rgb(243, 239, 226),
                    10
                )

                setOnClickListener {
                    selectedMood = mood
                    buildDiary()
                }
            }

            row.addView(
                button,
                LinearLayout.LayoutParams(0, dp(39), 1f).apply {
                    setMargins(dp(2), 0, dp(2), 0)
                }
            )
        }

        return row
    }

    // 사진 첨부 및 미리보기

    private fun buildPhotoAttachRow(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        actionRow.addView(
            TextView(this).apply {
                text = "＋ 사진 선택"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = metallicOlive(9)
                setPadding(dp(16), dp(10), dp(16), dp(10))
                setOnClickListener { openPhotoPicker() }
            }
        )

        actionRow.addView(
            TextView(this).apply {
                text = "  ${entryPhotoUris.size}장 첨부됨"
                textSize = 11f
                setTextColor(Color.GRAY)
                gravity = Gravity.CENTER_VERTICAL
            }
        )

        column.addView(actionRow)

        if (entryPhotoUris.isEmpty()) return column

        column.addView(
            TextView(this).apply {
                text = "누르면 크게 보고, 길게 누르면 뺄 수 있어요"
                textSize = 10.5f
                setTextColor(Color.rgb(150, 138, 118))
                setPadding(0, dp(8), 0, 0)
            }
        )

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        entryPhotoUris.toList().forEach { value ->
            val thumb = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded(Color.WHITE, 10)
                clipToOutline = true

                val bmp = decodeThumb(value, dp(120))
                if (bmp != null) setImageBitmap(bmp)

                setOnClickListener { showPhotoDetail(Uri.parse(value)) }

                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage("이 일기에서 사진을 뺄까요?\n(사진첩에는 남아 있어요)")
                        .setNegativeButton("취소", null)
                        .setPositiveButton("빼기") { _, _ ->
                            entryPhotoUris.remove(value)
                            selectedId?.let {
                                entryPhotoMap[it] = entryPhotoUris.distinct().toMutableList()
                                saveEntryPhotoMap()
                            }
                            buildDiary()
                        }
                        .show()
                    true
                }
            }

            strip.addView(
                thumb,
                LinearLayout.LayoutParams(dp(118), dp(118)).apply {
                    setMargins(0, dp(10), dp(10), 0)
                }
            )
        }

        column.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(strip)
            },
            LinearLayout.LayoutParams(-1, -2)
        )

        return column
    }

    private fun loadEntryForDate(date: String) {
        loadEntryState(date)
        buildDiary()
    }

    // 일기 저장
    // 저장이 완료되면 제목과 본문만 비우고,
    // 사진 연결 및 저장된 기록은 그대로 보존합니다.

    private fun saveDiary() {
        val date = dateText.text.toString()
        val title = titleInput.text.toString().trim()
        val body = bodyInput.text.toString().trim()

        if (title.isBlank() && body.isBlank() && entryPhotoUris.isEmpty()) {
            toast("제목이나 내용 또는 사진을 첨부해 주세요.")
            return
        }

        val id = selectedId ?: System.currentTimeMillis()

        val existingIndex = entries.indexOfFirst {
            it.id == id || it.date == date
        }

        val finalId =
            if (existingIndex >= 0) entries[existingIndex].id else id

        val entry = DiaryEntry(
            id = finalId,
            date = date,
            title = title,
            body = body,
            mood = selectedMood
        )

        if (existingIndex >= 0) {
            entries[existingIndex] = entry
        } else {
            entries.add(entry)
        }

        selectedId = finalId

        // 현재 일기에 연결된 사진은 유지
        entryPhotoMap[finalId] =
            entryPhotoUris.distinct().toMutableList()

        saveEntryPhotoMap()
        persistEntries()

        // 화면 재구성 전에 임시 입력 내용도 비움
        draftTitle = ""
        draftBody = ""
        draftDate = date

        titleInput.setText("")
        bodyInput.setText("")

        toast("일기를 저장했습니다. 새로운 내용을 작성할 수 있습니다.")

        buildDiary()
    }

    // 하단 저장 버튼

    private fun bottomActions(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        column.addView(
            Button(this).apply {
                text = "일기 저장"
                textSize = 15f
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = metallicOlive(12)
                elevation = dp(5).toFloat()
                setOnClickListener { saveDiary() }
            },
            LinearLayout.LayoutParams(-1, dp(54))
        )

        column.addView(
            Button(this).apply {
                text = "일기 목록 보기"
                textSize = 14f
                isAllCaps = false
                setTextColor(ink)
                background = softSilver(12)
                elevation = dp(3).toFloat()
                setOnClickListener { showRecordList() }
            },
            LinearLayout.LayoutParams(-1, dp(50)).apply {
                setMargins(0, dp(10), 0, 0)
            }
        )

        return column
    }

    // 지난 오늘의 기록

    private fun memoryCard(): View? {
        val now = today()

        val monthDay = try {
            now.substring(5)
        } catch (_: Exception) {
            return null
        }

        val memory = entries
            .filter { it.date.endsWith(monthDay) && it.date != now }
            .maxByOrNull { it.date } ?: return null

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.rgb(247, 242, 228), 14)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        box.addView(
            TextView(this).apply {
                text = "지난 오늘의 기록"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accent)
            }
        )

        box.addView(
            TextView(this).apply {
                text = memory.date
                textSize = 11f
                setTextColor(Color.GRAY)
                setPadding(0, dp(8), 0, dp(5))
            }
        )

        box.addView(
            TextView(this).apply {
                text = memory.title.ifBlank { memory.body.take(90) }
                textSize = 14f
                setTextColor(ink)
            }
        )

        box.setOnClickListener {
            loadEntryState(memory.date)
            buildDiary()
            scrollMainToTop()
        }

        return box
    }

    // 기분 달력

    private fun moodColor(mood: String): Int {
        return when (mood) {
            "좋음" -> Color.rgb(185, 155, 94)
            "설렘" -> Color.rgb(204, 145, 91)
            "피곤함" -> Color.rgb(151, 143, 128)
            "감사" -> Color.rgb(119, 133, 91)
            else -> Color.rgb(170, 162, 132)
        }
    }

    // 연·월 선택

    private fun showMoodYearPicker() {
        val cal = Calendar.getInstance()

        val yearPicker = NumberPicker(this).apply {
            minValue = 1950
            maxValue = 2100
            value = moodYear.coerceIn(1950, 2100)
            wrapSelectorWheel = false
            setFormatter { "${it}년" }
        }

        val monthPicker = NumberPicker(this).apply {
            minValue = 1
            maxValue = 12
            value = cal.get(Calendar.MONTH) + 1
            wrapSelectorWheel = true
            setFormatter { "${it}월" }
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(4))
            addView(yearPicker, LinearLayout.LayoutParams(0, dp(145), 1.3f))
            addView(monthPicker, LinearLayout.LayoutParams(0, dp(145), 1f))
        }

        AlertDialog.Builder(this)
            .setTitle("연·월 선택")
            .setView(row)
            .setPositiveButton("이동") { _, _ ->
                moodYear = yearPicker.value
                val month = monthPicker.value - 1
                buildDiary()

                content.post {
                    val sv = content.findViewWithTag<ScrollView>("mood_scroll")
                    val target = content.findViewWithTag<View>("mood_month_$month")
                    if (sv != null && target != null) {
                        sv.smoothScrollTo(0, target.top)
                    }
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun moodYearCard(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(paper, 14)
            setPadding(dp(14), dp(16), dp(14), dp(16))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(
            TextView(this).apply {
                text = "나의 기분 기록"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
            },
            LinearLayout.LayoutParams(0, dp(35), 1f)
        )

        header.addView(
            TextView(this).apply {
                text = "‹"
                textSize = 25f
                setTextColor(accent)
                gravity = Gravity.CENTER
                setOnClickListener {
                    moodYear--
                    buildDiary()
                }
            },
            LinearLayout.LayoutParams(dp(35), dp(35))
        )

        header.addView(
            TextView(this).apply {
                text = "$moodYear 년 ▾"
                textSize = 13f
                setTextColor(ink)
                gravity = Gravity.CENTER
                setPadding(dp(8), 0, dp(8), 0)
                background = rounded(Color.rgb(243, 239, 226), 9)
                setOnClickListener { showMoodYearPicker() }
            },
            LinearLayout.LayoutParams(-2, dp(35))
        )

        header.addView(
            TextView(this).apply {
                text = "›"
                textSize = 25f
                setTextColor(accent)
                gravity = Gravity.CENTER
                setOnClickListener {
                    moodYear++
                    buildDiary()
                }
            },
            LinearLayout.LayoutParams(dp(35), dp(35))
        )

        box.addView(header)

        var lastY = 0f

        val monthScroll = ScrollView(this).apply {
            tag = "mood_scroll"
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_NEVER

            setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        lastY = ev.y
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val movingUp = ev.y - lastY < 0
                        lastY = ev.y
                        val canScroll =
                            if (movingUp) v.canScrollVertically(1)
                            else v.canScrollVertically(-1)
                        v.parent?.requestDisallowInterceptTouchEvent(canScroll)
                    }
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL ->
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }

        val monthsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }

        for (month in 0..11) {
            val monthView = buildMonthCalendar(month)
            monthView.tag = "mood_month_$month"
            monthsContainer.addView(
                monthView,
                LinearLayout.LayoutParams(-1, -2).apply {
                    setMargins(0, 0, 0, dp(14))
                }
            )
        }

        monthScroll.addView(monthsContainer, ViewGroup.LayoutParams(-1, -2))
        box.addView(monthScroll, LinearLayout.LayoutParams(-1, dp(620)))

        monthsContainer.post {
            var h = monthsContainer.paddingTop
            for (i in 0 until minOf(3, monthsContainer.childCount)) {
                val c = monthsContainer.getChildAt(i)
                val lp = c.layoutParams as LinearLayout.LayoutParams
                h += c.height + lp.bottomMargin
            }
            val cap = (resources.displayMetrics.heightPixels * 0.8f).toInt()
            if (h > 0) {
                val params = monthScroll.layoutParams
                params.height = minOf(h, cap)
                monthScroll.layoutParams = params
            }
        }

        return box
    }

    private fun buildMonthCalendar(month: Int): View {
        val monthBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.rgb(250, 247, 238), 11)
            setPadding(dp(9), dp(10), dp(9), dp(10))
        }

        monthBox.addView(
            TextView(this).apply {
                text = "${moodYear}년 ${month + 1}월"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accent)
                setPadding(dp(3), 0, 0, dp(8))
            }
        )

        val grid = GridLayout(this).apply {
            columnCount = 7
            alignmentMode = GridLayout.ALIGN_BOUNDS
            useDefaultMargins = false
        }

        listOf("일", "월", "화", "수", "목", "금", "토").forEach { day ->
            grid.addView(
                TextView(this).apply {
                    text = day
                    textSize = 10f
                    gravity = Gravity.CENTER
                    setTextColor(
                        when (day) {
                            "일" -> Color.rgb(180, 105, 85)
                            "토" -> Color.rgb(105, 125, 145)
                            else -> Color.GRAY
                        }
                    )
                },
                GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(25)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
            )
        }

        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, moodYear)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }

        val firstDay = cal.get(Calendar.DAY_OF_WEEK) - 1
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

        repeat(firstDay) {
            grid.addView(
                View(this),
                GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(35)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
            )
        }

        for (dayNumber in 1..daysInMonth) {
            cal.set(Calendar.DAY_OF_MONTH, dayNumber)

            val date = String.format(
                Locale.KOREA,
                "%04d-%02d-%02d",
                moodYear,
                month + 1,
                dayNumber
            )

            val entry = entries.firstOrNull { it.date == date }
            val weekday = cal.get(Calendar.DAY_OF_WEEK)

            val cell = TextView(this).apply {
                text = dayNumber.toString()
                textSize = 10f
                gravity = Gravity.CENTER

                setTextColor(
                    if (entry != null) Color.WHITE
                    else when (weekday) {
                        Calendar.SUNDAY -> Color.rgb(180, 105, 85)
                        Calendar.SATURDAY -> Color.rgb(105, 125, 145)
                        else -> Color.rgb(115, 105, 90)
                    }
                )

                background = rounded(
                    entry?.let { moodColor(it.mood) } ?: Color.rgb(246, 243, 235),
                    7
                )

                setOnClickListener {
                    loadEntryState(date)
                    buildDiary()
                    scrollMainToTop()
                }
            }

            grid.addView(
                cell,
                GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(35)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
            )
        }

        monthBox.addView(grid)
        return monthBox
    }

    // 검색

    private fun showSearchDialog() {
        val input = EditText(this).apply {
            hint = "제목이나 일기 내용 검색"
            setText(searchQuery)
            setSingleLine(true)
        }

        AlertDialog.Builder(this)
            .setTitle("일기 검색")
            .setView(input)
            .setPositiveButton("검색") { _, _ ->
                searchQuery = input.text.toString().trim()
                showRecordList()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // 기록 목록

    private fun showRecordList() {
        val filtered = entries
            .sortedByDescending { it.date }
            .filter {
                searchQuery.isBlank() ||
                    it.title.contains(searchQuery, true) ||
                    it.body.contains(searchQuery, true)
            }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(pageBackground)
        }

        layout.addView(
            TextView(this).apply {
                text = "나의 기록"
                textSize = 22f
                typeface = Typeface.create("serif", Typeface.BOLD)
                setTextColor(ink)
                setPadding(0, dp(12), 0, dp(18))
            }
        )

        if (filtered.isEmpty()) {
            layout.addView(
                TextView(this).apply {
                    text = "아직 기록이 없습니다."
                    textSize = 14f
                    setTextColor(Color.GRAY)
                }
            )
        } else {
            filtered.forEach { entry ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = rounded(paper, 12)
                    setPadding(dp(14), dp(14), dp(14), dp(14))

                    setOnClickListener {
                        listDialog?.dismiss()
                        loadEntryState(entry.date)
                        showDiaryHome()
                        scrollMainToTop()
                    }
                }

                card.addView(
                    TextView(this).apply {
                        text = entry.date + "  ·  " + entry.mood
                        textSize = 11f
                        setTextColor(accent)
                    }
                )

                card.addView(
                    TextView(this).apply {
                        text = entry.title.ifBlank { "(제목 없음)" }
                        textSize = 16f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(ink)
                        setPadding(0, dp(7), 0, dp(5))
                    }
                )

                card.addView(
                    TextView(this).apply {
                        text = entry.body.take(100)
                        textSize = 12f
                        setTextColor(Color.GRAY)
                    }
                )

                val linkedPhotos = entryPhotoMap[entry.id] ?: emptyList<String>()

                if (linkedPhotos.isNotEmpty()) {
                    val photoRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }

                    linkedPhotos.take(5).forEach { value ->
                        val thumbnail = ImageView(this).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            background = rounded(Color.WHITE, 7)
                            clipToOutline = true

                            val bmp = decodeThumb(value, dp(62))
                            if (bmp != null) setImageBitmap(bmp)

                            setOnClickListener { showPhotoDetail(Uri.parse(value)) }
                        }

                        photoRow.addView(
                            thumbnail,
                            LinearLayout.LayoutParams(dp(62), dp(62)).apply {
                                setMargins(0, dp(10), dp(8), 0)
                            }
                        )
                    }

                    card.addView(photoRow)
                }

                layout.addView(card, marginParams(0, 0, 0, 10))
            }
        }

        val scroll = ScrollView(this)
        scroll.addView(layout)

        listDialog?.dismiss()
        listDialog = AlertDialog.Builder(this)
            .setTitle("기록 목록")
            .setView(scroll)
            .setPositiveButton("닫기", null)
            .show()
    }    // 사진 선택 및 앱 내부 보관

    private fun openPhotoPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        launch(intent, PHOTO_PICK_REQUEST)
    }

    private fun copyPhotoToInternal(uri: Uri): String? {
        return try {
            val folder = File(filesDir, "diary_photos")
            if (!folder.exists()) folder.mkdirs()

            val fileName =
                "photo_${System.currentTimeMillis()}_${Random.nextInt(100000, 999999)}.jpg"

            val destination = File(folder, fileName)

            contentResolver.openInputStream(uri)?.use { input ->
                destination.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            Uri.fromFile(destination).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeThumb(value: String, targetPx: Int): Bitmap? {
        return try {
            val uri = Uri.parse(value)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }

            var sample = 1
            while (bounds.outWidth / sample > targetPx * 2 ||
                bounds.outHeight / sample > targetPx * 2
            ) {
                sample *= 2
            }

            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadPhotos() {
        photoUris.clear()
        val saved = prefs.getStringSet("photo_uris", emptySet()) ?: emptySet()
        photoUris.addAll(saved)
    }

    private fun savePhotos() {
        prefs.edit().putStringSet("photo_uris", photoUris.toSet()).apply()
    }

    // 일기 ID별 사진 연결 정보

    private fun loadEntryPhotoMap() {
        entryPhotoMap.clear()

        val raw = prefs.getString("entry_photo_map", "{}") ?: "{}"

        try {
            val json = JSONObject(raw)
            val keys = json.keys()

            while (keys.hasNext()) {
                val key = keys.next()
                val id = key.toLongOrNull() ?: continue
                val array = json.optJSONArray(key) ?: continue

                val values = mutableListOf<String>()

                for (i in 0 until array.length()) {
                    val value = array.optString(i)
                    if (value.isNotBlank()) values.add(value)
                }

                entryPhotoMap[id] = values
            }
        } catch (_: Exception) {
            entryPhotoMap.clear()
        }
    }

    private fun saveEntryPhotoMap() {
        try {
            val json = JSONObject()

            entryPhotoMap.forEach { (id, values) ->
                json.put(id.toString(), JSONArray(values))
            }

            prefs.edit().putString("entry_photo_map", json.toString()).apply()
        } catch (_: Exception) {
            toast("사진 연결 정보를 저장하지 못했습니다.")
        }
    }

    private fun addPhoto(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }

        val internalUri = copyPhotoToInternal(uri)

        if (internalUri == null) {
            toast("사진을 앱 내부에 복사하지 못했습니다.")
            return
        }

        if (!photoUris.contains(internalUri)) photoUris.add(internalUri)
        if (!entryPhotoUris.contains(internalUri)) entryPhotoUris.add(internalUri)

        savePhotos()

        selectedId?.let {
            entryPhotoMap[it] = entryPhotoUris.distinct().toMutableList()
            saveEntryPhotoMap()
        }
    }

    private fun showPhotoAlbum() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(pageBackground)
        }

        if (photoUris.isEmpty()) {
            layout.addView(label("보관된 사진이 없습니다.", 14f, Color.GRAY))
        } else {
            photoUris.toList().forEach { value ->
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(paper, 10)
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                }

                val preview = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    val bmp = decodeThumb(value, dp(76))
                    if (bmp != null) setImageBitmap(bmp)
                }

                item.addView(preview, LinearLayout.LayoutParams(dp(76), dp(76)))

                item.addView(
                    TextView(this).apply {
                        text = "사진 보기"
                        textSize = 13f
                        setTextColor(ink)
                        setPadding(dp(12), 0, 0, 0)
                    },
                    LinearLayout.LayoutParams(0, -1, 1f)
                )

                item.setOnClickListener { showPhotoDetail(Uri.parse(value)) }

                layout.addView(item, marginParams(0, 0, 0, 10))
            }
        }

        val scroll = ScrollView(this)
        scroll.addView(layout)

        AlertDialog.Builder(this)
            .setTitle("사진첩")
            .setView(scroll)
            .setPositiveButton("닫기", null)
            .show()
    }

    private fun showPhotoDetail(uri: Uri) {
        val image = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER

            val bmp = decodeThumb(uri.toString(), dp(420))
            if (bmp != null) setImageBitmap(bmp)
        }

        AlertDialog.Builder(this)
            .setView(image)
            .setPositiveButton("닫기", null)
            .show()
    }

    // 메모 모아보기

    private fun buildMemoCollection(vertical: Boolean): View {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
            setBackgroundColor(pageBackground)
        }

        layout.addView(
            TextView(this).apply {
                text = if (vertical) "세로 메모지" else "포스트잇 모아보기"
                textSize = 21f
                typeface = Typeface.create("serif", Typeface.BOLD)
                setTextColor(ink)
                setPadding(0, 0, 0, dp(18))
            }
        )

        val memoEntries = entries
            .filter { it.title.isNotBlank() || it.body.isNotBlank() }
            .sortedByDescending { it.date }

        if (memoEntries.isEmpty()) {
            layout.addView(label("아직 모아볼 기록이 없습니다.", 14f, Color.GRAY))
        } else {
            memoEntries.forEachIndexed { index, entry ->
                val memo = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                    background = rounded(
                        if (vertical) {
                            Color.rgb(244, 237, 215)
                        } else {
                            when (index % 3) {
                                0 -> Color.rgb(246, 239, 216)
                                1 -> Color.rgb(237, 235, 216)
                                else -> Color.rgb(244, 231, 213)
                            }
                        },
                        12
                    )
                    elevation = dp(2).toFloat()

                    setOnClickListener {
                        listDialog?.dismiss()
                        loadEntryState(entry.date)
                        showDiaryHome()
                        scrollMainToTop()
                    }
                }

                memo.addView(label(entry.date, 11f, accent))

                memo.addView(
                    label(entry.title.ifBlank { "메모" }, 16f, ink).apply {
                        typeface = Typeface.DEFAULT_BOLD
                        setPadding(0, dp(8), 0, dp(6))
                    }
                )

                memo.addView(label(entry.body, 13f, ink))

                layout.addView(memo, marginParams(0, 0, 0, 12))
            }
        }

        return layout
    }

    private fun showMemoCollection(vertical: Boolean) {
        val view = buildMemoCollection(vertical)
        val scroll = ScrollView(this)
        scroll.addView(view)

        listDialog?.dismiss()
        listDialog = AlertDialog.Builder(this)
            .setView(scroll)
            .setPositiveButton("닫기", null)
            .show()
    }

    // 동영상 모아보기

    private fun openVideoGallery() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        launch(intent, 430)
    }

    // 백업 및 복원

    private fun showBackupRestoreDialog() {
        val options = arrayOf(
            "일기 백업 파일 만들기",
            "백업 파일에서 복원하기",
            "사진 보관 위치 확인"
        )

        AlertDialog.Builder(this)
            .setTitle("데이터 백업 · 복원")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> createBackupFile()
                    1 -> openRecoveryFilePicker()
                    2 -> showPhotoStorageInfo()
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showPhotoStorageInfo() {
        AlertDialog.Builder(this)
            .setTitle("사진 보관 안내")
            .setMessage(
                "선택한 사진은 앱 내부 저장소에 복사해 보관합니다.\n\n" +
                    "앱 업데이트 시에는 일반적으로 유지되지만, " +
                    "앱을 삭제하면 내부 사진도 삭제될 수 있습니다.\n\n" +
                    "앱 삭제나 휴대전화 변경에 대비해 " +
                    "정기적으로 백업 파일을 만들어 주세요."
            )
            .setPositiveButton("확인", null)
            .show()
    }

    private fun createBackupFile() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "DAYFLOW-Diary-Backup.zip")
        }
        launch(intent, BACKUP_CREATE_REQUEST)
    }

    private fun writeBackup(uri: Uri) {
        try {
            val json = makeBackupJson()

            contentResolver.openOutputStream(uri)?.use { output ->
                ZipOutputStream(output).use { zip ->
                    zip.putNextEntry(ZipEntry("diary.json"))
                    zip.write(json.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()

                    zip.putNextEntry(ZipEntry("photos.json"))
                    zip.write(JSONArray(photoUris).toString().toByteArray(Charsets.UTF_8))
                    zip.closeEntry()

                    val photoFolder = File(filesDir, "diary_photos")

                    photoFolder.listFiles()?.forEach { file ->
                        if (file.isFile && file.length() > 0L) {
                            zip.putNextEntry(ZipEntry("photos/${file.name}"))
                            file.inputStream().use { input -> input.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                }
            }

            toast("일기와 사진 백업 파일을 만들었습니다.")
        } catch (e: Exception) {
            toast("백업 실패: ${e.message ?: "파일을 저장할 수 없습니다."}")
        }
    }

    private fun makeBackupJson(): String {
        val array = JSONArray()

        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("date", entry.date)
                    put("title", entry.title)
                    put("body", entry.body)
                    put("mood", entry.mood)
                    put("photos", JSONArray(entryPhotoMap[entry.id] ?: emptyList<String>()))
                }
            )
        }

        val photoMapJson = JSONObject()

        entryPhotoMap.forEach { (id, values) ->
            photoMapJson.put(id.toString(), JSONArray(values))
        }

        return JSONObject().apply {
            put("version", 2)
            put("entries", array)
            put("photos", JSONArray(photoUris))
            put("entryPhotoMap", photoMapJson)
        }.toString()
    }

    private fun restoreDiaryBackup(uri: Uri, silent: Boolean = false): Boolean {
        return try {
            val input = contentResolver.openInputStream(uri) ?: return false

            var diaryJson: String? = null
            var photosJson: String? = null
            val restoredPhotoFiles = mutableListOf<File>()

            ZipInputStream(input).use { zip ->
                var zipEntry = zip.nextEntry

                while (zipEntry != null) {
                    val bytes = zip.readBytes()
                    val entryName = zipEntry.name

                    when (entryName.substringAfterLast("/")) {
                        "diary.json" -> diaryJson = String(bytes, Charsets.UTF_8)
                        "photos.json" -> photosJson = String(bytes, Charsets.UTF_8)
                    }

                    if (entryName.startsWith("photos/")) {
                        val safeName = entryName.substringAfterLast("/")
                            .replace(Regex("[^A-Za-z0-9._-]"), "_")

                        if (safeName.isNotBlank()) {
                            val folder = File(filesDir, "diary_photos")
                            if (!folder.exists()) folder.mkdirs()

                            val destination = File(folder, safeName)
                            destination.writeBytes(bytes)
                            restoredPhotoFiles.add(destination)
                        }
                    }

                    zip.closeEntry()
                    zipEntry = zip.nextEntry
                }
            }

            val diaryText = diaryJson
            if (diaryText.isNullOrBlank()) return false

            val parsed = JSONObject(diaryText)
            val array = parsed.optJSONArray("entries") ?: JSONArray()
            val restored = mutableListOf<DiaryEntry>()
            val restoredMap = LinkedHashMap<Long, MutableList<String>>()

            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue

                val restoredId = item.optLong("id", System.currentTimeMillis() + i)

                restored.add(
                    DiaryEntry(
                        id = restoredId,
                        date = item.optString("date"),
                        title = item.optString("title"),
                        body = item.optString("body"),
                        mood = item.optString("mood", "차분함")
                    )
                )

                val itemPhotos = item.optJSONArray("photos") ?: JSONArray()
                val values = mutableListOf<String>()

                for (p in 0 until itemPhotos.length()) {
                    val oldValue = itemPhotos.optString(p)
                    if (oldValue.isNotBlank()) {
                        val oldName = Uri.parse(oldValue).lastPathSegment

                        val matchingFile = restoredPhotoFiles.firstOrNull {
                            it.name == oldName
                        }

                        values.add(
                            matchingFile?.let { Uri.fromFile(it).toString() } ?: oldValue
                        )
                    }
                }

                if (values.isNotEmpty()) restoredMap[restoredId] = values
            }

            mergeEntries(restored)

            val photosText = photosJson
            val photoArray = try {
                if (!photosText.isNullOrBlank()) {
                    JSONArray(photosText)
                } else {
                    parsed.optJSONArray("photos") ?: JSONArray()
                }
            } catch (_: Exception) {
                JSONArray()
            }

            restoredPhotoFiles.forEach { file ->
                val value = Uri.fromFile(file).toString()
                if (!photoUris.contains(value)) photoUris.add(value)
            }

            for (i in 0 until photoArray.length()) {
                val value = photoArray.optString(i)
                if (value.isNotBlank() && !photoUris.contains(value)) {
                    photoUris.add(value)
                }
            }

            restoredMap.forEach { (id, values) ->
                val current = entryPhotoMap[id] ?: mutableListOf()
                values.forEach { if (!current.contains(it)) current.add(it) }
                entryPhotoMap[id] = current
            }

            savePhotos()
            saveEntryPhotoMap()
            persistEntries()

            if (!silent) {
                draftDate = null
                showScreen()
                toast("복원 완료: 일기 ${restored.size}개")
            }

            true
        } catch (e: Exception) {
            if (!silent) {
                toast("복원 실패: ${e.message ?: "파일을 확인해 주세요."}")
            }
            false
        }
    }

    private fun mergeEntries(restored: List<DiaryEntry>) {
        restored.forEach { incoming ->
            val index = entries.indexOfFirst {
                it.id == incoming.id || it.date == incoming.date
            }

            if (index >= 0) {
                val existing = entries[index]
                entries[index] = incoming.copy(
                    title = incoming.title.ifBlank { existing.title },
                    body = incoming.body.ifBlank { existing.body }
                )
            } else {
                entries.add(incoming)
            }
        }

        entries.sortByDescending { it.date }
    }

    // JSON 파일 가져오기

    private fun importJsonFile(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.use {
                it.readBytes().toString(Charsets.UTF_8)
            }

            val first = text?.trim()?.firstOrNull()

            if (text == null || (first != '{' && first != '[')) {
                toast("복원할 수 없는 파일입니다.")
                return
            }

            val list = parseEntriesList(normalizeEntriesJson(text))

            if (list.isEmpty()) {
                toast("가져올 수 있는 일기 기록이 없습니다.")
                return
            }

            mergeEntries(list)
            persistEntries()
            draftDate = null
            showScreen()
            toast("일기 ${list.size}개를 불러왔습니다.")
        } catch (e: Exception) {
            toast("파일을 읽지 못했습니다: ${e.message}")
        }
    }

    // 파일 선택 결과

    private fun launch(intent: Intent, requestCode: Int) {
        try {
            externalFlowInProgress = true

            @Suppress("DEPRECATION")
            startActivityForResult(intent, requestCode)
        } catch (e: Exception) {
            externalFlowInProgress = false
            toast("파일 화면을 열 수 없습니다: ${e.message}")
        }
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        externalFlowInProgress = false

        if (resultCode != RESULT_OK || data == null) return

        when (requestCode) {
            PHOTO_PICK_REQUEST -> {
                val clip = data.clipData

                if (clip != null) {
                    for (i in 0 until clip.itemCount) {
                        addPhoto(clip.getItemAt(i).uri)
                    }
                } else {
                    data.data?.let { addPhoto(it) }
                }

                savePhotos()

                selectedId?.let {
                    entryPhotoMap[it] = entryPhotoUris.distinct().toMutableList()
                    saveEntryPhotoMap()
                }

                buildDiary()
                toast("사진을 앱 내부에 보관했습니다.")
            }

            BACKUP_CREATE_REQUEST -> {
                data.data?.let { writeBackup(it) }
            }

            BACKUP_RESTORE_REQUEST,
            REINSTALL_RECOVER_REQUEST -> {
                val uri = data.data ?: return

                if (restoreDiaryBackup(uri, silent = true)) {
                    draftDate = null
                    showScreen()
                    toast("복원 완료: 일기 ${entries.size}개")
                } else {
                    importJsonFile(uri)
                }
            }

            430 -> {
                data.data?.let { uri ->
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "video/*")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }

                    try {
                        startActivity(viewIntent)
                    } catch (_: Exception) {
                        toast("동영상을 열 수 없습니다.")
                    }
                }
            }
        }
    }

    // 일기 데이터 저장

    private fun persistEntries() {
        try {
            val array = JSONArray()

            entries.forEach { entry ->
                array.put(
                    JSONObject().apply {
                        put("id", entry.id)
                        put("date", entry.date)
                        put("title", entry.title)
                        put("body", entry.body)
                        put("mood", entry.mood)
                    }
                )
            }

            prefs.edit().putString("entries_json", array.toString()).apply()
        } catch (e: Exception) {
            toast("저장 중 오류: ${e.message}")
        }
    }

    private fun loadEntries() {
        entries.clear()

        val json = prefs.getString("entries_json", null)
            ?: prefs.getString("entries", "[]")
            ?: "[]"

        try {
            parseEntriesJson(normalizeEntriesJson(json))
        } catch (_: Exception) {
        }
    }

    private fun parseEntriesList(json: String): List<DiaryEntry> {
        val array = JSONArray(json)
        val list = mutableListOf<DiaryEntry>()

        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val date = item.optString("date")
            if (date.isBlank()) continue

            list.add(
                DiaryEntry(
                    id = item.optLong("id", System.currentTimeMillis() + i),
                    date = date,
                    title = item.optString("title"),
                    body = item.optString("body"),
                    mood = item.optString("mood", "차분함")
                )
            )
        }

        return list
    }

    private fun parseEntriesJson(json: String) {
        entries.addAll(parseEntriesList(json))
        entries.sortByDescending { it.date }
    }

    // 외부 저장소 백업 탐색

    private fun publicDiaryDir(): File {
        val base = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOCUMENTS
        )

        return File(base, "DAYFLOW-Diary").apply {
            if (!exists()) mkdirs()
        }
    }

    private fun readEntriesFromPublicStorage(): String? {
        val candidates = listOf(
            File(publicDiaryDir(), "diary.json"),
            File(publicDiaryDir(), "entries.json"),
            File(publicDiaryDir(), "DAYFLOW-Diary.json"),
            File(
                Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                ),
                "diary.json"
            )
        )

        for (file in candidates) {
            if (!file.exists() || !file.isFile) continue

            try {
                return file.readText(Charsets.UTF_8)
            } catch (_: Exception) {
            }
        }

        return null
    }

    // 위치 및 날씨

    private var lastWeatherText: String? = null
    private var lastWeatherAt = 0L
    private var weatherBusyUntil = 0L

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarse = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        return fine || coarse
    }

    private fun refreshLocationWeather() {
        if (!::diaryWeatherText.isInitialized) return

        // 10분 안에 가져온 날씨가 있으면 그대로 보여줘요
        val cached = lastWeatherText
        if (cached != null && lastWeatherAt > 0L &&
            System.currentTimeMillis() - lastWeatherAt < 10 * 60 * 1000L
        ) {
            diaryWeatherText.text = cached
            return
        }

        if (!hasLocationPermission()) {
            diaryWeatherText.text = "위치 권한을 허용하면 날씨를 확인할 수 있어요."
            return
        }

        try {
            val manager = getSystemService(LOCATION_SERVICE) as LocationManager

            val provider = when {
                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ->
                    LocationManager.NETWORK_PROVIDER
                manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                    LocationManager.GPS_PROVIDER
                else -> null
            }

            if (provider == null) {
                diaryWeatherText.text = "위치 서비스를 켜주세요."
                return
            }

            val last = manager.getLastKnownLocation(provider)
            if (last != null) updateWeatherLocation(last)

            removeWeatherLocationUpdates()

            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    updateWeatherLocation(location)
                    removeWeatherLocationUpdates()
                }

                @Deprecated("Deprecated in Android API")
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
                10 * 60 * 1000L,
                500f,
                listener,
                Looper.getMainLooper()
            )
        } catch (_: SecurityException) {
            diaryWeatherText.text = "위치 권한을 확인해 주세요."
        } catch (_: Exception) {
            diaryWeatherText.text = "날씨 정보를 확인할 수 없습니다."
        }
    }

    // 지역 이름을 찾고, 그 위치의 날씨를 가져와서 한 줄로 보여줘요
    private fun updateWeatherLocation(location: Location) {
        val now = System.currentTimeMillis()
        if (now < weatherBusyUntil) return
        weatherBusyUntil = now + 20000L

        val lat = location.latitude
        val lon = location.longitude

        Thread {
            var weatherPart = ""
            try {
                weatherPart = fetchWeatherText(lat, lon)
            } catch (_: Exception) {
            }

            val finish: (String) -> Unit = { city ->
                val text = if (weatherPart.isEmpty()) {
                    "$city · 날씨를 불러오지 못했어요"
                } else {
                    "$city · $weatherPart"
                }
                runOnUiThread {
                    weatherBusyUntil = 0L
                    updateWeatherText(text, weatherPart.isNotEmpty())
                }
            }

            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    Geocoder(this, Locale.KOREA)
                        .getFromLocation(lat, lon, 1) { addresses ->
                            finish(cityFrom(addresses))
                        }
                } else {
                    @Suppress("DEPRECATION")
                    val addresses = Geocoder(this, Locale.KOREA).getFromLocation(lat, lon, 1)
                    finish(cityFrom(addresses))
                }
            } catch (_: Exception) {
                finish("현재 위치")
            }
        }.start()
    }

    private fun cityFrom(addresses: List<android.location.Address>?): String {
        val a = addresses?.firstOrNull() ?: return "현재 위치"
        return a.locality ?: a.subAdminArea ?: a.adminArea ?: "현재 위치"
    }

    // 현재 기온·날씨 상태와 오늘의 최고/최저 기온을 가져와요
    private fun fetchWeatherText(lat: Double, lon: Double): String {
        var connection: HttpURLConnection? = null

        try {
            val url = URL(
                "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=" + lat +
                    "&longitude=" + lon +
                    "&current=temperature_2m,weather_code" +
                    "&daily=temperature_2m_max,temperature_2m_min" +
                    "&timezone=auto&forecast_days=1"
            )

            connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 7000
            connection.readTimeout = 7000

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)

            val current = json.getJSONObject("current")
            val temp = Math.round(current.getDouble("temperature_2m")).toInt()
            val code = current.getInt("weather_code")
            val desc = weatherCodeText(code)

            val sb = StringBuilder()
            sb.append(desc).append(" ").append(temp).append("°")

            val daily = json.optJSONObject("daily")
            val hi = daily?.optJSONArray("temperature_2m_max")?.optDouble(0) ?: Double.NaN
            val lo = daily?.optJSONArray("temperature_2m_min")?.optDouble(0) ?: Double.NaN

            if (!hi.isNaN() && !lo.isNaN()) {
                sb.append(" (최고 ")
                    .append(Math.round(hi).toInt())
                    .append("° / 최저 ")
                    .append(Math.round(lo).toInt())
                    .append("°)")
            }

            return sb.toString()
        } finally {
            connection?.disconnect()
        }
    }

    // 날씨 코드를 이모지와 한글로 바꿔요
    private fun weatherCodeText(code: Int): String {
        return when (code) {
            0 -> "☀️ 맑음"
            1 -> "🌤 대체로 맑음"
            2 -> "⛅ 구름 조금"
            3 -> "☁️ 흐림"
            45, 48 -> "🌫 안개"
            51, 53, 55, 56, 57 -> "🌦 이슬비"
            61, 63, 65, 66, 67 -> "🌧 비"
            71, 73, 75, 77 -> "❄️ 눈"
            80, 81, 82 -> "🌦 소나기"
            85, 86 -> "🌨 눈 소나기"
            95, 96, 99 -> "⛈ 천둥번개"
            else -> "🌡 날씨"
        }
    }

    private fun updateWeatherText(text: String, hasWeather: Boolean) {
        lastWeatherText = text
        if (hasWeather) lastWeatherAt = System.currentTimeMillis()
        if (!::diaryWeatherText.isInitialized) return
        diaryWeatherText.text = text
    }

    private fun removeWeatherLocationUpdates() {
        try {
            val listener = weatherLocationListener ?: return
            val manager = getSystemService(LOCATION_SERVICE) as LocationManager

            manager.removeUpdates(listener)
            weatherLocationListener = null
        } catch (_: Exception) {
        }
    }

    // 공통 디자인 함수

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun metallicOlive(radius: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(145, 133, 91),
                Color.rgb(103, 96, 66),
                Color.rgb(73, 69, 49)
            )
        ).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), Color.rgb(178, 159, 107))
        }
    }

    private fun softSilver(radius: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(255, 255, 250),
                Color.rgb(229, 225, 213),
                Color.rgb(211, 207, 194)
            )
        ).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), Color.rgb(190, 180, 157))
        }
    }

    private fun marginParams(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun dp(value: Float): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun today(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(Date())
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun label(value: String, size: Float, color: Int): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
        }
    }
}