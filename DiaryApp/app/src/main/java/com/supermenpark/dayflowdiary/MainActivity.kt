package com.supermenpark.dayflowdiary

import android.Manifest
import android.animation.ValueAnimator
import android.app.AlertDialog
import android.app.DatePickerDialog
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
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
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
import java.util.concurrent.Executor
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.max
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

    private var biometricExecutor: Executor? = null
    private var biometricPrompt: BiometricPrompt? = null

    private val moodOptions = listOf("차분함", "좋음", "설렘", "피곤함", "감사")

    // 샴페인 골드 · 올리브 · 웜 아이보리 컬러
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

    /**
     * 타이틀 전용 금빛 애니메이션
     * 버튼에는 움직이는 애니메이션을 적용하지 않습니다.
     */
    private class GoldShimmerTextView(context: Context) : TextView(context) {
        private val shaderMatrix = Matrix()
        private var goldShader: LinearGradient? = null
        private var shimmerProgress = 0.5f

        private val shimmerAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 4200L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                shimmerProgress = anim.animatedValue as Float
                updateShaderTransform()
                invalidate()
            }
        }

        init {
            typeface = Typeface.create("serif", Typeface.BOLD)
            setShadowLayer(4f, 0f, 1f, Color.argb(120, 42, 31, 12))
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w > 0 && h > 0) {
                val deepGold = Color.rgb(168, 126, 48)
                val richGold = Color.rgb(225, 190, 108)
                val brightGold = Color.rgb(255, 238, 178)
                goldShader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    h.toFloat(),
                    intArrayOf(brightGold, richGold, deepGold, richGold),
                    floatArrayOf(0.0f, 0.35f, 0.75f, 1.0f),
                    Shader.TileMode.MIRROR
                )
                paint.shader = goldShader
                updateShaderTransform()
            }
        }

        private fun updateShaderTransform() {
            val h = height.toFloat()
            if (h <= 0f || goldShader == null) return
            val verticalShift = (shimmerProgress - 0.5f) * (h * 0.45f)
            val scaleFactor = 1.0f + ((shimmerProgress - 0.5f) * 0.08f)
            shaderMatrix.reset()
            shaderMatrix.setScale(1.0f, scaleFactor, width / 2f, height / 2f)
            shaderMatrix.postTranslate(0f, verticalShift)
            goldShader?.setLocalMatrix(shaderMatrix)
        }

        override fun onDraw(canvas: Canvas) {
            if (goldShader != null && paint.shader == null) {
                paint.shader = goldShader
            }
            super.onDraw(canvas)
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (!shimmerAnimator.isStarted) {
                shimmerAnimator.start()
            }
        }

        override fun onDetachedFromWindow() {
            shimmerAnimator.cancel()
            super.onDetachedFromWindow()
        }

        fun stopAnimation() {
            shimmerAnimator.cancel()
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

        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(pageBackground)
            }
        )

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
        layout.addView(
            TextView(this).apply {
                text = "이전 실행에서 앱이 멈춘 원인입니다.\n이 화면을 캡처해서 보내주세요."
                textSize = 15f
                setTextColor(Color.BLACK)
                setPadding(0, 0, 0, 20)
            }
        )
        layout.addView(
            Button(this).apply {
                text = "기록 지우고 앱 다시 시작"
                isAllCaps = false
                setOnClickListener {
                    getSharedPreferences("crash_log", MODE_PRIVATE)
                        .edit().remove("trace").commit()
                    recreate()
                }
            }
        )
        val scroll = ScrollView(this)
        scroll.addView(
            TextView(this).apply {
                text = trace
                textSize = 11f
                setTextColor(Color.BLACK)
                setTextIsSelectable(true)
            }
        )
        layout.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(layout)
    }

    private fun showErrorScreen(message: String) {
        setContentView(
            TextView(this).apply {
                text = message
                textSize = 14f
                setTextColor(Color.BLACK)
                setBackgroundColor(Color.WHITE)
                setTextIsSelectable(true)
                setPadding(40, 100, 40, 40)
            }
        )
    }

    private fun ensureLockCover(): FrameLayout {
        val existing = lockCover
        if (existing != null) return existing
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
        layout.addView(
            TextView(this).apply {
                text = message
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.GRAY)
                setPadding(0, 0, 0, dp(24))
            }
        )
        layout.addView(
            Button(this).apply {
                text = "다시 인증하기"
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = metallicOlive(10)
                elevation = dp(4).toFloat()
                setOnClickListener { startAuthentication() }
            },
            LinearLayout.LayoutParams(-1, dp(52))
        )
        if (allowCredential) {
            layout.addView(
                Button(this).apply {
                    text = "화면 잠금(PIN·패턴)으로 열기"
                    isAllCaps = false
                    setTextColor(ink)
                    background = softSilver(10)
                    elevation = dp(3).toFloat()
                    setOnClickListener { startCredentialAuthentication() }
                },
                LinearLayout.LayoutParams(-1, dp(52)).apply {
                    setMargins(0, dp(12), 0, 0)
                }
            )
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
        val waitingPermission = try {
            ensureRuntimePermissions()
        } catch (_: Throwable) {
            false
        }
        if (!waitingPermission) {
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
    }    // ───────── 지문 인증 ─────────

    private fun startAuthentication() {
        if (isAuthenticated || authInProgress) return
        try {
            val manager = BiometricManager.from(this)
            val strong = manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG
            )
            if (strong == BiometricManager.BIOMETRIC_SUCCESS) {
                authenticateWithBiometricPrompt(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG,
                    false
                )
                return
            }
            val weak = manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            if (weak == BiometricManager.BIOMETRIC_SUCCESS) {
                authenticateWithBiometricPrompt(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK,
                    false
                )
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
            val biometricMissing =
                weak == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ||
                    weak == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ||
                    weak == BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED
            showLockScreen(message, biometricMissing && canUseDeviceCredential())
        } catch (e: Throwable) {
            showLockScreen(
                "생체 인증을 시작하지 못했습니다.\n${e.javaClass.simpleName}"
            )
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
            showLockScreen(
                "인증을 시작하지 못했습니다.\n${e.javaClass.simpleName}"
            )
        }
    }

    private fun authenticateWithBiometricPrompt(
        authenticators: Int,
        useCredential: Boolean
    ) {
        val executor = ContextCompat.getMainExecutor(this)
        biometricExecutor = executor

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(
                result: BiometricPrompt.AuthenticationResult
            ) {
                super.onAuthenticationSucceeded(result)
                authInProgress = false
                if (lockCover != null) {
                    unlockApp()
                } else {
                    openApp()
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
                        else ->
                            "생체 인증 오류\n$errString"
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

        val promptInfo = builder.build()
        val prompt = BiometricPrompt(this, executor, callback)
        biometricPrompt = prompt
        authInProgress = true
        try {
            prompt.authenticate(promptInfo)
        } catch (e: Throwable) {
            authInProgress = false
            throw e
        }
    }

    // ───────── 생명주기 ─────────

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
                if (hasAllFilesAccess()) {
                    if (!autoRecover()) {
                        Toast.makeText(
                            this,
                            "자동으로 찾은 이전 기록이 없습니다.\n백업 파일을 직접 선택해 주세요.",
                            Toast.LENGTH_LONG
                        ).show()
                        openRecoveryFilePicker()
                    }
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

    // ───────── 권한 / 재설치 자동 복원 ─────────

    private fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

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
        if (requestCode != LOCATION_PERMISSION_REQUEST) return
        if (!isAuthenticated) return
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
        val searchDirs = listOfNotNull(
            try { publicDiaryDir() } catch (_: Exception) { null },
            try {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            } catch (_: Exception) { null }
        )
        return searchDirs
            .flatMap { dir ->
                if (dir.exists() && dir.isDirectory) {
                    dir.listFiles()?.filter { file ->
                        file.isFile &&
                            file.length() > 0L &&
                            file.name.lowercase(Locale.ROOT).endsWith(".zip") &&
                            file.name.lowercase(Locale.ROOT).contains("dayflow")
                    } ?: emptyList()
                } else {
                    emptyList()
                }
            }
            .maxByOrNull { it.lastModified() }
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
            val latestZip = findLatestBackupZip()
            if (latestZip != null && restoreDiaryBackup(Uri.fromFile(latestZip), silent = true)) {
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
            Toast.makeText(
                this,
                "이전 일기 ${entries.size}개와 사진 ${photoUris.size}장을 복원했습니다.",
                Toast.LENGTH_LONG
            ).show()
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
        val needAllFiles = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            !Environment.isExternalStorageManager()
        val builder = AlertDialog.Builder(this)
            .setTitle("이전 일기 가져오기")
        if (needAllFiles) {
            builder
                .setMessage(
                    "앱을 다시 설치하셨다면 이전 일기와 사진을 자동으로 찾아올 수 있어요.\n\n" +
                        "다음 화면에서 'DAYFLOW Diary'의 파일 접근을 허용하고 돌아오면 바로 복원됩니다."
                )
                .setPositiveButton("자동으로 찾기") { _, _ -> openAllFilesSettings() }
                .setNeutralButton("파일 직접 선택") { _, _ -> openRecoveryFilePicker() }
        } else {
            builder
                .setMessage(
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
                startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                )
            } catch (_: Exception) {
                waitingAllFilesGrant = false
                externalFlowInProgress = false
                Toast.makeText(
                    this,
                    "설정 화면을 열 수 없습니다. 파일 직접 선택을 이용해 주세요.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun openRecoveryFilePicker() {
        try {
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
            externalFlowInProgress = true
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REINSTALL_RECOVER_REQUEST)
        } catch (_: Exception) {
            externalFlowInProgress = false
            Toast.makeText(
                this,
                "파일 선택 기능을 열 수 없습니다.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }    // ───────── 화면 구성 ─────────

    private fun showScreen() {
        if (!isAuthenticated) return

        drawerOpen = false
        lockCover = null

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
            try {
                val connection =
                    URL(urls[index]).openConnection() as HttpURLConnection

                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                connection.doInput = true
                connection.connect()

                val bitmap = BitmapFactory.decodeStream(connection.inputStream)
                connection.disconnect()

                if (bitmap != null) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            target.setImageBitmap(bitmap)
                        }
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
        }

        val titleView = GoldShimmerTextView(this).apply {
            text = "DAYFLOW"
            textSize = 25f
            setPadding(dp(5), dp(12), dp(5), dp(5))
        }

        drawerTitleView = titleView
        drawerPanel.addView(titleView)

        drawerPanel.addView(
            TextView(this).apply {
                text = "D I A R Y"
                textSize = 11f
                setTextColor(Color.rgb(215, 205, 184))
                setPadding(dp(7), 0, 0, dp(35))
            }
        )

        val items = listOf(
            "일기 쓰기" to 0,
            "세로 메모지" to 1,
            "포스트잇 모아보기" to 2,
            "사진첩" to 3
        )

        items.forEach { (label, mode) ->
            drawerPanel.addView(
                TextView(this).apply {
                    text = label
                    textSize = 15f
                    setTextColor(Color.rgb(248, 240, 222))
                    setPadding(dp(14), dp(16), dp(14), dp(16))
                    background = rounded(
                        if (currentMode == mode) {
                            Color.rgb(91, 78, 54)
                        } else {
                            Color.TRANSPARENT
                        },
                        10
                    )
                    setOnClickListener {
                        currentMode = mode
                        selectedPhotoUris.clear()
                        closeDrawer()
                        showScreen()
                    }
                },
                LinearLayout.LayoutParams(-1, -2).apply {
                    setMargins(0, dp(3), 0, dp(3))
                }
            )
        }

        val spacer = View(this)

        drawerPanel.addView(
            spacer,
            LinearLayout.LayoutParams(1, 0, 1f)
        )

        listOf(
            "데이터 백업 · 복원" to {
                closeDrawer()
                showBackupRestoreDialog()
            },
            "기록 보기" to {
                closeDrawer()
                showHistory()
            }
        ).forEach { (label, action) ->
            drawerPanel.addView(
                TextView(this).apply {
                    text = label
                    textSize = 14f
                    setTextColor(Color.rgb(225, 195, 137))
                    setPadding(dp(14), dp(15), dp(14), dp(15))
                    setOnClickListener { action() }
                }
            )
        }

        scrim = View(this).apply {
            setBackgroundColor(0x88000000.toInt())
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }

        root.addView(scrim, FrameLayout.LayoutParams(-1, -1))

        root.addView(
            drawerPanel,
            FrameLayout.LayoutParams(
                dp(drawerWidth),
                -1,
                Gravity.START
            ).apply {
                gravity = Gravity.START
            }
        )

        drawerPanel.translationX = -dp(drawerWidth).toFloat()

        menuHandle = TextView(this).apply {
            text = "☰"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(225, 195, 137))
            background = rounded(drawerColor, 10)
            elevation = dp(6).toFloat()
            setOnClickListener {
                if (drawerOpen) closeDrawer() else openDrawer()
            }
        }

        root.addView(
            menuHandle,
            FrameLayout.LayoutParams(
                dp(48),
                dp(48),
                Gravity.TOP or Gravity.START
            ).apply {
                setMargins(dp(12), dp(12), 0, 0)
            }
        )
    }

    private fun openDrawer() {
        if (!::drawerPanel.isInitialized || drawerOpen) return

        drawerOpen = true
        scrim.visibility = View.VISIBLE

        drawerPanel.animate()
            .translationX(0f)
            .setDuration(220)
            .start()
    }

    private fun closeDrawer() {
        if (!::drawerPanel.isInitialized || !drawerOpen) return

        drawerOpen = false

        drawerPanel.animate()
            .translationX(-dp(drawerWidth).toFloat())
            .setDuration(220)
            .withEndAction {
                if (!drawerOpen) scrim.visibility = View.GONE
            }
            .start()
    }

    // ───────── 일기 작성 화면 ─────────

    private fun buildDiary(
        target: LinearLayout,
        editEntry: DiaryEntry? = null
    ) {
        target.removeAllViews()

        selectedId = editEntry?.id
        selectedMood = editEntry?.mood ?: "차분함"

        target.addView(
            GoldShimmerTextView(this).apply {
                text = "TODAY'S DIARY"
                textSize = 23f
                typeface = Typeface.create("serif", Typeface.BOLD)
                letterSpacing = 0.08f
                setPadding(dp(4), dp(8), dp(4), dp(5))
            }
        )

        target.addView(
            TextView(this).apply {
                text = "오늘의 순간을 천천히 기록해 보세요."
                textSize = 13f
                setTextColor(Color.rgb(133, 119, 99))
                setPadding(dp(5), 0, dp(5), dp(15))
            }
        )

        diaryWeatherText = TextView(this).apply {
            text = "📍 지역 확인 중 · 날씨 확인 중"
            textSize = 12f
            setTextColor(Color.rgb(133, 119, 99))
            setPadding(dp(5), 0, dp(5), dp(12))
        }

        target.addView(diaryWeatherText)

        val dateLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(paper, 12)
            setPadding(dp(15), dp(13), dp(15), dp(13))
            elevation = dp(2).toFloat()
        }

        dateText = TextView(this).apply {
            text = editEntry?.date ?: today()
            textSize = 14f
            setTextColor(ink)
            typeface = Typeface.create("serif", Typeface.BOLD)
            setOnClickListener { showDatePicker() }
        }

        dateLayout.addView(
            TextView(this).apply {
                text = "기록 날짜"
                textSize = 12f
                setTextColor(accent)
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        dateLayout.addView(dateText)

        target.addView(
            dateLayout,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(14))
            }
        )

        target.addView(
            TextView(this).apply {
                text = "오늘의 기분"
                textSize = 13f
                setTextColor(ink)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(4), dp(8), dp(4), dp(8))
            }
        )

        val moodRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        moodOptions.forEach { mood ->
            val chip = TextView(this).apply {
                text = mood
                textSize = 11f
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(10), dp(8), dp(10))
                setTextColor(if (selectedMood == mood) Color.WHITE else ink)
                background = if (selectedMood == mood) {
                    metallicOlive(18)
                } else {
                    softSilver(18)
                }
                setOnClickListener {
                    selectedMood = mood
                    buildDiary(target, currentEntryFromInputs())
                }
            }

            moodRow.addView(
                chip,
                LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                    setMargins(dp(2), 0, dp(2), 0)
                }
            )
        }

        target.addView(
            moodRow,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(16))
            }
        )

        target.addView(
            TextView(this).apply {
                text = diaryStreakMessage()
                textSize = 12f
                setTextColor(accent)
                setPadding(dp(5), 0, dp(5), dp(14))
            }
        )

        val titleCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(paper, 12)
            setPadding(dp(15), dp(12), dp(15), dp(12))
            elevation = dp(2).toFloat()
        }

        titleCard.addView(
            TextView(this).apply {
                text = "제목"
                textSize = 12f
                setTextColor(accent)
            }
        )

        titleInput = EditText(this).apply {
            hint = "오늘 하루를 한 문장으로"
            setText(editEntry?.title ?: "")
            textSize = 16f
            setTextColor(ink)
            setHintTextColor(Color.rgb(177, 164, 143))
            setSingleLine(true)
            background = ColorDrawable(Color.TRANSPARENT)
            setPadding(0, dp(8), 0, dp(5))
        }

        titleCard.addView(titleInput)

        target.addView(
            titleCard,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(12))
            }
        )        titleInput = EditText(this).apply {
            hint = "오늘 하루를 한 문장으로"
            setText(editEntry?.title ?: "")
            textSize = 16f
            setTextColor(ink)
            setHintTextColor(Color.rgb(177, 164, 143))
            setSingleLine(true)
            background = ColorDrawable(Color.TRANSPARENT)
            setPadding(0, dp(8), 0, dp(5))
        }
        titleCard.addView(titleInput)
        target.addView(
            titleCard,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(12))
            }
        )

        val bodyCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(paper, 12)
            setPadding(dp(15), dp(12), dp(15), dp(12))
            elevation = dp(2).toFloat()
        }
        bodyCard.addView(
            TextView(this).apply {
                text = "오늘의 이야기"
                textSize = 12f
                setTextColor(accent)
            }
        )
        bodyInput = EditText(this).apply {
            hint = "오늘 있었던 일과 마음을 자유롭게 적어보세요."
            setText(editEntry?.body ?: "")
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(Color.rgb(177, 164, 143))
            gravity = Gravity.TOP
            minLines = 10
            setLineSpacing(dp(5).toFloat(), 1.1f)
            background = ColorDrawable(Color.TRANSPARENT)
            setPadding(0, dp(10), 0, dp(8))
        }
        bodyCard.addView(
            bodyInput,
            LinearLayout.LayoutParams(-1, -2)
        )
        target.addView(
            bodyCard,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(15))
            }
        )

        val saveButton = TextView(this).apply {
            text = if (editEntry == null) "기록 저장하기" else "수정 내용 저장하기"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(16), dp(12), dp(16))
            background = metallicOlive(12)
            elevation = dp(4).toFloat()
            setOnClickListener { saveDiary() }
        }
        target.addView(
            saveButton,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(12))
            }
        )

        if (editEntry != null) {
            target.addView(
                TextView(this).apply {
                    text = "이 기록 삭제하기"
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTextColor(Color.rgb(147, 88, 70))
                    setPadding(dp(12), dp(13), dp(12), dp(13))
                    background = rounded(Color.rgb(248, 238, 229), 10)
                    setOnClickListener { deleteDiary(editEntry) }
                },
                LinearLayout.LayoutParams(-1, -2)
            )
        }

        refreshLocationWeather()
    }

    private fun currentEntryFromInputs(): DiaryEntry? {
        val id = selectedId ?: return null
        return DiaryEntry(
            id,
            dateText.text.toString(),
            titleInput.text.toString(),
            bodyInput.text.toString(),
            selectedMood
        )
    }

    private fun showDatePicker() {
        val parts = dateText.text.toString().split("-")
        val calendar = Calendar.getInstance()
        try {
            calendar.set(
                parts[0].toInt(),
                parts[1].toInt() - 1,
                parts[2].toInt()
            )
        } catch (_: Exception) {
        }
        DatePickerDialog(
            this,
            { _, year, month, day ->
                dateText.text = String.format(
                    Locale.getDefault(),
                    "%04d-%02d-%02d",
                    year,
                    month + 1,
                    day
                )
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun saveDiary() {
        val title = titleInput.text.toString().trim()
        val body = bodyInput.text.toString().trim()
        if (title.isBlank() && body.isBlank()) {
            Toast.makeText(
                this,
                "제목이나 내용을 입력해 주세요.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val id = selectedId ?: System.currentTimeMillis()
        val item = DiaryEntry(
            id,
            dateText.text.toString(),
            title,
            body,
            selectedMood
        )
        val index = entries.indexOfFirst { it.id == id }
        if (index >= 0) {
            entries[index] = item
        } else {
            entries.add(item)
        }
        entries.sortByDescending { it.id }
        persistEntries()
        selectedId = id
        Toast.makeText(
            this,
            "일기가 저장되었습니다.",
            Toast.LENGTH_SHORT
        ).show()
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
                Toast.makeText(
                    this,
                    "일기를 삭제했습니다.",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .show()
    }

    private fun formatDateWithWeekday(value: String): String {
        return try {
            val date = SimpleDateFormat(
                "yyyy-MM-dd",
                Locale.getDefault()
            ).parse(value) ?: return value
            SimpleDateFormat(
                "yyyy.MM.dd (E)",
                Locale.getDefault()
            ).format(date)
        } catch (_: Exception) {
            value
        }
    }

    private fun persistEntries() {
        try {
            val array = JSONArray()
            entries.forEach { item ->
                array.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("date", item.date)
                        put("title", item.title)
                        put("body", item.body)
                        put("mood", item.mood)
                    }
                )
            }
            prefs.edit().putString("entries", array.toString()).apply()

            try {
                publicDiaryEntriesFile().writeText(
                    JSONObject().put("entries", array).toString(),
                    Charsets.UTF_8
                )
            } catch (_: Exception) {
            }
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
            val a = JSONArray(prefs.getString("photos", "[]"))
            for (i in 0 until a.length()) {
                found.add(a.getString(i))
            }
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

    private fun writeBackup(uri: Uri) {
        try {
            ZipOutputStream(contentResolver.openOutputStream(uri)!!).use { zip ->
                val array = JSONArray(prefs.getString("entries", "[]"))
                zip.putNextEntry(ZipEntry("entries.json"))
                zip.write(
                    JSONObject().put("entries", array)
                        .toString().toByteArray()
                )
                zip.closeEntry()

                photoUris.forEachIndexed { i, p ->
                    try {
                        contentResolver.openInputStream(Uri.parse(p))?.use { input ->
                            zip.putNextEntry(ZipEntry("photos/photo_$i.jpg"))
                            input.copyTo(zip)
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

    private fun restoreDiaryBackup(
        uri: Uri,
        silent: Boolean = false
    ): Boolean {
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
                    } else if (
                        !e.isDirectory &&
                        ext in listOf("jpg", "jpeg", "png", "webp")
                    ) {
                        File(photoDir(), name).outputStream().use {
                            zip.copyTo(it)
                        }
                        ok = true
                    }
                }
            }
            loadPhotos()
        } catch (_: Exception) {
        }

        if (!silent) {
            toast(if (ok) "복원했습니다." else "복원할 수 없는 파일입니다.")
        }
        return ok
    }

    private fun mergeEntries(raw: String) {
        val old = entries.toList()
        parseEntriesJson(normalizeEntriesJson(raw))
        val merged = (entries + old)
            .distinctBy { it.id }
            .sortedByDescending { it.id }

        entries.clear()
        entries.addAll(merged)
        persistEntries()
    }

    private fun showBackupRestoreDialog() {
        AlertDialog.Builder(this)
            .setTitle("데이터 백업 · 복원")
            .setItems(
                arrayOf("백업 파일 만들기", "백업에서 복원")
            ) { _, which ->
                if (which == 0) {
                    launch(
                        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "application/zip"
                            putExtra(
                                Intent.EXTRA_TITLE,
                                "dayflow-backup-${today()}.zip"
                            )
                        },
                        BACKUP_CREATE_REQUEST
                    )
                } else {
                    launch(
                        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        },
                        BACKUP_RESTORE_REQUEST
                    )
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
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)
        externalFlowInProgress = false

        if (resultCode != RESULT_OK || data == null) return

        if (requestCode == PHOTO_PICK_REQUEST) {
            val picked = mutableListOf<Uri>()
            val clip = data.clipData

            if (clip != null) {
                for (i in 0 until clip.itemCount) {
                    picked.add(clip.getItemAt(i).uri)
                }
            } else {
                data.data?.let { picked.add(it) }
            }

            picked.forEach {
                try {
                    contentResolver.takePersistableUriPermission(
                        it,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }

                if (it.toString() !in photoUris) {
                    photoUris.add(it.toString())
                }
            }
            savePhotos()
        } else {
            val uri = data.data ?: return

            when (requestCode) {        target.addView(
            titleCard,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(12))
            }
        )
    }

    // ───────── 백업 및 파일 선택 결과 ─────────

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK) return

        val uri = data?.data

        when (requestCode) {
            BACKUP_CREATE_REQUEST -> {
                if (uri != null) {
                    writeBackup(uri)
                }
            }

            BACKUP_RESTORE_REQUEST,
            REINSTALL_RECOVER_REQUEST -> {
                if (uri == null) {
                    toast("파일을 선택하지 않았습니다.")
                    return
                }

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
                        showScreen()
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

    // ───────── 기록 보기 ─────────

    private fun showHistory() {
        if (entries.isEmpty()) {
            return toast("저장된 기록이 없습니다.")
        }

        val labels = entries.map {
            "${formatDateWithWeekday(it.date)}  ${it.title}"
        }

        AlertDialog.Builder(this)
            .setTitle("기록 보기")
            .setItems(labels.toTypedArray()) { _, i ->
                edit(entries[i])
            }
            .show()
    }

    private fun edit(item: DiaryEntry) {
        currentMode = 0
        showScreen()
        buildDiary(content, item)
    }

    // ───────── 메모 및 포스트잇 모음 ─────────

    private fun buildMemoCollection(
        target: LinearLayout,
        postIt: Boolean
    ) {
        target.removeAllViews()

        val search = EditText(this).apply {
            hint = "기록 검색"
            setText(searchQuery)
            setSingleLine(true)
            setTextColor(ink)
        }

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun render() {
            list.removeAllViews()

            entries.filter {
                it.title.contains(searchQuery, true) ||
                    it.body.contains(searchQuery, true)
            }.forEach { item ->
                list.addView(
                    TextView(this).apply {
                        text =
                            "${formatDateWithWeekday(item.date)} · ${item.mood}\n" +
                            "${item.title}\n\n${item.body}"
                        textSize = 14f
                        setTextColor(ink)
                        maxLines = if (postIt) 7 else 20
                        background = rounded(
                            if (postIt) {
                                Color.rgb(255, 236, 160)
                            } else {
                                paper
                            },
                            12
                        )
                        setPadding(
                            dp(16),
                            dp(16),
                            dp(16),
                            dp(16)
                        )
                        setOnClickListener {
                            edit(item)
                        }
                    },
                    LinearLayout.LayoutParams(-1, -2).apply {
                        setMargins(0, dp(6), 0, dp(6))
                    }
                )
            }
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {}

            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString() ?: ""
                render()
            }
        })

        target.addView(search)
        target.addView(list)
        render()
    }

    // ───────── 공통 버튼 ─────────

    private fun button(
        label: String,
        action: () -> Unit
    ) = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        textSize = 14f
        background = metallicOlive(12)
        setPadding(dp(10), dp(14), dp(10), dp(14))
        elevation = dp(4).toFloat()

        layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, 0, 0, dp(10))
        }

        setOnClickListener {
            action()
        }
    }

    // ───────── 사진첩 ─────────

    private fun buildPhotoAlbum(target: LinearLayout) {
        target.removeAllViews()

        target.addView(button("사진 추가") {
            launch(
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                },
                PHOTO_PICK_REQUEST
            )
        })

        target.addView(button("동영상첩 열기") {
            startActivity(
                Intent(this, VideoGalleryActivity::class.java)
            )
        })

        photoUris.toList().forEach { value ->
            val image = ImageView(this).apply {
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER

                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage("사진첩에서 뺄까요?")
                        .setNegativeButton("취소", null)
                        .setPositiveButton("빼기") { _, _ ->
                            val uri = Uri.parse(value)

                            if (uri.scheme == "file") {
                                uri.path?.let { File(it).delete() }
                            }

                            photoUris.remove(value)
                            savePhotos()
                            showScreen()
                        }
                        .show()
                    true
                }
            }

            try {
                val options = BitmapFactory.Options().apply {
                    inSampleSize = 4
                }

                contentResolver.openInputStream(Uri.parse(value))?.use {
                    image.setImageBitmap(
                        BitmapFactory.decodeStream(it, null, options)
                    )
                }
            } catch (_: Exception) {
            }

            target.addView(
                image,
                LinearLayout.LayoutParams(-1, -2).apply {
                    setMargins(0, 0, 0, dp(10))
                }
            )
        }
    }

    private fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun diaryStreakMessage(): String {
        val dates = entries.map { it.date }.toSet()
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val day = Calendar.getInstance()

        if (today() !in dates) {
            day.add(Calendar.DATE, -1)
        }

        var count = 0

        while (format.format(day.time) in dates) {
            count++
            day.add(Calendar.DATE, -1)
        }

        return if (count > 0) {
            "연속 ${count}일째 기록 중이에요."
        } else {
            "오늘부터 다시 기록해 볼까요?"
        }
    }

    // ───────── 위치 및 날씨 ─────────

    private fun hasLocationPermission() =
        checkSelfPermission(
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    private fun refreshLocationWeather() {
        if (!::diaryWeatherText.isInitialized) return

        if (!hasLocationPermission()) {
            diaryWeatherText.text = "📍 위치 권한이 필요합니다"
            return
        }

        try {
            val manager =
                getSystemService(LOCATION_SERVICE) as LocationManager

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
                override fun onStatusChanged(
                    provider: String?,
                    status: Int,
                    extras: Bundle?
                ) {}
            }

            weatherLocationListener = listener

            manager.requestLocationUpdates(
                LocationManager.NETWORK_PROVIDER,
                0L,
                0f,
                listener,
                Looper.getMainLooper()
            )
        } catch (_: SecurityException) {
            diaryWeatherText.text = "📍 위치 권한을 확인해 주세요"
        } catch (_: Exception) {
            diaryWeatherText.text = "📍 위치 확인 실패"
        }
    }

    private fun removeWeatherLocationUpdates() {
        val listener = weatherLocationListener ?: return

        try {
            (getSystemService(LOCATION_SERVICE) as LocationManager)
                .removeUpdates(listener)
        } catch (_: Exception) {
        }

        weatherLocationListener = null
    }

    @Suppress("DEPRECATION")
    private fun fetchWeather(location: Location) {
        Thread {
            val place = try {
                Geocoder(this, Locale.KOREA)
                    .getFromLocation(
                        location.latitude,
                        location.longitude,
                        1
                    )
                    ?.firstOrNull()
                    ?.let {
                        it.locality ?: it.adminArea
                    }
            } catch (_: Exception) {
                null
            } ?: "현재 위치"

            val weather = try {
                val url =
                    "https://api.open-meteo.com/v1/forecast?latitude=${location.latitude}" +
                    "&longitude=${location.longitude}&current_weather=true"

                val connection =
                    URL(url).openConnection() as HttpURLConnection

                try {
                    connection.connectTimeout = 8000
                    connection.readTimeout = 8000

                    val now = JSONObject(
                        connection.inputStream.bufferedReader().use {
                            it.readText()
                        }
                    ).getJSONObject("current_weather")

                    val sky = when (now.getInt("weathercode")) {
                        0 -> "맑음"
                        1, 2, 3 -> "구름"
                        45, 48 -> "안개"
                        71, 73, 75, 77, 85, 86 -> "눈"
                        else -> "비"
                    }

                    "$sky ${now.getDouble("temperature")}°C"
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
                "날씨 확인 실패"
            }

            runOnUiThread {
                if (::diaryWeatherText.isInitialized) {
                    diaryWeatherText.text = "📍 $place · $weather"
                }
            }
        }.start()
    }

    // ───────── 공통 디자인 ─────────

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(
        color: Int,
        radius: Int
    ) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun gradient(
        radius: Int,
        vararg colors: Int
    ) = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        colors
    ).apply {
        cornerRadius = dp(radius).toFloat()
    }

    // 정적인 올리브 그라데이션 + 은은한 샴페인 골드 테두리
    private fun metallicOlive(radius: Int) =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(150, 148, 105),
                Color.rgb(102, 103, 69)
            )
        ).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(
                dp(1),
                Color.rgb(181, 166, 119)
            )
        }

    private fun softSilver(radius: Int) =
        gradient(
            radius,
            Color.rgb(251, 249, 244),
            Color.rgb(218, 213, 202)
        )
}