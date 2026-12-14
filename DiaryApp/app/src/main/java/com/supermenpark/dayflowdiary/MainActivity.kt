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
import java.util.Locale
import java.util.LinkedHashMap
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

    private val moodOptions = listOf(
        "차분함", "좋음", "설렘", "피곤함", "감사"
    )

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

    // ───────── 금빛 글자 애니메이션 ─────────

    private class GoldShimmerTextView(
        context: Context
    ) : TextView(context) {

        private val matrixMove = Matrix()
        private var goldShader: LinearGradient? = null

        init {
            typeface = Typeface.create("serif", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setShadowLayer(
                9f, 0f, 1f,
                Color.argb(175, 255, 205, 90)
            )
        }

        override fun onSizeChanged(
            w: Int,
            h: Int,
            oldw: Int,
            oldh: Int
        ) {
            super.onSizeChanged(w, h, oldw, oldh)

            if (w <= 0) return

            val deepGold = Color.rgb(173, 119, 30)
            val gold = Color.rgb(226, 174, 63)
            val light = Color.rgb(255, 252, 220)

            goldShader = LinearGradient(
                0f,
                0f,
                w.toFloat(),
                h * 0.5f,
                intArrayOf(
                    deepGold,
                    gold,
                    light,
                    gold,
                    deepGold
                ),
                floatArrayOf(
                    0f,
                    0.38f,
                    0.5f,
                    0.62f,
                    1f
                ),
                Shader.TileMode.CLAMP
            )
        }

        override fun onDraw(canvas: Canvas) {
            val shader = goldShader

            if (shader != null) {
                val t =
                    (android.os.SystemClock.uptimeMillis() % 2600L) /
                        2600f * 2f - 1f

                matrixMove.setTranslate(width * t, 0f)
                shader.setLocalMatrix(matrixMove)
                paint.shader = shader
            }

            super.onDraw(canvas)

            if (isAttachedToWindow) {
                postInvalidateOnAnimation()
            }
        }

        fun stopAnimation() {
            goldShader = null
            invalidate()
        }
    }

    // ───────── 테두리 금빛 애니메이션 ─────────

    private class GoldBorderBox(
        context: Context,
        private val radiusPx: Float,
        private val strokePx: Float
    ) : FrameLayout(context) {

        private val borderPaint =
            android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG
            ).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = strokePx
            }

        private val rect = android.graphics.RectF()
        private val rotate = Matrix()

        private var sweep: android.graphics.SweepGradient? = null

        init {
            setWillNotDraw(false)
        }

        override fun onSizeChanged(
            w: Int,
            h: Int,
            oldw: Int,
            oldh: Int
        ) {
            super.onSizeChanged(w, h, oldw, oldh)

            if (w <= 0 || h <= 0) return

            val dark = Color.rgb(125, 82, 20)
            val gold = Color.rgb(232, 177, 63)
            val light = Color.rgb(255, 252, 214)

            sweep = android.graphics.SweepGradient(
                w / 2f,
                h / 2f,
                intArrayOf(
                    dark,
                    gold,
                    light,
                    gold,
                    dark,
                    dark
                ),
                floatArrayOf(
                    0f,
                    0.18f,
                    0.28f,
                    0.38f,
                    0.58f,
                    1f
                )
            )

            borderPaint.shader = sweep

            val half = strokePx / 2f

            rect.set(
                half,
                half,
                w - half,
                h - half
            )
        }

        override fun dispatchDraw(canvas: Canvas) {
            super.dispatchDraw(canvas)

            val angle =
                (android.os.SystemClock.uptimeMillis() % 3000L) /
                    3000f * 360f

            rotate.setRotate(
                angle,
                width / 2f,
                height / 2f
            )

            sweep?.setLocalMatrix(rotate)

            canvas.drawRoundRect(
                rect,
                radiusPx,
                radiusPx,
                borderPaint
            )

            if (isAttachedToWindow) {
                postInvalidateOnAnimation()
            }
        }
    }

    // ───────── 앱 시작 ─────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val crashPrefs =
            getSharedPreferences("crash_log", MODE_PRIVATE)

        val savedCrash =
            crashPrefs.getString("trace", null)

        if (!savedCrash.isNullOrBlank()) {
            showingCrashReport = true
            showCrashReport(savedCrash)
            return
        }

        val previousHandler =
            Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, error ->

            try {
                crashPrefs.edit()
                    .putString(
                        "trace",
                        error.stackTraceToString().take(3500)
                    )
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

    // ───────── 오류 화면 ─────────

    private fun showCrashReport(trace: String) {

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(30, 80, 30, 30)
        }

        layout.addView(
            TextView(this).apply {
                text =
                    "이전 실행에서 앱이 멈춘 원인입니다.\n" +
                        "이 화면을 캡처해서 보내주세요."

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
                    getSharedPreferences(
                        "crash_log",
                        MODE_PRIVATE
                    ).edit()
                        .remove("trace")
                        .commit()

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

        layout.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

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

    // ───────── 잠금 화면 ─────────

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
                root.addView(
                    created,
                    FrameLayout.LayoutParams(-1, -1)
                )
            } catch (_: Throwable) {
            }
        }

        lockCover = created

        return created
    }

    private fun showLockScreen(
        message: String,
        allowCredential: Boolean = false
    ) {

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(pageBackground)
            setPadding(
                dp(30),
                dp(30),
                dp(30),
                dp(30)
            )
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

                setOnClickListener {
                    startAuthentication()
                }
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

                    setOnClickListener {
                        startCredentialAuthentication()
                    }
                },
                LinearLayout.LayoutParams(-1, dp(52)).apply {
                    setMargins(0, dp(12), 0, 0)
                }
            )
        }

        if (::root.isInitialized && root.parent != null) {

            val cover = ensureLockCover()

            cover.removeAllViews()

            cover.addView(
                layout,
                FrameLayout.LayoutParams(-1, -1)
            )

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
                "화면 오류\n" +
                    e.toString() +
                    "\n\n" +
                    e.stackTrace.take(8).joinToString("\n")
            )

            return
        }

        val waiting = try {
            ensureRuntimePermissions()
        } catch (_: Throwable) {
            false
        }

        if (!waiting) {
            window.decorView.post {
                startAutoRecovery(false)
            }
        }
    }

    private fun lockApp() {

        if (!isAuthenticated) return

        if (!::root.isInitialized || !root.isAttachedToWindow) {
            return
        }

        isAuthenticated = false
        authInProgress = false
        pendingAuth = true

        try {
            val imm =
                getSystemService(INPUT_METHOD_SERVICE)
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

            val strongType =
                BiometricManager.Authenticators.BIOMETRIC_STRONG

            val weakType =
                BiometricManager.Authenticators.BIOMETRIC_WEAK

            if (
                manager.canAuthenticate(strongType) ==
                BiometricManager.BIOMETRIC_SUCCESS
            ) {
                authenticateWithBiometricPrompt(
                    strongType,
                    false
                )
                return
            }

            val weak = manager.canAuthenticate(weakType)

            if (weak == BiometricManager.BIOMETRIC_SUCCESS) {
                authenticateWithBiometricPrompt(
                    weakType,
                    false
                )
                return
            }

            val message = when (weak) {

                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                    "이 기기는 생체 인증을 지원하지 않습니다."

                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                    "생체 인증 장치를 사용할 수 없습니다.\n" +
                        "잠시 후 다시 시도해 주세요."

                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                    "등록된 지문 또는 생체 정보가 없습니다.\n" +
                        "휴대전화 설정에서 지문을 먼저 등록해 주세요."

                BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                    "보안 업데이트가 필요합니다."

                BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED ->
                    "이 기기에서는 지원되는 생체 인증을 사용할 수 없습니다."

                else ->
                    "생체 인증을 사용할 수 없습니다.\n" +
                        "휴대전화 설정을 확인해 주세요."
            }

            val missing =
                weak == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ||
                    weak == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ||
                    weak == BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED

            showLockScreen(
                message,
                missing && canUseDeviceCredential()
            )

        } catch (e: Throwable) {

            showLockScreen(
                "생체 인증을 시작하지 못했습니다.\n" +
                    e.javaClass.simpleName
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
                "인증을 시작하지 못했습니다.\n" +
                    e.javaClass.simpleName
            )
        }
    }

    private fun authenticateWithBiometricPrompt(
        authenticators: Int,
        useCredential: Boolean
    ) {

        val executor = ContextCompat.getMainExecutor(this)

        val callback =
            object : BiometricPrompt.AuthenticationCallback() {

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

                    toast("지문을 다시 인식해 주세요.")
                }

                override fun onAuthenticationError(
                    errorCode: Int,
                    errString: CharSequence
                ) {
                    super.onAuthenticationError(
                        errorCode,
                        errString
                    )

                    authInProgress = false

                    if (
                        isAuthenticated ||
                        isFinishing ||
                        isDestroyed
                    ) return

                    showLockScreen(
                        when (errorCode) {

                            BiometricPrompt.ERROR_CANCELED,
                            BiometricPrompt.ERROR_USER_CANCELED,
                            BiometricPrompt.ERROR_NEGATIVE_BUTTON ->
                                "인증이 취소되었습니다.\n" +
                                    "일기를 열려면 다시 인증해 주세요."

                            BiometricPrompt.ERROR_LOCKOUT ->
                                "인증 시도가 많아 잠시 잠겼습니다.\n" +
                                    "잠시 후 다시 시도해 주세요."

                            BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
                                "생체 인증이 잠겼습니다.\n" +
                                    "휴대전화 설정에서 생체 정보를 확인해 주세요."

                            else ->
                                "생체 인증 오류\n$errString"
                        }
                    )
                }
            }

        val builder =
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("DAYFLOW Diary 잠금")
                .setAllowedAuthenticators(authenticators)

        if (useCredential) {

            builder.setSubtitle(
                "휴대전화 화면 잠금으로 인증해 주세요."
            )

        } else {

            builder.setSubtitle(
                "등록된 지문으로 인증해 주세요."
            )
                .setDescription(
                    "본인 확인 후 일기장을 열 수 있습니다."
                )
                .setNegativeButtonText("취소")
        }

        val prompt =
            BiometricPrompt(this, executor, callback)

        biometricPrompt = prompt
        authInProgress = true

        try {
            prompt.authenticate(builder.build())
        } catch (e: Throwable) {
            authInProgress = false
            throw e
        }
    }

    // ───────── 앱 생명주기 ─────────

    override fun onStart() {
        super.onStart()

        if (
            !isAuthenticated &&
            !authInProgress &&
            !showingCrashReport
        ) {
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

                    toast(
                        "자동으로 찾은 이전 기록이 없습니다.\n" +
                            "백업 파일을 직접 선택해 주세요."
                    )

                    openRecoveryFilePicker()
                }

            } catch (_: Throwable) {
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)

        if (
            hasFocus &&
            pendingAuth &&
            !isAuthenticated &&
            !authInProgress &&
            !showingCrashReport &&
            !isFinishing &&
            !isDestroyed
        ) {
            pendingAuth = false
            startAuthentication()
        }
    }

    override fun onStop() {
        super.onStop()

        if (
            isAuthenticated &&
            !externalFlowInProgress &&
            !isChangingConfigurations &&
            !isFinishing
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

    override fun dispatchTouchEvent(
        event: MotionEvent
    ): Boolean {

        if (!isAuthenticated) {
            return super.dispatchTouchEvent(event)
        }

        when (event.action) {

            MotionEvent.ACTION_DOWN -> {
                touchStartX = event.rawX
                touchStartY = event.rawY
            }

            MotionEvent.ACTION_UP -> {

                val dx = event.rawX - touchStartX
                val dy = event.rawY - touchStartY

                if (
                    kotlin.math.abs(dx) > dp(65) &&
                    kotlin.math.abs(dx) >
                    kotlin.math.abs(dy) * 1.3f
                ) {

                    if (
                        !drawerOpen &&
                        touchStartX < dp(35) &&
                        dx > 0
                    ) {
                        openDrawer()

                    } else if (
                        drawerOpen &&
                        dx < 0 &&
                        touchStartX < dp(drawerWidth + 50)
                    ) {
                        closeDrawer()
                    }
                }
            }
        }

        return super.dispatchTouchEvent(event)
    }

    // ───────── 권한 및 자동 복원 ─────────

    private fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            Environment.isExternalStorageManager()

    private fun ensureRuntimePermissions(): Boolean {

        val needed = mutableListOf<String>()

        if (!hasLocationPermission()) {

            needed.add(
                Manifest.permission.ACCESS_COARSE_LOCATION
            )

            needed.add(
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {

            listOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ).forEach {

                if (
                    checkSelfPermission(it) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    needed.add(it)
                }
            }
        }

        if (needed.isEmpty()) return false

        externalFlowInProgress = true

        requestPermissions(
            needed.toTypedArray(),
            LOCATION_PERMISSION_REQUEST
        )

        return true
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

        externalFlowInProgress = false

        if (
            requestCode != LOCATION_PERMISSION_REQUEST ||
            !isAuthenticated
        ) return

        try {
            refreshLocationWeather()
        } catch (_: Throwable) {
        }

        startAutoRecovery(false)
    }

    private fun normalizeEntriesJson(raw: String): String {

        val trimmed = raw.trim()

        return if (trimmed.startsWith("{")) {

            JSONObject(trimmed)
                .optJSONArray("entries")
                ?.toString() ?: "[]"

        } else {
            trimmed
        }
    }

    private fun findLatestBackupZip(): File? {

        val dirs = listOfNotNull(

            try {
                publicDiaryDir()
            } catch (_: Exception) {
                null
            },

            try {
                Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                )
            } catch (_: Exception) {
                null
            }
        )

        return dirs.flatMap { dir ->

            dir.listFiles()?.filter { file ->

                val name = file.name.lowercase(Locale.ROOT)

                file.isFile &&
                    file.length() > 0L &&
                    name.endsWith(".zip") &&
                    name.contains("dayflow")

            } ?: emptyList()

        }.maxByOrNull {
            it.lastModified()
        }
    }

    private fun autoRecover(): Boolean {

        var recovered = false

        if (entries.isEmpty()) {

            val raw = readEntriesFromPublicStorage()

            if (!raw.isNullOrBlank()) {

                try {

                    parseEntriesJson(
                        normalizeEntriesJson(raw)
                    )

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

            if (
                zip != null &&
                restoreDiaryBackup(
                    Uri.fromFile(zip),
                    silent = true
                )
            ) {
                recovered = true
            }
        }

        val before = photoUris.size

        try {
            loadPhotos()
        } catch (_: Exception) {
        }

        if (photoUris.size > before) {
            recovered = true
        }

        if (recovered) {

            showScreen()

            toast(
                "이전 일기 ${entries.size}개와 " +
                    "사진 ${photoUris.size}장을 복원했습니다."
            )
        }

        return recovered
    }

    private fun startAutoRecovery(force: Boolean) {

        try {

            if (autoRecover()) return

            if (!force) {

                if (entries.isNotEmpty()) return

                if (
                    prefs.getBoolean(
                        "recovery_prompt_done",
                        false
                    )
                ) return
            }

            showRecoveryChoiceDialog()

        } catch (_: Throwable) {
        }
    }

    private fun showRecoveryChoiceDialog() {

        prefs.edit()
            .putBoolean("recovery_prompt_done", true)
            .apply()

        val builder =
            AlertDialog.Builder(this)
                .setTitle("이전 일기 가져오기")

        if (!hasAllFilesAccess()) {

            builder.setMessage(
                "앱을 다시 설치하셨다면 이전 일기와 사진을 " +
                    "자동으로 찾아올 수 있어요.\n\n" +
                    "다음 화면에서 'DAYFLOW Diary'의 파일 접근을 " +
                    "허용하고 돌아오면 바로 복원됩니다."
            )
                .setPositiveButton("자동으로 찾기") { _, _ ->
                    openAllFilesSettings()
                }
                .setNeutralButton("파일 직접 선택") { _, _ ->
                    openRecoveryFilePicker()
                }

        } else {

            builder.setMessage(
                "자동으로 찾을 수 있는 이전 기록이 없습니다.\n" +
                    "백업 파일(ZIP 또는 JSON)이 있다면 " +
                    "직접 선택해 불러올 수 있어요."
            )
                .setPositiveButton("파일 선택") { _, _ ->
                    openRecoveryFilePicker()
                }
        }

        builder.setNegativeButton("나중에", null)
            .show()
    }

    private fun openAllFilesSettings() {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return
        }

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
                    Intent(
                        Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION
                    )
                )

            } catch (_: Exception) {

                waitingAllFilesGrant = false
                externalFlowInProgress = false

                toast(
                    "설정 화면을 열 수 없습니다. " +
                        "파일 직접 선택을 이용해 주세요."
                )
            }
        }
    }

    private fun openRecoveryFilePicker() {

        val intent =
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {

                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"

                putExtra(
                    Intent.EXTRA_MIME_TYPES,
                    arrayOf(
                        "application/json",
                        "text/plain",
                        "application/zip"
                    )
                )

                putExtra(
                    DocumentsContract.EXTRA_INITIAL_URI,
                    Uri.parse(
                        "content://com.android.externalstorage.documents/" +
                            "document/primary%3ADocuments%2FDAYFLOW-Diary"
                    )
                )
            }

        launch(intent, REINSTALL_RECOVER_REQUEST)    }

    // ───────── 1부 종료 ─────────
    // 2부는 화면 구성 및 일기 작성 기능부터 이어집니다.

    // ───────── 메인 화면 구성 ─────────

    private fun showScreen() {

        root = FrameLayout(this).apply {
            setBackgroundColor(pageBackground)
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageBackground)
            clipChildren = false
            clipToPadding = false
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(
                content,
                ViewGroup.LayoutParams(-1, -2)
            )
        }

        root.addView(
            scroll,
            FrameLayout.LayoutParams(-1, -1)
        )

        scrim = View(this).apply {
            setBackgroundColor(Color.argb(110, 0, 0, 0))
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }

        root.addView(
            scrim,
            FrameLayout.LayoutParams(-1, -1)
        )

        drawerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(drawerColor)
            elevation = dp(18).toFloat()
            visibility = View.GONE
        }

        root.addView(
            drawerPanel,
            FrameLayout.LayoutParams(
                dp(drawerWidth),
                -1,
                Gravity.START
            )
        )

        setContentView(root)

        buildDrawer()
        buildDiary()

        if (lockCover != null) {
            unlockApp()
        }
    }

    private fun buildDiary() {

        content.removeAllViews()

        content.addView(
            buildTopBar(),
            LinearLayout.LayoutParams(-1, dp(58))
        )

        content.addView(
            bannerCard(),
            marginParams(16, 8, 16, 12)
        )

        content.addView(
            todayHeading(),
            marginParams(18, 8, 18, 12)
        )

        content.addView(
            dateSelector(),
            marginParams(16, 4, 16, 12)
        )

        content.addView(
            diaryEditor(),
            marginParams(16, 4, 16, 12)
        )

        memoryCard()?.let {
            content.addView(
                it,
                marginParams(16, 4, 16, 12)
            )
        }

        content.addView(
            moodYearCard(),
            marginParams(16, 4, 16, 18)
        )

        content.addView(
            bottomActions(),
            marginParams(16, 4, 16, 30)
        )

        refreshLocationWeather()
    }

    // ───────── 상단 메뉴 ─────────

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

        bar.addView(
            menuHandle,
            LinearLayout.LayoutParams(dp(48), -1)
        )

        val title = TextView(this).apply {
            text = "DAYFLOW Diary"
            textSize = 19f
            typeface = Typeface.create(
                "serif",
                Typeface.BOLD
            )
            setTextColor(ink)
            gravity = Gravity.CENTER_VERTICAL
        }

        bar.addView(
            title,
            LinearLayout.LayoutParams(0, -1, 1f)
        )

        val search = TextView(this).apply {
            text = "⌕"
            textSize = 29f
            setTextColor(accent)
            gravity = Gravity.CENTER
            setOnClickListener {
                showSearchDialog()
            }
        }

        bar.addView(
            search,
            LinearLayout.LayoutParams(dp(42), -1)
        )

        return bar
    }

    // ───────── 서랍 메뉴 ─────────

    private fun buildDrawer() {

        drawerPanel.removeAllViews()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(
                dp(18),
                dp(42),
                dp(18),
                dp(28)
            )
        }

        drawerTitleView = GoldShimmerTextView(this).apply {
            text = "DAYFLOW\nDiary"
            textSize = 27f
            gravity = Gravity.CENTER
        }

        header.addView(
            drawerTitleView,
            LinearLayout.LayoutParams(-1, dp(90))
        )

        header.addView(
            TextView(this).apply {
                text = "나만의 하루를 기록하는 공간"
                textSize = 12f
                setTextColor(Color.rgb(220, 205, 173))
                gravity = Gravity.CENTER
            }
        )

        drawerPanel.addView(header)

        val line = View(this).apply {
            setBackgroundColor(
                Color.argb(100, 220, 190, 130)
            )
        }

        drawerPanel.addView(
            line,
            LinearLayout.LayoutParams(-1, dp(1))
        )

        val menuItems = listOf(
            "일기 쓰기" to "✎",
            "세로 메모지" to "▤",
            "포스트잇 모아보기" to "▧",
            "사진첩" to "▣",
            "동영상 모아보기" to "▷",
            "데이터 백업·복원" to "↻",
            "기록 보기" to "▤"
        )

        menuItems.forEachIndexed { index, item ->

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(24), 0, dp(16), 0)
                isClickable = true
                isFocusable = true

                setOnClickListener {
                    closeDrawer()

                    when (index) {
                        0 -> showDiaryHome()
                        1 -> showMemoCollection(true)
                        2 -> showMemoCollection(false)
                        3 -> showPhotoAlbum()
                        4 -> openVideoGallery()
                        5 -> showBackupRestoreDialog()
                        6 -> showRecordList()
                    }
                }
            }

            row.addView(
                TextView(this).apply {
                    text = item.second
                    textSize = 21f
                    setTextColor(
                        Color.rgb(222, 190, 128)
                    )
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(dp(42), dp(58))
            )

            row.addView(
                TextView(this).apply {
                    text = item.first
                    textSize = 15f
                    setTextColor(Color.rgb(248, 239, 220))
                    gravity = Gravity.CENTER_VERTICAL
                },
                LinearLayout.LayoutParams(0, dp(58), 1f)
            )

            drawerPanel.addView(row)
        }

        val spacer = View(this)

        drawerPanel.addView(
            spacer,
            LinearLayout.LayoutParams(1, 0, 1f)
        )

        drawerPanel.addView(
            TextView(this).apply {
                text = "DAYFLOW Diary  ·  Private Journal"
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(
                    Color.rgb(190, 174, 145)
                )
                setPadding(0, 0, 0, dp(24))
            }
        )
    }

    private fun openDrawer() {

        if (drawerOpen) return

        drawerOpen = true
        scrim.visibility = View.VISIBLE
        drawerPanel.visibility = View.VISIBLE

        drawerPanel.translationX = -dp(drawerWidth).toFloat()

        drawerPanel.animate()
            .translationX(0f)
            .setDuration(220)
            .start()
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

    // ───────── 오늘의 배너 ─────────

    private fun bannerCard(): View {

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(
                Color.rgb(75, 79, 58),
                18
            )
            setPadding(
                dp(20),
                dp(24),
                dp(20),
                dp(24)
            )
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
                setTextColor(
                    Color.rgb(226, 199, 143)
                )
            }
        )

        box.addView(
            TextView(this).apply {
                text = quote
                textSize = 17f
                gravity = Gravity.CENTER
                typeface = Typeface.create(
                    "serif",
                    Typeface.NORMAL
                )
                setTextColor(Color.rgb(255, 249, 231))
                setPadding(0, dp(12), 0, dp(10))
            }
        )

        val weather = TextView(this).apply {
            text = "날씨 정보를 확인하고 있어요."
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(
                Color.rgb(226, 216, 188)
            )
        }

        diaryWeatherText = weather

        box.addView(weather)

        return box
    }

    // ───────── TODAY'S DIARY ─────────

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

    // ───────── 날짜 선택 ─────────

    private fun dateSelector(): View {

        val box = GoldBorderBox(
            this,
            dp(13).toFloat(),
            dp(2).toFloat()
        ).apply {
            setBackgroundColor(paper)
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(14), 0)
        }

        dateText = TextView(this).apply {
            text = today()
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

        row.addView(
            dateText,
            LinearLayout.LayoutParams(0, dp(52), 1f)
        )

        row.addView(
            TextView(this).apply {
                text = "날짜 변경  ›"
                textSize = 12f
                setTextColor(accent)
                gravity = Gravity.CENTER
                setOnClickListener {
                    showDatePicker()
                }
            }
        )

        box.addView(
            row,
            FrameLayout.LayoutParams(-1, -1)
        )

        box.setOnClickListener {
            showDatePicker()
        }

        return box
    }

    private fun showDatePicker() {

        val cal = Calendar.getInstance()

        val current = dateText.text.toString()

        try {

            val parsed =
                SimpleDateFormat(
                    "yyyy-MM-dd",
                    Locale.KOREA
                ).parse(current)

            if (parsed != null) {
                cal.time = parsed
            }

        } catch (_: Exception) {
        }

        DatePickerDialog(
            this,
            { _, year, month, day ->

                val selected =
                    String.format(
                        Locale.KOREA,
                        "%04d-%02d-%02d",
                        year,
                        month + 1,
                        day
                    )

                dateText.text = selected
                loadEntryForDate(selected)

            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    // ───────── 일기 작성 영역 ─────────

    private fun diaryEditor(): View {

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(paper, 15)
            setPadding(
                dp(14),
                dp(14),
                dp(14),
                dp(16)
            )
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

        val titleFrame = GoldBorderBox(
            this,
            dp(10).toFloat(),
            dp(2.5f).toFloat()
        ).apply {
            setBackgroundColor(Color.WHITE)
        }

        titleInput = EditText(this).apply {
            hint = "오늘을 한 문장으로 남겨보세요."
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(
                Color.rgb(173, 163, 145)
            )
            background = ColorDrawable(Color.TRANSPARENT)
            setSingleLine(true)
            setPadding(
                dp(14),
                dp(12),
                dp(14),
                dp(12)
            )
        }

        titleFrame.addView(
            titleInput,
            FrameLayout.LayoutParams(-1, dp(52))
        )

        outer.addView(
            titleFrame,
            LinearLayout.LayoutParams(-1, dp(56))
        )

        outer.addView(
            TextView(this).apply {
                text = "오늘의 이야기"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
                setPadding(0, dp(18), 0, dp(8))
            }
        )

        val bodyFrame = GoldBorderBox(
            this,
            dp(12).toFloat(),
            dp(2).toFloat()
        ).apply {
            setBackgroundColor(Color.WHITE)
        }

        bodyInput = EditText(this).apply {
            hint = "오늘 있었던 일과 마음을 자유롭게 적어보세요."
            textSize = 14f
            gravity = Gravity.TOP
            minLines = 9
            setTextColor(ink)
            setHintTextColor(
                Color.rgb(173, 163, 145)
            )
            background = ColorDrawable(Color.TRANSPARENT)
            setPadding(
                dp(14),
                dp(14),
                dp(14),
                dp(14)
            )
        }

        bodyFrame.addView(
            bodyInput,
            FrameLayout.LayoutParams(-1, -1)
        )

        outer.addView(
            bodyFrame,
            LinearLayout.LayoutParams(-1, dp(230))
        )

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
                setTextColor(
                    if (selectedMood == mood) {
                        Color.WHITE
                    } else {
                        ink
                    }
                )

                background = rounded(
                    if (selectedMood == mood) {
                        Color.rgb(113, 104, 72)
                    } else {
                        Color.rgb(243, 239, 226)
                    },
                    10
                )

                setOnClickListener {

                    selectedMood = mood

                    val parent =
                        this@MainActivity.content

                    buildDiary()
                }
            }

            row.addView(
                button,
                LinearLayout.LayoutParams(
                    0,
                    dp(39),
                    1f
                ).apply {
                    setMargins(
                        dp(2),
                        0,
                        dp(2),
                        0
                    )
                }
            )
        }

        return row
    }

    private fun buildPhotoAttachRow(): View {

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        row.addView(
            TextView(this).apply {
                text = "＋ 사진 선택"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = metallicOlive(9)
                setPadding(
                    dp(16),
                    dp(10),
                    dp(16),
                    dp(10)
                )
                setOnClickListener {
                    openPhotoPicker()
                }
            }
        )

        row.addView(
            TextView(this).apply {
                text = "  사진 ${photoUris.size}장 보관 중"
                textSize = 11f
                setTextColor(Color.GRAY)
                gravity = Gravity.CENTER_VERTICAL
            }
        )

        return row
    }

    private fun loadEntryForDate(date: String) {

        val entry = entries.firstOrNull {
            it.date == date
        }

        selectedId = entry?.id
        selectedMood = entry?.mood ?: "차분함"

        titleInput.setText(entry?.title ?: "")
        bodyInput.setText(entry?.body ?: "")

        buildDiary()
    }

    // ───────── 일기 저장 ─────────

    private fun saveDiary() {

        val date = dateText.text.toString()
        val title = titleInput.text.toString().trim()
        val body = bodyInput.text.toString().trim()

        if (title.isBlank() && body.isBlank()) {

            toast("제목이나 내용을 입력해 주세요.")
            return
        }

        val id = selectedId ?: System.currentTimeMillis()

        val existingIndex = entries.indexOfFirst {
            it.id == id || it.date == date
        }

        val entry = DiaryEntry(
            id = id,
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

        selectedId = id

        persistEntries()

        toast("오늘의 일기를 저장했습니다.")
        buildDiary()
    }

    // ───────── 하단 저장 버튼 ─────────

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

                setOnClickListener {
                    saveDiary()
                }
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

                setOnClickListener {
                    showRecordList()
                }
            },
            LinearLayout.LayoutParams(-1, dp(50)).apply {
                setMargins(0, dp(10), 0, 0)
            }
        )

        return column
    }

    // ───────── 지난 오늘의 기록 ─────────

    private fun memoryCard(): View? {

        val now = today()

        val monthDay = try {
            now.substring(5)
        } catch (_: Exception) {
            return null
        }

        val memory = entries
            .filter {
                it.date.endsWith(monthDay) &&
                    it.date != now
            }
            .maxByOrNull {
                it.date
            } ?: return null

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(
                Color.rgb(247, 242, 228),
                14
            )
            setPadding(
                dp(16),
                dp(16),
                dp(16),
                dp(16)
            )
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
                text = memory.title.ifBlank {
                    memory.body.take(90)
                }
                textSize = 14f
                setTextColor(ink)
            }
        )

        box.setOnClickListener {

            dateText.text = memory.date
            selectedId = memory.id
            selectedMood = memory.mood

            titleInput.setText(memory.title)
            bodyInput.setText(memory.body)

            buildDiary()
        }

        return box
    }

    // ───────── 기분 달력 ─────────

    private fun moodColor(mood: String): Int {

        return when (mood) {

            "좋음" ->
                Color.rgb(185, 155, 94)

            "설렘" ->
                Color.rgb(204, 145, 91)

            "피곤함" ->
                Color.rgb(151, 143, 128)

            "감사" ->
                Color.rgb(119, 133, 91)

            else ->
                Color.rgb(170, 162, 132)
        }
    }

    private fun moodYearCard(): View {

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(paper, 14)
            setPadding(
                dp(14),
                dp(16),
                dp(14),
                dp(16)
            )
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
                text = "$moodYear 년"
                textSize = 13f
                setTextColor(ink)
                gravity = Gravity.CENTER
            }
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

        val calendarGrid = GridLayout(this).apply {
            columnCount = 7
            rowCount = 7
            setPadding(0, dp(12), 0, 0)
        }

        val days = listOf(
            "일", "월", "화", "수", "목", "금", "토"
        )

        days.forEach { day ->

            calendarGrid.addView(
                TextView(this).apply {
                    text = day
                    textSize = 10f
                    gravity = Gravity.CENTER
                    setTextColor(Color.GRAY)
                },
                GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(28)
                    columnSpec = GridLayout.spec(
                        GridLayout.UNDEFINED,
                        1f
                    )
                }
            )
        }

        buildMoodYear(calendarGrid)

        box.addView(calendarGrid)

        return box
    }

    private fun buildMoodYear(target: GridLayout) {

        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, moodYear)
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 1)
        }

        val firstDay =
            cal.get(Calendar.DAY_OF_WEEK) - 1

        val daysInYear =
            if (cal.getActualMaximum(Calendar.DAY_OF_YEAR) == 366) {
                366
            } else {
                365
            }

        repeat(firstDay) {

            target.addView(
                View(this),
                GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(31)
                    columnSpec = GridLayout.spec(
                        GridLayout.UNDEFINED,
                        1f
                    )
                }
            )
        }

        for (dayNumber in 1..daysInYear) {

            cal.set(Calendar.DAY_OF_YEAR, dayNumber)

            val date = SimpleDateFormat(
                "yyyy-MM-dd",
                Locale.KOREA
            ).format(cal.time)

            val entry = entries.firstOrNull {
                it.date == date
            }

            val cell = TextView(this).apply {

                text = cal.get(Calendar.DAY_OF_MONTH).toString()
                textSize = 9f
                gravity = Gravity.CENTER

                setTextColor(
                    if (entry != null) {
                        Color.WHITE
                    } else {
                        Color.rgb(145, 135, 116)
                    }
                )

                background = rounded(
                    entry?.let {
                        moodColor(it.mood)
                    } ?: Color.rgb(246, 243, 235),
                    7
                )

                setOnClickListener {

                    if (entry != null) {

                        dateText.text = entry.date
                        selectedId = entry.id
                        selectedMood = entry.mood

                        titleInput.setText(entry.title)
                        bodyInput.setText(entry.body)

                        buildDiary()

                    } else {

                        dateText.text = date
                        selectedId = null
                        selectedMood = "차분함"

                        titleInput.setText("")
                        bodyInput.setText("")

                        buildDiary()
                    }
                }
            }

            target.addView(
                cell,
                GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(31)
                    columnSpec = GridLayout.spec(
                        GridLayout.UNDEFINED,
                        1f
                    )

                    setMargins(
                        dp(2),
                        dp(2),
                        dp(2),
                        dp(2)
                    )
                }
            )
        }
    }

    // ───────── 검색 ─────────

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

                searchQuery =
                    input.text.toString().trim()

                showRecordList()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // ───────── 기록 목록 ─────────

    private fun showRecordList() {

        val filtered = entries
            .sortedByDescending { it.date }
            .filter {

                searchQuery.isBlank() ||
                    it.title.contains(
                        searchQuery,
                        true
                    ) ||
                    it.body.contains(
                        searchQuery,
                        true
                    )
            }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(16),
                dp(12),
                dp(16),
                dp(24)
            )
            setBackgroundColor(pageBackground)
        }

        layout.addView(
            TextView(this).apply {
                text = "나의 기록"
                textSize = 22f
                typeface = Typeface.create(
                    "serif",
                    Typeface.BOLD
                )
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
                    setPadding(
                        dp(14),
                        dp(14),
                        dp(14),
                        dp(14)
                    )

                    setOnClickListener {

                        dateText.text = entry.date
                        selectedId = entry.id
                        selectedMood = entry.mood

                        titleInput.setText(entry.title)
                        bodyInput.setText(entry.body)

                        showDiaryHome()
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
                        text = entry.title.ifBlank {
                            "(제목 없음)"
                        }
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

                layout.addView(
                    card,
                    marginParams(0, 0, 0, 10)
                )
            }
        }

        val scroll = ScrollView(this)
        scroll.addView(layout)

        AlertDialog.Builder(this)
            .setTitle("기록 목록")
            .setView(scroll)
            .setPositiveButton("닫기", null)
            .show()
    }    // ───────── 2부 종료 ─────────
    // 3부는 사진·메모·백업·복원·날씨·공통 함수로 이어집니다.

    // ───────── 사진 선택 및 보관 ─────────

    private fun openPhotoPicker() {

        val intent = Intent(
            Intent.ACTION_OPEN_DOCUMENT
        ).apply {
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

    private fun loadPhotos() {

        photoUris.clear()

        val saved = prefs.getStringSet(
            "photo_uris",
            emptySet()
        ) ?: emptySet()

        photoUris.addAll(saved)
    }

    private fun savePhotos() {

        prefs.edit()
            .putStringSet(
                "photo_uris",
                photoUris.toSet()
            )
            .apply()
    }

    private fun addPhoto(uri: Uri) {

        try {

            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )

        } catch (_: Exception) {
        }

        val value = uri.toString()

        if (!photoUris.contains(value)) {
            photoUris.add(value)
            savePhotos()
        }
    }

    private fun showPhotoAlbum() {

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(pageBackground)
        }

        if (photoUris.isEmpty()) {

            layout.addView(
                label(
                    "보관된 사진이 없습니다.",
                    14f,
                    Color.GRAY
                )
            )

        } else {

            photoUris.forEach { value ->

                val uri = try {
                    Uri.parse(value)
                } catch (_: Exception) {
                    null
                } ?: return@forEach

                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(paper, 10)
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                }

                val preview = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP

                    try {
                        setImageURI(uri)
                    } catch (_: Exception) {
                    }
                }

                item.addView(
                    preview,
                    LinearLayout.LayoutParams(dp(76), dp(76))
                )

                item.addView(
                    TextView(this).apply {
                        text = "사진 보기"
                        textSize = 13f
                        setTextColor(ink)
                        setPadding(dp(12), 0, 0, 0)
                    },
                    LinearLayout.LayoutParams(0, -1, 1f)
                )

                item.setOnClickListener {
                    showPhotoDetail(uri)
                }

                layout.addView(
                    item,
                    marginParams(0, 0, 0, 10)
                )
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

            try {
                setImageURI(uri)
            } catch (_: Exception) {
            }
        }

        AlertDialog.Builder(this)
            .setView(image)
            .setPositiveButton("닫기", null)
            .show()
    }

    // ───────── 메모 모아보기 ─────────

    private fun buildMemoCollection(vertical: Boolean): View {

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
            setBackgroundColor(pageBackground)
        }

        layout.addView(
            TextView(this).apply {
                text = if (vertical) {
                    "세로 메모지"
                } else {
                    "포스트잇 모아보기"
                }

                textSize = 21f
                typeface = Typeface.create(
                    "serif",
                    Typeface.BOLD
                )
                setTextColor(ink)
                setPadding(0, 0, 0, dp(18))
            }
        )

        val memoEntries = entries
            .filter {
                it.title.isNotBlank() || it.body.isNotBlank()
            }
            .sortedByDescending { it.date }

        if (memoEntries.isEmpty()) {

            layout.addView(
                label(
                    "아직 모아볼 기록이 없습니다.",
                    14f,
                    Color.GRAY
                )
            )

        } else {

            memoEntries.forEachIndexed { index, entry ->

                val memo = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(
                        dp(16),
                        dp(16),
                        dp(16),
                        dp(16)
                    )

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

                        dateText.text = entry.date
                        selectedId = entry.id
                        selectedMood = entry.mood

                        titleInput.setText(entry.title)
                        bodyInput.setText(entry.body)

                        showDiaryHome()
                    }
                }

                memo.addView(
                    label(
                        entry.date,
                        11f,
                        accent
                    )
                )

                memo.addView(
                    label(
                        entry.title.ifBlank { "메모" },
                        16f,
                        ink
                    ).apply {
                        typeface = Typeface.DEFAULT_BOLD
                        setPadding(0, dp(8), 0, dp(6))
                    }
                )

                memo.addView(
                    label(
                        entry.body,
                        13f,
                        ink
                    )
                )

                layout.addView(
                    memo,
                    marginParams(0, 0, 0, 12)
                )
            }
        }

        return layout
    }

    private fun showMemoCollection(vertical: Boolean) {

        val view = buildMemoCollection(vertical)

        val scroll = ScrollView(this)
        scroll.addView(view)

        AlertDialog.Builder(this)
            .setView(scroll)
            .setPositiveButton("닫기", null)
            .show()
    }

    // ───────── 동영상 모아보기 ─────────

    private fun openVideoGallery() {

        val intent = Intent(
            Intent.ACTION_OPEN_DOCUMENT
        ).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }

        launch(intent, 430)
    }

    // ───────── 백업 및 복원 메뉴 ─────────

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
                "사진은 휴대전화의 원본 위치를 참조합니다.\n\n" +
                    "앱을 다시 설치하거나 사진 원본을 삭제하면 " +
                    "사진을 열지 못할 수 있습니다.\n\n" +
                    "중요한 사진은 별도로 백업해 주세요."
            )
            .setPositiveButton("확인", null)
            .show()
    }

    private fun createBackupFile() {

        val intent = Intent(
            Intent.ACTION_CREATE_DOCUMENT
        ).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(
                Intent.EXTRA_TITLE,
                "DAYFLOW-Diary-Backup.zip"
            )
        }

        launch(intent, BACKUP_CREATE_REQUEST)
    }

    private fun writeBackup(uri: Uri) {

        try {

            val json = makeBackupJson()

            contentResolver.openOutputStream(uri)?.use { output ->

                ZipOutputStream(output).use { zip ->

                    zip.putNextEntry(
                        ZipEntry("diary.json")
                    )

                    zip.write(
                        json.toByteArray(Charsets.UTF_8)
                    )

                    zip.closeEntry()

                    zip.putNextEntry(
                        ZipEntry("photos.json")
                    )

                    zip.write(
                        JSONArray(photoUris).toString()
                            .toByteArray(Charsets.UTF_8)
                    )

                    zip.closeEntry()
                }
            }

            toast("백업 파일을 만들었습니다.")

        } catch (e: Exception) {

            toast(
                "백업 실패: ${e.message ?: "파일을 저장할 수 없습니다."}"
            )
        }
    }

    private fun makeBackupJson(): String {

        val array = JSONArray()

        entries.forEach { entry ->

            val item = JSONObject().apply {
                put("id", entry.id)
                put("date", entry.date)
                put("title", entry.title)
                put("body", entry.body)
                put("mood", entry.mood)
            }

            array.put(item)
        }

        return JSONObject().apply {
            put("version", 1)
            put("entries", array)
            put("photos", JSONArray(photoUris))
        }.toString()
    }

    private fun restoreDiaryBackup(
        uri: Uri,
        silent: Boolean = false
    ): Boolean {

        return try {

            val input =
                contentResolver.openInputStream(uri)
                    ?: return false

            var diaryJson: String? = null
            var photosJson: String? = null

            ZipInputStream(input).use { zip ->

                var entry = zip.nextEntry

                while (entry != null) {

                    val bytes = zip.readBytes()

                    when (entry.name.substringAfterLast("/")) {

                        "diary.json" ->
                            diaryJson = String(
                                bytes,
                                Charsets.UTF_8
                            )

                        "photos.json" ->
                            photosJson = String(
                                bytes,
                                Charsets.UTF_8
                            )
                    }

                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }

            if (diaryJson.isNullOrBlank()) {
                return false
            }

            val parsed = JSONObject(diaryJson)
            val array = parsed.optJSONArray("entries")
                ?: JSONArray()

            val restored = mutableListOf<DiaryEntry>()

            for (i in 0 until array.length()) {

                val item = array.optJSONObject(i)
                    ?: continue

                restored.add(
                    DiaryEntry(
                        id = item.optLong(
                            "id",
                            System.currentTimeMillis() + i
                        ),
                        date = item.optString("date"),
                        title = item.optString("title"),
                        body = item.optString("body"),
                        mood = item.optString(
                            "mood",
                            "차분함"
                        )
                    )
                )
            }

            mergeEntries(restored)

            val photoArray = try {

                if (!photosJson.isNullOrBlank()) {
                    JSONArray(photosJson)
                } else {
                    parsed.optJSONArray("photos")
                        ?: JSONArray()
                }

            } catch (_: Exception) {
                JSONArray()
            }

            for (i in 0 until photoArray.length()) {

                val value = photoArray.optString(i)

                if (
                    value.isNotBlank() &&
                    !photoUris.contains(value)
                ) {
                    photoUris.add(value)
                }
            }

            savePhotos()
            persistEntries()

            if (!silent) {

                showScreen()

                toast(
                    "복원 완료: 일기 ${restored.size}개"
                )
            }

            true

        } catch (e: Exception) {

            if (!silent) {
                toast(
                    "복원 실패: ${e.message ?: "파일을 확인해 주세요."}"
                )
            }

            false
        }
    }

    private fun mergeEntries(
        restored: List<DiaryEntry>
    ) {

        restored.forEach { incoming ->

            val index = entries.indexOfFirst {
                it.id == incoming.id ||
                    it.date == incoming.date
            }

            if (index >= 0) {

                val existing = entries[index]

                entries[index] = incoming.copy(
                    title = incoming.title.ifBlank {
                        existing.title
                    },
                    body = incoming.body.ifBlank {
                        existing.body
                    }
                )

            } else {
                entries.add(incoming)
            }
        }

        entries.sortByDescending {
            it.date
        }
    }

    // ───────── 파일 선택 결과 ─────────

    private fun launch(
        intent: Intent,
        requestCode: Int
    ) {

        try {

            externalFlowInProgress = true

            @Suppress("DEPRECATION")
            startActivityForResult(
                intent,
                requestCode
            )

        } catch (e: Exception) {

            externalFlowInProgress = false

            toast(
                "파일 화면을 열 수 없습니다: ${e.message}"
            )
        }
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(
            requestCode,
            resultCode,
            data
        )

        externalFlowInProgress = false

        if (
            resultCode != RESULT_OK ||
            data == null
        ) return

        when (requestCode) {

            PHOTO_PICK_REQUEST -> {

                val clip = data.clipData

                if (clip != null) {

                    for (i in 0 until clip.itemCount) {
                        addPhoto(clip.getItemAt(i).uri)
                    }

                } else {

                    data.data?.let {
                        addPhoto(it)
                    }
                }

                savePhotos()
                buildDiary()

                toast("사진을 보관했습니다.")
            }

            BACKUP_CREATE_REQUEST -> {

                data.data?.let {
                    writeBackup(it)
                }
            }

            BACKUP_RESTORE_REQUEST,
            REINSTALL_RECOVER_REQUEST -> {

                val uri = data.data ?: return

                val restored =
                    restoreDiaryBackup(uri)

                if (!restored) {

                    try {

                        val text =
                            contentResolver
                                .openInputStream(uri)
                                ?.use {
                                    it.readBytes()
                                        .toString(Charsets.UTF_8)
                                }

                        if (!text.isNullOrBlank()) {

                            val first = text.trim().firstOrNull()

                            if (
                                first == '{' ||
                                first == '['
                            ) {

                                val json =
                                    normalizeEntriesJson(text)

                                val before = entries.size

                                parseEntriesJson(json)

                                if (entries.size > before) {

                                    persistEntries()
                                    showScreen()

                                    toast(
                                        "일기 기록을 불러왔습니다."
                                    )

                                } else {

                                    toast(
                                        "가져올 수 있는 일기 기록이 없습니다."
                                    )
                                }
                            }
                        }

                    } catch (e: Exception) {

                        toast(
                            "파일을 읽지 못했습니다: ${e.message}"
                        )
                    }
                }
            }

            430 -> {

                data.data?.let { uri ->

                    val viewIntent = Intent(
                        Intent.ACTION_VIEW
                    ).apply {
                        setDataAndType(uri, "video/*")
                        addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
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

    // ───────── 일기 데이터 저장 ─────────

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

            prefs.edit()
                .putString("entries_json", array.toString())
                .apply()

        } catch (e: Exception) {

            toast(
                "저장 중 오류: ${e.message}"
            )
        }
    }

    private fun loadEntries() {

        entries.clear()

        val json = prefs.getString(
            "entries_json",
            "[]"
        ) ?: "[]"

        parseEntriesJson(json)
    }

    private fun parseEntriesJson(json: String) {

        val array = JSONArray(json)

        for (i in 0 until array.length()) {

            val item = array.optJSONObject(i)
                ?: continue

            val date = item.optString("date")

            if (date.isBlank()) continue

            entries.add(
                DiaryEntry(
                    id = item.optLong(
                        "id",
                        System.currentTimeMillis() + i
                    ),
                    date = date,
                    title = item.optString("title"),
                    body = item.optString("body"),
                    mood = item.optString(
                        "mood",
                        "차분함"
                    )
                )
            )
        }
    }

    // ───────── 외부 저장소 백업 탐색 ─────────

    private fun publicDiaryDir(): File {

        val base = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOCUMENTS
        )

        return File(
            base,
            "DAYFLOW-Diary"
        ).apply {
            if (!exists()) mkdirs()
        }
    }

    private fun readEntriesFromPublicStorage(): String? {

        val candidates = listOf(
            File(publicDiaryDir(), "diary.json"),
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

    // ───────── 위치 및 날씨 ─────────

    private fun hasLocationPermission(): Boolean {

        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        return fine || coarse
    }

    private fun refreshLocationWeather() {

        if (!::diaryWeatherText.isInitialized) return

        if (!hasLocationPermission()) {

            diaryWeatherText.text =
                "위치 권한을 허용하면 날씨를 확인할 수 있어요."

            return
        }

        try {

            val manager = getSystemService(
                LOCATION_SERVICE
            ) as LocationManager

            val provider = when {

                manager.isProviderEnabled(
                    LocationManager.NETWORK_PROVIDER
                ) ->
                    LocationManager.NETWORK_PROVIDER

                manager.isProviderEnabled(
                    LocationManager.GPS_PROVIDER
                ) ->
                    LocationManager.GPS_PROVIDER

                else -> null
            }

            if (provider == null) {

                diaryWeatherText.text =
                    "위치 서비스를 켜주세요."

                return
            }

            val last = manager.getLastKnownLocation(provider)

            if (last != null) {
                updateWeatherLocation(last)
            }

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

            diaryWeatherText.text =
                "위치 권한을 확인해 주세요."

        } catch (_: Exception) {

            diaryWeatherText.text =
                "날씨 정보를 확인할 수 없습니다."
        }
    }

    private fun updateWeatherLocation(location: Location) {

        Thread {

            try {

                val city = if (Build.VERSION.SDK_INT >= 33) {

                    var result = "현재 위치"

                    Geocoder(
                        this,
                        Locale.KOREA
                    ).getFromLocation(
                        location.latitude,
                        location.longitude,
                        1
                    ) { addresses ->

                        if (addresses.isNotEmpty()) {

                            val address = addresses[0]

                            result =
                                address.locality
                                    ?: address.subAdminArea
                                    ?: address.adminArea
                                    ?: "현재 위치"
                        }

                        runOnUiThread {
                            updateWeatherText(result)
                        }
                    }

                    result

                } else {

                    @Suppress("DEPRECATION")
                    val addresses = Geocoder(
                        this,
                        Locale.KOREA
                    ).getFromLocation(
                        location.latitude,
                        location.longitude,
                        1
                    )

                    addresses?.firstOrNull()?.let {
                        it.locality
                            ?: it.subAdminArea
                            ?: it.adminArea
                            ?: "현재 위치"
                    } ?: "현재 위치"
                }

                if (Build.VERSION.SDK_INT < 33) {

                    runOnUiThread {
                        updateWeatherText(city)
                    }
                }

            } catch (_: Exception) {

                runOnUiThread {
                    updateWeatherText("현재 위치")
                }
            }

        }.start()
    }

    private fun updateWeatherText(city: String) {

        if (!::diaryWeatherText.isInitialized) return

        diaryWeatherText.text =
            "$city · 위치 확인 완료"
    }

    private fun removeWeatherLocationUpdates() {

        try {

            val listener = weatherLocationListener
                ?: return

            val manager = getSystemService(
                LOCATION_SERVICE
            ) as LocationManager

            manager.removeUpdates(listener)

            weatherLocationListener = null

        } catch (_: Exception) {
        }
    }

    // ───────── 공통 디자인 함수 ─────────

    private fun rounded(
        color: Int,
        radius: Int
    ): GradientDrawable {

        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun metallicOlive(
        radius: Int
    ): GradientDrawable {

        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(145, 133, 91),
                Color.rgb(103, 96, 66),
                Color.rgb(73, 69, 49)
            )
        ).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(
                dp(1),
                Color.rgb(178, 159, 107)
            )
        }
    }

    private fun softSilver(
        radius: Int
    ): GradientDrawable {

        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(255, 255, 250),
                Color.rgb(229, 225, 213),
                Color.rgb(211, 207, 194)
            )
        ).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(
                dp(1),
                Color.rgb(190, 180, 157)
            )
        }
    }

    private fun marginParams(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): LinearLayout.LayoutParams {

        return LinearLayout.LayoutParams(
            -1,
            -2
        ).apply {
            setMargins(
                dp(left),
                dp(top),
                dp(right),
                dp(bottom)
            )
        }
    }

    private fun dp(value: Int): Int {

        return (
            value *
                resources.displayMetrics.density
            ).toInt()
    }

    private fun dp(value: Float): Int {

        return (
            value *
                resources.displayMetrics.density
            ).toInt()
    }

    private fun today(): String {

        return SimpleDateFormat(
            "yyyy-MM-dd",
            Locale.KOREA
        ).format(Date())
    }

    private fun toast(message: String) {

        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun label(
        value: String,
        size: Float,
        color: Int
    ): TextView {

        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
        }
    }

    // ───────── 3부 종료 ─────────

}
