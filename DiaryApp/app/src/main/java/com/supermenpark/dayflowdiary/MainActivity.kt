package com.supermenpark.dayflowdiary

import android.Manifest
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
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
    private var selectedMood: String = "차분함"
    private var searchQuery: String = ""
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

    private val moodOptions = listOf("차분함", "좋음", "설렘", "피곤함", "감사")

    private val paper = Color.rgb(255, 251, 240)
    private val pageBackground = Color.rgb(239, 233, 220)
    private val ink = Color.rgb(67, 55, 43)
    private val accent = Color.rgb(157, 124, 70)
    private val drawerColor = Color.rgb(57, 48, 37)
    private val drawerWidth = 270

    data class DiaryEntry(
        val id: Long,
        val date: String,
        val title: String,
        val body: String,
        val mood: String = "차분함"
    )

    // 글자 위로 샴페인 골드 빛줄기가 흐르는 타이틀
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

        fun stopAnimation() {}
    }

    // 테두리를 따라 금빛이 흐르는 애니메이션 박스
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
            val angle =
                (android.os.SystemClock.uptimeMillis() % 3000L) / 3000f * 360f
            rotate.setRotate(angle, width / 2f, height / 2f)
            sweep?.setLocalMatrix(rotate)
            canvas.drawRoundRect(rect, radiusPx, radiusPx, borderPaint)
            if (isAttachedToWindow) postInvalidateOnAnimation()
        }
    }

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

        setContentView(FrameLayout(this).apply { setBackgroundColor(pageBackground) })

        try {
            loadEntries()
            loadPhotos()
        } catch (_: Throwable) {
        }
        pendingAuth = true
    }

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
            showErrorScreen(
                "화면 오류\n" + e.toString() + "\n\n" +
                    e.stackTrace.take(8).joinToString("\n")
            )
            return
        }
        val waiting = try {
            ensureRuntimePermissions()
        } catch (_: Throwable) {
            false
        }
        if (!waiting) window.decorView.post { startAutoRecovery(false) }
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

    // ───────── 지문 인증 ─────────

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
                else -> "생체 인증을 사용할 수 없습니다.\n휴대전화 설정을 확인해 주세요."
            }
            val missing =
                weak == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ||
                    weak == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ||
                    weak == BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED
            showLockScreen(message, missing && canUseDeviceCredential())
        } catch (e: Throwable) {
            showLockScreen("생체 인증을 시작하지 못했습니다.\n${e.javaClass.simpleName}")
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
                BiometricManager.Authenticators.DEVICE_CREDENTIAL, true
            )
        } catch (e: Throwable) {
            showLockScreen("인증을 시작하지 못했습니다.\n${e.javaClass.simpleName}")
        }
    }

    private fun authenticateWithBiometricPrompt(authenticators: Int, useCredential: Boolean) {
        val executor = ContextCompat.getMainExecutor(this)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(
                result: BiometricPrompt.AuthenticationResult
            ) {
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

    // ───────── 생명주기 ─────────

    override fun onStart() {
        super.onStart()
        if (!isAuthenticated && !authInProgress && !showingCrashReport) pendingAuth = true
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
    }    // ───────── 권한 / 재설치 자동 복원 ─────────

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
                if (checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED) needed.add(it)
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
        } catch (_: Exception) {
        }
        if (photoUris.size > before) recovered = true

        if (recovered) {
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
                Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADocuments%2FDAYFLOW-Diary")
            )
        }
        launch(intent, REINSTALL_RECOVER_REQUEST)
    }

    // ───────── 화면 구성 ─────────

    private fun showScreen() {
        if (!isAuthenticated) return
        drawerOpen = false
        lockCover = null

        window.statusBarColor = Color.rgb(92, 78, 48)
        window.navigationBarColor = Color.rgb(248, 245, 237)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility =
                window.decorView.systemUiVisibility and
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        }

        root = FrameLayout(this).apply { setBackgroundColor(pageBackground) }
        val app = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageBackground)
        }
        root.addView(app, FrameLayout.LayoutParams(-1, -1))

        val banner = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(92, 91, 67), Color.rgb(55, 61, 48))
            ).apply {
                cornerRadius = dp(16).toFloat()
                setStroke(dp(2), Color.rgb(190, 151, 73))
            }
            clipToOutline = true
            elevation = dp(4).toFloat()
        }

        val bannerImage = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.rgb(115, 125, 104))
        }
        banner.addView(bannerImage, FrameLayout.LayoutParams(-1, -1))
        banner.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xB8000000.toInt(), 0x55000000, 0x77000000)
            )
        }, FrameLayout.LayoutParams(-1, -1))
        banner.addView(TextView(this).apply {
            text = dailyBannerQuote()
            textSize = 19f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(12), dp(24), dp(12))
            maxLines = 2
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
        }, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))

        app.addView(banner, LinearLayout.LayoutParams(-1, dp(180)).apply {
            setMargins(dp(18), dp(12), dp(18), dp(12))
        })
        loadDailyBanner(bannerImage)

        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(5), dp(10), dp(12))
        }

        val menuLabels = listOf(
            "✎  일기 쓰기",
            "▤  세로 메모지",
            "◆  포스트잇 모아보기"
        )

        menuLabels.forEachIndexed { index, label ->
            menu.addView(TextView(this).apply {
                text = label
                textSize = 12.5f
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(5), dp(10), dp(5), dp(10))
                setTextColor(if (currentMode == index) Color.WHITE else ink)
                background =
                    if (currentMode == index) metallicOlive(14)
                    else softSilver(14)
                elevation = dp(if (currentMode == index) 6 else 4).toFloat()
                setShadowLayer(
                    1.2f, 0f, 1f,
                    Color.argb(65, 255, 232, 180)
                )
                setOnClickListener {
                    currentMode = index
                    selectedPhotoUris.clear()
                    showScreen()
                }
            }, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                setMargins(dp(3), dp(2), dp(3), dp(5))
            })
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

    private fun dailyIndex(dateKey: String, indexKey: String, size: Int): Int {
        val today = today()
        if (prefs.getString(dateKey, "") == today) {
            return prefs.getInt(indexKey, 0).coerceIn(0, size - 1)
        }
        var next = Random.nextInt(size)
        if (next == prefs.getInt(indexKey, -1)) next = (next + 1) % size
        prefs.edit().putString(dateKey, today).putInt(indexKey, next).apply()
        return next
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
        return quotes[dailyIndex("banner_quote_date", "banner_quote_index", quotes.size)]
    }

    private fun loadDailyBanner(target: ImageView) {
        val ids = listOf(
            "1501785888041-af3ef285b470", "1470770841072-f978cf4d019e",
            "1441974231531-c6227db76b6e", "1470252649378-9c29740c9fa8",
            "1518837695005-2083093ee35b", "1464822759023-fed622ff2c3b",
            "1500534623283-312aade485b7", "1500530855697-b586d89ba3ee"
        )
        val id = ids[dailyIndex("banner_date", "banner_index", ids.size)]
        Thread {
            try {
                val connection = URL(
                    "https://images.unsplash.com/photo-$id?w=1200&auto=format&fit=crop"
                ).openConnection() as HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                val bitmap = BitmapFactory.decodeStream(connection.inputStream)
                connection.disconnect()
                if (bitmap != null) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) target.setImageBitmap(bitmap)
                    }
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    // ───────── 서랍 메뉴 ─────────

    private fun buildDrawer() {
        drawerTitleView?.stopAnimation()
        drawerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(drawerColor)
            setPadding(dp(20), dp(35), dp(20), dp(20))
            elevation = dp(12).toFloat()
            isClickable = true
        }
        val titleView = GoldShimmerTextView(this).apply {
            text = "DAYFLOW"
            textSize = 25f
            setPadding(dp(5), dp(12), dp(5), dp(5))
        }
        drawerTitleView = titleView
        drawerPanel.addView(titleView)
        drawerPanel.addView(TextView(this).apply {
            text = "D I A R Y"
            textSize = 11f
            setTextColor(Color.rgb(215, 205, 184))
            setPadding(dp(7), 0, 0, dp(35))
        })

        listOf("일기 쓰기", "세로 메모지", "포스트잇 모아보기", "사진첩")
            .forEachIndexed { mode, label ->
                drawerPanel.addView(TextView(this).apply {
                    text = label
                    textSize = 15f
                    setTextColor(Color.rgb(248, 240, 222))
                    setPadding(dp(14), dp(16), dp(14), dp(16))
                    background = rounded(
                        if (currentMode == mode) Color.rgb(91, 78, 54)
                        else Color.TRANSPARENT, 10
                    )
                    setOnClickListener {
                        currentMode = mode
                        selectedPhotoUris.clear()
                        closeDrawer()
                        showScreen()
                    }
                }, LinearLayout.LayoutParams(-1, -2).apply {
                    setMargins(0, dp(3), 0, dp(3))
                })
            }

        drawerPanel.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        drawerPanel.addView(drawerAction("데이터 백업 · 복원") { showBackupRestoreDialog() })
        drawerPanel.addView(drawerAction("기록 보기") { showHistory() })

        scrim = View(this).apply {
            setBackgroundColor(0x88000000.toInt())
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }
        root.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        root.addView(drawerPanel, FrameLayout.LayoutParams(dp(drawerWidth), -1, Gravity.START))
        drawerPanel.translationX = -dp(drawerWidth).toFloat()

        menuHandle = TextView(this).apply {
            text = "☰"
            textSize = 24f
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.rgb(244, 211, 143))
            background = metallicOlive(12)
            elevation = dp(8).toFloat()
            setOnClickListener { if (drawerOpen) closeDrawer() else openDrawer() }
        }
        root.addView(
            menuHandle,
            FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.START).apply {
                setMargins(dp(12), dp(12), 0, 0)
            }
        )
    }

    private fun drawerAction(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 14f
        setTextColor(Color.rgb(225, 195, 137))
        setPadding(dp(14), dp(15), dp(14), dp(15))
        setOnClickListener {
            closeDrawer()
            action()
        }
    }

    private fun openDrawer() {
        if (!::drawerPanel.isInitialized || drawerOpen) return
        drawerOpen = true
        scrim.visibility = View.VISIBLE
        drawerPanel.animate().translationX(0f).setDuration(220).start()
    }

    private fun closeDrawer() {
        if (!::drawerPanel.isInitialized || !drawerOpen) return
        drawerOpen = false
        drawerPanel.animate()
            .translationX(-dp(drawerWidth).toFloat())
            .setDuration(220)
            .withEndAction { if (!drawerOpen) scrim.visibility = View.GONE }
            .start()
    }

    // ───────── 일기 작성 화면 ─────────

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        setPadding(dp(5), dp(4), dp(5), dp(8))
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(255, 254, 248),
                Color.rgb(247, 240, 222)
            )
        ).apply {
            cornerRadius = dp(15).toFloat()
            setStroke(dp(1), Color.rgb(225, 204, 158))
        }
        setPadding(dp(17), dp(13), dp(17), dp(13))
        elevation = dp(3).toFloat()
    }

    private fun spaced(bottom: Int) = LinearLayout.LayoutParams(-1, -2).apply {
        setMargins(0, 0, 0, dp(bottom))
    }

    private fun input(hintText: String, value: String) = EditText(this).apply {
        hint = hintText
        setText(value)
        textSize = 15f
        setTextColor(ink)
        setHintTextColor(Color.rgb(177, 164, 143))
        background = ColorDrawable(Color.TRANSPARENT)
        setPadding(0, dp(8), 0, dp(8))
    }
    private fun memoryCard(): View? {
            private var moodYear = Calendar.getInstance().get(Calendar.YEAR)

    private fun moodColor(mood: String): Int = when (mood) {
        "좋음" -> Color.rgb(240, 190, 60)
        "설렘" -> Color.rgb(232, 126, 142)
        "감사" -> Color.rgb(120, 168, 96)
        "차분함" -> Color.rgb(110, 160, 190)
        "피곤함" -> Color.rgb(150, 130, 170)
        else -> Color.rgb(226, 219, 203)
    }

    private fun buildMoodYear(target: LinearLayout) {
        target.removeAllViews()

        val entryByDate = HashMap<String, DiaryEntry>()
        entries.forEach { if (it.date !in entryByDate) entryByDate[it.date] = it }

        fun arrow(label: String, delta: Int) = TextView(this).apply {
            this.text = label
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(ink)
            background = softSilver(12)
            setOnClickListener {
                moodYear += delta
                buildMoodYear(target)
            }
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(arrow("‹", -1), LinearLayout.LayoutParams(dp(40), dp(40)))
        head.addView(TextView(this).apply {
            text = "$moodYear 기분 달력"
            textSize = 20f
            typeface = Typeface.create("serif", Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(ink)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(arrow("›", 1), LinearLayout.LayoutParams(dp(40), dp(40)))
        target.addView(head, spaced(12))

        val counts = LinkedHashMap<String, Int>()
        moodOptions.forEach { counts[it] = 0 }
        entryByDate.values.forEach {
            if (it.date.startsWith("$moodYear-") && it.mood in counts) {
                counts[it.mood] = (counts[it.mood] ?: 0) + 1
            }
        }

        val legend = LinearLayout(this)
        moodOptions.forEach { mood ->
            val s = android.text.SpannableString("■ $mood ${counts[mood]}")
            s.setSpan(
                android.text.style.ForegroundColorSpan(moodColor(mood)),
                0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            legend.addView(TextView(this).apply {
                text = s
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(ink)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        target.addView(legend, spaced(12))

        val gridCard = card()
        val avail = resources.displayMetrics.widthPixels - dp(34) - dp(34) - dp(22)
        val cell = maxOf(avail / 31 - 2, dp(7))
        val todayKey = today()

        for (m in 1..12) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = m.toString()
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(accent)
            }, LinearLayout.LayoutParams(dp(22), cell + 2))

            val maxDay = Calendar.getInstance().apply {
                set(moodYear, m - 1, 1, 12, 0, 0)
            }.getActualMaximum(Calendar.DAY_OF_MONTH)

            for (d in 1..31) {
                val key = String.format(Locale.US, "%04d-%02d-%02d", moodYear, m, d)
                val entry = entryByDate[key]
                val box = View(this)
                if (d <= maxDay) {
                    box.background = GradientDrawable().apply {
                        cornerRadius = dp(2).toFloat()
                        setColor(
                            if (entry != null) moodColor(entry.mood)
                            else Color.rgb(232, 226, 211)
                        )
                        if (key == todayKey) setStroke(dp(1), ink)
                    }
                    if (entry != null) box.setOnClickListener { edit(entry) }
                }
                row.addView(box, LinearLayout.LayoutParams(cell, cell).apply {
                    setMargins(1, 1, 1, 1)
                })
            }
            gridCard.addView(row)
        }
        target.addView(gridCard, spaced(12))

        val recorded = counts.values.sum()
        val top = counts.maxByOrNull { it.value }
        val summary = if (recorded == 0) {
            "아직 ${moodYear}년 기록이 없어요."
        } else {
            "${moodYear}년에 ${recorded}일을 기록했고, 가장 많은 기분은 '${top?.key}'이에요."
        }
        target.addView(label(summary, 13f, accent))
    }
        val now = today()
        val md = now.substring(5)
        val thisYear = now.substring(0, 4).toIntOrNull() ?: return null
        val past = entries.filter {
            it.date.length == 10 && it.date.substring(5) == md &&
                (it.date.substring(0, 4).toIntOrNull() ?: thisYear) < thisYear
        }.sortedByDescending { it.date }.take(3)
        if (past.isEmpty()) return null

        val box = card()
        box.addView(label("📖 지난 오늘의 기록", 13f, accent))
        past.forEach { item ->
            val years = thisYear - (item.date.substring(0, 4).toIntOrNull() ?: thisYear)
            val body = item.body.replace("\n", " ")
            box.addView(TextView(this).apply {
                text = "${years}년 전 · ${item.mood}\n" +
                    (if (item.title.isNotBlank()) item.title + "\n" else "") + body
                textSize = 13f
                setTextColor(ink)
                maxLines = 4
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(5), dp(6), dp(5), dp(10))
                setOnClickListener { edit(item) }
            })
        }
        return box
    }
    private fun buildDiary(target: LinearLayout, editEntry: DiaryEntry? = null) {
        target.removeAllViews()
        selectedId = editEntry?.id
        selectedMood = editEntry?.mood ?: "차분함"

        target.addView(
            GoldBorderBox(this, dp(15).toFloat(), 2.5f * resources.displayMetrics.density).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(
                        Color.rgb(83, 69, 43),
                        Color.rgb(43, 37, 27),
                        Color.rgb(69, 54, 32)
                    )
                ).apply {
                    cornerRadius = dp(15).toFloat()
                }
                elevation = dp(5).toFloat()

                addView(
                    GoldShimmerTextView(this@MainActivity).apply {
                        text = "TODAY'S DIARY"
                        textSize = 26f
                        letterSpacing = 0.09f
                        gravity = Gravity.CENTER
                        setShadowLayer(
                            10f, 0f, 1f,
                            Color.rgb(255, 198, 83)
                        )
                        setPadding(dp(10), dp(17), dp(10), dp(17))
                    },
                    FrameLayout.LayoutParams(-1, -2)
                )
            },
            spaced(10)
        )

        val gray = Color.rgb(133, 119, 99)
        target.addView(label("오늘의 순간을 천천히 기록해 보세요.", 13f, gray))
        diaryWeatherText = label("📍 지역 확인 중 · 날씨 확인 중", 12f, gray)
                diaryWeatherText = label("📍 지역 확인 중 · 날씨 확인 중", 12f, gray)
        target.addView(diaryWeatherText)

        if (editEntry == null) {
            memoryCard()?.let { target.addView(it, spaced(12)) }
        }

        val dateCard = card()
        dateCard.addView(label("기록 날짜 (눌러서 변경)", 12f, accent))
        dateText = label(editEntry?.date ?: today(), 14f, ink).apply {
            setOnClickListener { showDatePicker() }
        }
        dateCard.addView(dateText)
        target.addView(dateCard, spaced(14))

        target.addView(label("오늘의 기분", 13f, ink))
        val moodRow = LinearLayout(this)
        moodOptions.forEach { mood ->
            moodRow.addView(TextView(this).apply {
                text = mood
                textSize = 11f
                gravity = Gravity.CENTER
                tag = mood
                setTextColor(if (selectedMood == mood) Color.WHITE else ink)
                background =
                    if (selectedMood == mood) metallicOlive(18)
                    else softSilver(18)
                elevation = dp(3).toFloat()
                setOnClickListener {
                    selectedMood = mood
                    for (i in 0 until moodRow.childCount) {
                        val chip = moodRow.getChildAt(i) as TextView
                        val on = chip.tag == mood
                        chip.setTextColor(if (on) Color.WHITE else ink)
                        chip.background =
                            if (on) metallicOlive(18) else softSilver(18)
                    }
                }
            }, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            })
        }
        target.addView(moodRow, spaced(16))
        target.addView(label(diaryStreakMessage(), 12f, accent))

        val titleCard = card()
        titleCard.addView(label("제목", 12f, accent))
        titleInput = input("오늘 하루를 한 문장으로", editEntry?.title ?: "").apply {
            setSingleLine(true)
        }
        titleCard.addView(titleInput)
        target.addView(titleCard, spaced(12))

        val bodyCard = card()
        bodyCard.addView(label("오늘의 이야기", 12f, accent))
        bodyInput = input(
            "오늘 있었던 일과 마음을 자유롭게 적어보세요.",
            editEntry?.body ?: ""
        ).apply {
            gravity = Gravity.TOP
            minLines = 10
            setLineSpacing(dp(5).toFloat(), 1.1f)
        }
        bodyCard.addView(bodyInput)
        target.addView(bodyCard, spaced(15))

        target.addView(button(if (editEntry == null) "기록 저장하기" else "수정 내용 저장하기") {
            saveDiary()
        })

        if (editEntry != null) {   
            target.addView(TextView(this).apply {
                text = "이 기록 삭제하기"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(147, 88, 70))
                setPadding(dp(12), dp(13), dp(12), dp(13))
                background = rounded(Color.rgb(248, 238, 229), 10)
                setOnClickListener { deleteDiary(editEntry) }
            }, spaced(0))
        }
        refreshLocationWeather()
    }

        private fun showDatePicker() {
        val cal = Calendar.getInstance()
        try {
            val p = dateText.text.toString().split("-")
            cal.set(p[0].toInt(), p[1].toInt() - 1, p[2].toInt())
        } catch (_: Exception) {
        }

        fun daysIn(y: Int, m: Int): Int {
            val c = Calendar.getInstance()
            c.set(y, m - 1, 1, 12, 0, 0)
            return c.getActualMaximum(Calendar.DAY_OF_MONTH)
        }

        val initY = cal.get(Calendar.YEAR)
        val initM = cal.get(Calendar.MONTH) + 1
        val initD = cal.get(Calendar.DAY_OF_MONTH)

        val yearPicker = NumberPicker(this).apply {
            minValue = 1950
            maxValue = 2100
            value = initY
            wrapSelectorWheel = false
        }
        val monthPicker = NumberPicker(this).apply {
            minValue = 1
            maxValue = 12
            value = initM
            wrapSelectorWheel = true
        }
        val dayPicker = NumberPicker(this).apply {
            minValue = 1
            maxValue = daysIn(initY, initM)
            value = initD.coerceIn(1, daysIn(initY, initM))
            wrapSelectorWheel = true
        }

        fun syncDays() {
            val maxD = daysIn(yearPicker.value, monthPicker.value)
            dayPicker.maxValue = maxD
            if (dayPicker.value > maxD) dayPicker.value = maxD
        }
        yearPicker.setOnValueChangedListener { _, _, _ -> syncDays() }
        monthPicker.setOnValueChangedListener { _, _, _ -> syncDays() }

        fun unit(text: String) = TextView(this).apply {
            this.text = text
            textSize = 15f
            setTextColor(ink)
            setPadding(dp(2), 0, dp(8), 0)
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(12), dp(12), dp(4))
            addView(yearPicker)
            addView(unit("년"))
            addView(monthPicker)
            addView(unit("월"))
            addView(dayPicker)
            addView(unit("일"))
        }

        AlertDialog.Builder(this)
            .setTitle("기록 날짜 선택")
            .setView(row)
            .setPositiveButton("확인") { _, _ ->
                dateText.text = String.format(
                    Locale.US, "%04d-%02d-%02d",
                    yearPicker.value, monthPicker.value, dayPicker.value
                )
            }
            .setNegativeButton("취소", null)
            .show()
        }

    private fun saveDiary() {
        val title = titleInput.text.toString().trim()
        val body = bodyInput.text.toString().trim()
        if (title.isBlank() && body.isBlank()) {
            toast("제목이나 내용을 입력해 주세요.")
            return
        }
        val id = selectedId ?: System.currentTimeMillis()
        val item = DiaryEntry(id, dateText.text.toString(), title, body, selectedMood)
        val index = entries.indexOfFirst { it.id == id }
        if (index >= 0) entries[index] = item else entries.add(item)
        entries.sortByDescending { it.id }
        persistEntries()
        toast("일기가 저장되었습니다.")
        currentMode = 0
        showScreen()
    }

    private fun deleteDiary(item: DiaryEntry) {
        AlertDialog.Builder(this)
            .setMessage("이 일기를 삭제할까요?")
            .setNegativeButton("취소", null)
            .setPositiveButton("삭제") { _, _ ->
                entries.removeAll { it.id == item.id }
                persistEntries()
                selectedId = null
                showScreen()
                toast("일기를 삭제했습니다.")
            }
            .show()
    }

    private fun formatDateWithWeekday(value: String): String {
        return try {
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(value) ?: return value
            SimpleDateFormat("yyyy.MM.dd (E)", Locale.getDefault()).format(date)
        } catch (_: Exception) {
            value
        }
    }

    // ───────── 저장 / 불러오기 ─────────

    private fun entriesArray(): JSONArray {
        val array = JSONArray()
        entries.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("date", it.date)
                    .put("title", it.title)
                    .put("body", it.body)
                    .put("mood", it.mood)
            )
        }
        return array
    }

    private fun persistEntries() {
        val array = entriesArray()
        prefs.edit().putString("entries", array.toString()).apply()
        try {
            publicDiaryEntriesFile().writeText(JSONObject().put("entries", array).toString())
        } catch (_: Exception) {
        }
    }

    private fun parseEntriesJson(raw: String) {
        val array = JSONArray(raw)
        val list = (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            DiaryEntry(
                o.optLong("id", System.currentTimeMillis() + i),
                o.optString("date", today()),
                o.optString("title"),
                o.optString("body"),
                o.optString("mood", "차분함")
            )
        }
        entries.clear()
        entries.addAll(list.sortedByDescending { it.id })
    }

    private fun loadEntries() {
        val raw = prefs.getString("entries", null) ?: return
        try {
            parseEntriesJson(normalizeEntriesJson(raw))
        } catch (_: Exception) {
        }
    }

    private fun publicDiaryDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
        "DAYFLOW-Diary"
    ).apply { mkdirs() }

    private fun publicDiaryEntriesFile() = File(publicDiaryDir(), "entries.json")

    private fun readEntriesFromPublicStorage(): String? = try {
        publicDiaryEntriesFile().takeIf { it.exists() }?.readText()
    } catch (_: Exception) {
        null
    }

    private fun photoDir() = File(filesDir, "photos").apply { mkdirs() }

    private fun loadPhotos() {
        val found = linkedSetOf<String>()
        try {
            val saved = JSONArray(prefs.getString("photos", "[]"))
            for (i in 0 until saved.length()) found.add(saved.getString(i))
        } catch (_: Exception) {
        }
        listOf(photoDir(), File(publicDiaryDir(), "photos")).forEach { dir ->
            dir.listFiles()?.filter { it.isFile }?.forEach {
                found.add(Uri.fromFile(it).toString())
            }
        }
        photoUris.clear()
        photoUris.addAll(found)
    }

    private fun savePhotos() {
        prefs.edit().putString("photos", JSONArray(photoUris).toString()).apply()
    }

    // ───────── 백업 / 복원 ─────────

    private fun writeBackup(uri: Uri) {
        try {
            ZipOutputStream(contentResolver.openOutputStream(uri)!!).use { zip ->
                zip.putNextEntry(ZipEntry("entries.json"))
                zip.write(JSONObject().put("entries", entriesArray()).toString().toByteArray())
                zip.closeEntry()
                photoUris.forEachIndexed { i, p ->
                    try {
                        contentResolver.openInputStream(Uri.parse(p))?.use { stream ->
                            zip.putNextEntry(ZipEntry("photos/photo_$i.jpg"))
                            stream.copyTo(zip)
                            zip.closeEntry()
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            toast("백업했습니다.")
        } catch (_: Exception) {
            toast("백업에 실패했습니다.")
        }
    }

    private fun restoreDiaryBackup(uri: Uri, silent: Boolean = false): Boolean {
        var ok = false
        try {
            ZipInputStream(contentResolver.openInputStream(uri)!!).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val name = File(e.name).name
                    val ext = name.substringAfterLast('.').lowercase(Locale.ROOT)
                    if (ext == "json" && name.contains("entries")) {
                        mergeEntries(zip.readBytes().toString(Charsets.UTF_8))
                        ok = true
                    } else if (!e.isDirectory && ext in listOf("jpg", "jpeg", "png", "webp")) {
                        File(photoDir(), name).outputStream().use { zip.copyTo(it) }
                        ok = true
                    }
                }
            }
            loadPhotos()
        } catch (_: Exception) {
        }
        if (!silent) toast(if (ok) "복원했습니다." else "복원할 수 없는 파일입니다.")
        return ok
    }

    private fun mergeEntries(raw: String) {
        val old = entries.toList()
        parseEntriesJson(normalizeEntriesJson(raw))
        val merged = (entries + old).distinctBy { it.id }.sortedByDescending { it.id }
        entries.clear()
        entries.addAll(merged)
        persistEntries()
    }

    private fun showBackupRestoreDialog() {
        AlertDialog.Builder(this)
            .setTitle("데이터 백업 · 복원")
            .setItems(arrayOf("백업 파일 만들기", "백업에서 복원")) { _, which ->
                if (which == 0) {
                    launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/zip"
                        putExtra(Intent.EXTRA_TITLE, "dayflow-backup-${today()}.zip")
                    }, BACKUP_CREATE_REQUEST)
                } else {
                    launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }, BACKUP_RESTORE_REQUEST)
                }
            }
            .show()
    }

    @Suppress("DEPRECATION")
    private fun launch(intent: Intent, code: Int) {
        externalFlowInProgress = true
        try {
            startActivityForResult(intent, code)
        } catch (_: Exception) {
            externalFlowInProgress = false
            toast("화면을 열 수 없습니다.")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        externalFlowInProgress = false
        if (resultCode != RESULT_OK || data == null) return

        if (requestCode == PHOTO_PICK_REQUEST) {
            val picked = mutableListOf<Uri>()
            val clip = data.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) picked.add(clip.getItemAt(i).uri)
            } else {
                data.data?.let { picked.add(it) }
            }
            picked.forEach {
                try {
                    contentResolver.takePersistableUriPermission(
                        it, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }
                if (it.toString() !in photoUris) photoUris.add(it.toString())
            }
            savePhotos()
        } else {
            val uri = data.data ?: return
            if (requestCode == BACKUP_CREATE_REQUEST) {
                writeBackup(uri)
            } else if (requestCode == BACKUP_RESTORE_REQUEST ||
                requestCode == REINSTALL_RECOVER_REQUEST
            ) {
                val text = try {
                    contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    }
                } catch (_: Exception) {
                    null
                }
                val first = text?.trim()?.firstOrNull()
                if (first == '{' || first == '[') {
                    try {
                        mergeEntries(text!!)
                        toast("복원했습니다.")
                    } catch (_: Exception) {
                        toast("복원할 수 없는 파일입니다.")
                    }
                } else {
                    restoreDiaryBackup(uri)
                }
            }
        }
        if (isAuthenticated) showScreen()
    }

    // ───────── 기록 보기 / 메모 모음 ─────────

    private fun showHistory() {
        if (entries.isEmpty()) {
            toast("저장된 기록이 없습니다.")
            return
        }
        val labels = entries.map { "${formatDateWithWeekday(it.date)}  ${it.title}" }
        AlertDialog.Builder(this)
            .setTitle("기록 보기")
            .setItems(labels.toTypedArray()) { _, i -> edit(entries[i]) }
            .show()
    }

    private fun edit(item: DiaryEntry) {
        currentMode = 0
        showScreen()
        buildDiary(content, item)
    }

    private fun buildMemoCollection(target: LinearLayout, postIt: Boolean) {
        target.removeAllViews()
        val search = EditText(this).apply {
            hint = "기록 검색"
            setText(searchQuery)
            setSingleLine(true)
            setTextColor(ink)
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun render() {
            list.removeAllViews()
            entries.filter {
                it.title.contains(searchQuery, true) || it.body.contains(searchQuery, true)
            }.forEach { item ->
                list.addView(TextView(this).apply {
                    text = "${formatDateWithWeekday(item.date)} · ${item.mood}\n" +
                        "${item.title}\n\n${item.body}"
                    textSize = 14f
                    setTextColor(ink)
                    maxLines = if (postIt) 7 else 20
                    background = rounded(
                        if (postIt) Color.rgb(255, 236, 160) else paper, 12
                    )
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                    setOnClickListener { edit(item) }
                }, LinearLayout.LayoutParams(-1, -2).apply {
                    setMargins(0, dp(6), 0, dp(6))
                })
            }
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString() ?: ""
                render()
            }
        })
        target.addView(search)
        target.addView(list)
        render()
    }

    private fun button(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        textSize = 14f
        background = metallicOlive(14)
        setPadding(dp(10), dp(15), dp(10), dp(15))
        elevation = dp(5).toFloat()
        layoutParams = spaced(10)
        setOnClickListener { action() }
    }

    // ───────── 사진첩 ─────────

    private fun buildPhotoAlbum(target: LinearLayout) {
        target.removeAllViews()
        target.addView(button("사진 추가") {
            launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }, PHOTO_PICK_REQUEST)
        })
        target.addView(button("동영상첩 열기") {
            startActivity(Intent(this, VideoGalleryActivity::class.java))
        })

        photoUris.toList().forEach { value ->
            val image = ImageView(this).apply {
                adjustViewBounds = true
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage("사진첩에서 뺄까요?")
                        .setNegativeButton("취소", null)
                        .setPositiveButton("빼기") { _, _ ->
                            val uri = Uri.parse(value)
                            if (uri.scheme == "file") uri.path?.let { File(it).delete() }
                            photoUris.remove(value)
                            savePhotos()
                            showScreen()
                        }
                        .show()
                    true
                }
            }
            try {
                val options = BitmapFactory.Options().apply { inSampleSize = 4 }
                contentResolver.openInputStream(Uri.parse(value))?.use {
                    image.setImageBitmap(BitmapFactory.decodeStream(it, null, options))
                }
            } catch (_: Throwable) {
            }
            target.addView(image, spaced(10))
        }
    }

    private fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun diaryStreakMessage(): String {
        val dates = entries.map { it.date }.toSet()
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val day = Calendar.getInstance()
        if (today() !in dates) day.add(Calendar.DATE, -1)
        var count = 0
        while (format.format(day.time) in dates) {
            count++
            day.add(Calendar.DATE, -1)
        }
        return if (count > 0) "연속 ${count}일째 기록 중이에요." else "오늘부터 다시 기록해 볼까요?"
    }

    // ───────── 위치 및 날씨 ─────────

    private fun hasLocationPermission(): Boolean =
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun refreshLocationWeather() {
        if (!::diaryWeatherText.isInitialized) return
        if (!hasLocationPermission()) {
            diaryWeatherText.text = "📍 위치 권한이 필요합니다"
            return
        }
        try {
            val manager = getSystemService(LOCATION_SERVICE) as LocationManager
            val last = manager.getProviders(true)
                .mapNotNull { manager.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
            if (last != null) {
                fetchWeather(last)
                return
            }
            if (!manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                diaryWeatherText.text = "📍 위치를 확인할 수 없습니다"
                return
            }
            removeWeatherLocationUpdates()
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    removeWeatherLocationUpdates()
                    fetchWeather(location)
                }
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            }
            weatherLocationListener = listener
            manager.requestLocationUpdates(
                LocationManager.NETWORK_PROVIDER, 0L, 0f, listener, Looper.getMainLooper()
            )
        } catch (_: Exception) {
            diaryWeatherText.text = "📍 위치 확인 실패"
        }
    }

    private fun removeWeatherLocationUpdates() {
        val listener = weatherLocationListener ?: return
        try {
            (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(listener)
        } catch (_: Exception) {
        }
        weatherLocationListener = null
    }

    @Suppress("DEPRECATION")
    private fun fetchWeather(location: Location) {
        Thread {
            val place = try {
                Geocoder(this, Locale.KOREA)
                    .getFromLocation(location.latitude, location.longitude, 1)
                    ?.firstOrNull()
                    ?.let { it.locality ?: it.adminArea }
            } catch (_: Exception) {
                null
            } ?: "현재 위치"

            val weather = try {
                val url = "https://api.open-meteo.com/v1/forecast?latitude=${location.latitude}" +
                    "&longitude=${location.longitude}&current_weather=true"
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                val now = JSONObject(
                    connection.inputStream.bufferedReader().use { it.readText() }
                ).getJSONObject("current_weather")
                val sky = when (now.getInt("weathercode")) {
                    0 -> "맑음"
                    1, 2, 3 -> "구름"
                    45, 48 -> "안개"
                    71, 73, 75, 77, 85, 86 -> "눈"
                    else -> "비"
                }
                "$sky ${now.getDouble("temperature")}°C"
            } catch (_: Exception) {
                "날씨 확인 실패"
            }

            runOnUiThread { diaryWeatherText.text = "📍 $place · $weather" }
        }.start()
    }

    // ───────── 공통 디자인 ─────────

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun gradient(radius: Int, vararg colors: Int) =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
            cornerRadius = dp(radius).toFloat()
        }

    // 입체적인 메탈릭 올리브 골드 버튼
    private fun metallicOlive(radius: Int) =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(190, 177, 111),
                Color.rgb(133, 128, 76),
                Color.rgb(83, 82, 48)
            )
        ).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(2), Color.rgb(204, 174, 103))
        }

    // 은은한 아이보리 실버 버튼
    private fun softSilver(radius: Int) =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(255, 254, 248),
                Color.rgb(225, 219, 204)
            )
        ).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), Color.rgb(224, 213, 187))
        }
}
