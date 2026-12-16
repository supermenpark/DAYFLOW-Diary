package com.dayflow.daily

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.icu.util.ChineseCalendar
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale

class MainActivity : ComponentActivity() {

    companion object {
        internal const val REQ_NOTIFICATION = 1004
    }

    internal var year = 0
    internal var month = 0
    internal lateinit var monthTitle: TextView
    internal lateinit var todayBtn: TextView
    internal lateinit var gridBox: LinearLayout
    internal lateinit var pages: FrameLayout
    internal lateinit var navBox: LinearLayout
    internal var ready = false
    internal var cur = 0
    internal var ringDialog: AlertDialog? = null

    // 날짜 선택 -> 메모/음악/MY -> 세부 메뉴 상태
    internal var nestedDay: Triple<Int, Int, Int>? = null
    internal var nestedSection: String? = null // null: 날짜, "memo": 메모, "music": 음악, "my": MY
    internal var nestedSubAction: String? = null

    // 앱을 나갔다 돌아왔을 때 메뉴 상태를 정리하기 위한 값
    internal var leftAt = 0L
    internal var keepNested = false
    internal var needRestorePrompt = false

    // 새 기능용 상태
    internal var outerRoot: LinearLayout? = null
    internal var reportBox: LinearLayout? = null
    internal var lockDialog: AlertDialog? = null
    internal var unlocked = false
    internal var appliedTheme = -1

    private val restoreLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        keepNested = true
        val picked: Uri? = res.data?.data
        if (res.resultCode == Activity.RESULT_OK && picked != null) {
            val text = DataMirror.readFromUri(this, picked)
            if (text != null && applyRestore(text)) {
                Toast.makeText(this, "이전 데이터를 복구했어요", Toast.LENGTH_LONG).show()
                recreate()
            } else {
                showBackupDiagnosis(picked)
            }
        }
        if (!DataMirror.isReady(this)) DataMirror.markReady(this)
    }

    private val bannerPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        keepNested = true
        val u: Uri? = res.data?.data
        if (res.resultCode == Activity.RESULT_OK && u != null) {
            if (BgImage.save(this, u)) {
                recreate()
            } else {
                Toast.makeText(this, "사진을 불러오지 못했어요", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        keepNested = true
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val r = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            if (r != null && r.isNotEmpty()) {
                val said = r[0]
                Toast.makeText(this, Voice.add(this, said), Toast.LENGTH_LONG).show()
                val alarmMsg = VoiceAlarm.schedule(this, said)
                if (alarmMsg != null) {
                    Toast.makeText(this, alarmMsg, Toast.LENGTH_LONG).show()
                }
                WidgetProvider.refresh(this)
                show(cur)
            }
        }
    }

    private val ringtoneLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        keepNested = true
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val u: Uri? = pickedRingtoneUri(res.data!!)
            AlarmRinger.setUri(this, u)
            show(cur)
        }
    }

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        keepNested = true
    }

    internal fun dp(v: Int): Int {
        return (v * resources.displayMetrics.density).toInt()
    }

    internal fun heavyTypeface(bold: Boolean): Typeface {
        return if (bold) {
            if (Build.VERSION.SDK_INT >= 28) {
                Typeface.create(Typeface.SANS_SERIF, 800, false)
            } else {
                Typeface.create("sans-serif-black", Typeface.BOLD)
            }
        } else {
            if (Build.VERSION.SDK_INT >= 28) {
                Typeface.create(Typeface.SANS_SERIF, 600, false)
            } else {
                Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
        }
    }

    internal fun label(s: String, size: Float, bold: Boolean): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.typeface = heavyTypeface(bold)
        return t
    }

    // 목업의 명조(세리프) 글씨체
    internal fun serif(s: String, size: Float, bold: Boolean, color: String): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.typeface = Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        t.setTextColor(Color.parseColor(color))
        return t
    }

    internal fun cellText(s: String, size: Float, color: String, bold: Boolean): TextView {
        val t = label(s, size, bold)
        t.gravity = Gravity.CENTER
        t.setTextColor(Color.parseColor(color))
        return t
    }

    internal fun wrap(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    internal fun round(color: String, r: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(Color.parseColor(color))
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    internal fun softGradient(radiusDp: Int, top: String, bottom: String, edge: String? = null): GradientDrawable {
        val g = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor(top), Color.parseColor(bottom))
        )
        g.cornerRadius = dp(radiusDp).toFloat()
        if (edge != null) g.setStroke(dp(1), Color.parseColor(edge))
        return g
    }

    // 전체 배경: 위는 연한 금빛, 아래로 갈수록 짙은 올리브
    internal fun pageBackground(): GradientDrawable {
        val p = pal()
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.parseColor(p.bg1),
                Color.parseColor(p.bg2),
                Color.parseColor(p.bg3)
            )
        )
    }

    internal fun applyTheme() {
        appliedTheme = themeIndex()
        outerRoot?.background = pageBackground()
        if (::navBox.isInitialized) {
            val p = pal()
            navBox.background = softGradient(30, p.navTop, p.navBot, p.navEdge)
        }
        show(cur)
    }

    internal fun engraved(tint: Int, radiusDp: Int = 14): Drawable {
        val top: String
        val bottom: String
        val edge: String
        when (tint) {
            0 -> {
                top = "#F1EBDD"
                bottom = "#FBF8F0"
                edge = "#D8CCB4"
            }
            1 -> {
                top = "#EEE7D8"
                bottom = "#FAF7EF"
                edge = "#D7CBB3"
            }
            2 -> {
                top = "#E8E3D5"
                bottom = "#F8F5ED"
                edge = "#D2C7AE"
            }
            3 -> {
                top = "#E9E5D8"
                bottom = "#F8F5ED"
                edge = "#D5CBB6"
            }
            else -> {
                top = "#E7E2D6"
                bottom = "#F7F4EC"
                edge = "#D4CBB8"
            }
        }
        val r = dp(radiusDp).toFloat()

        val highlight = GradientDrawable()
        highlight.setColor(Color.WHITE)
        highlight.cornerRadius = r

        val body = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor(top), Color.parseColor(bottom))
        )
        body.cornerRadius = r
        body.setStroke(dp(1), Color.parseColor(edge))

        val innerShadow = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(32, 100, 91, 65), Color.TRANSPARENT)
        )
        innerShadow.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)

        val layers = LayerDrawable(arrayOf<Drawable>(highlight, body, innerShadow))
        layers.setLayerInset(0, 0, dp(1), 0, 0)
        layers.setLayerInset(1, 0, 0, 0, dp(1))
        layers.setLayerInset(2, dp(1), dp(1), dp(1), 0)
        if (Build.VERSION.SDK_INT >= 23) {
            layers.setLayerHeight(2, dp(7))
            layers.setLayerGravity(2, Gravity.TOP)
        }
        return layers
    }

    // 금빛이 테두리를 따라 계속 움직이는 배경
    internal fun goldBorder(
        base: Drawable?,
        radiusDp: Int,
        strokeDp: Float,
        periodMs: Long,
        strong: Boolean = false
    ): Drawable {
        return GoldBorderDrawable(
            base,
            dp(radiusDp).toFloat(),
            strokeDp * resources.displayMetrics.density,
            periodMs,
            strong
        )
    }

    internal fun styleButton(v: TextView, tint: Int, radiusDp: Int = 14) {
        v.background = engraved(tint, radiusDp)
        v.setTextColor(Color.parseColor("#555943"))
        v.setShadowLayer(1f, 0f, 1f, Color.WHITE)
        v.setAllCaps(false)
        v.elevation = 0f
        v.stateListAnimator = null
    }

    internal fun lunarText(y: Int, m: Int, d: Int): String {
        if (Build.VERSION.SDK_INT < 24) return "음력 정보 없음"
        return try {
            val greg = GregorianCalendar(y, m - 1, d)
            val cc = ChineseCalendar()
            cc.timeInMillis = greg.timeInMillis
            val lMonth = cc.get(ChineseCalendar.MONTH) + 1
            val lDay = cc.get(ChineseCalendar.DAY_OF_MONTH)
            val isLeap = cc.get(ChineseCalendar.IS_LEAP_MONTH) == 1
            val prefix = if (isLeap) "윤" else ""
            "음력 ${prefix}${lMonth}월 ${lDay}일"
        } catch (_: Exception) {
            "음력 정보 없음"
        }
    }

    internal fun resetToday() {
        val n = Calendar.getInstance()
        year = n.get(Calendar.YEAR)
        month = n.get(Calendar.MONTH) + 1
    }

    internal fun goToday() {
        resetToday()
        drawMonth()
    }

    internal fun daysInMonthOf(y: Int, m: Int): Int {
        val c = Calendar.getInstance()
        c.set(y, m - 1, 1, 12, 0, 0)
        return c.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    // ───────── 일정 도우미 ─────────

    internal fun isDone(raw: String): Boolean {
        return raw.startsWith("[완료] ") || raw.endsWith("|done")
    }

    internal fun undone(raw: String): String {
        val noPrefix = raw.removePrefix("[완료] ")
        return if (noPrefix.endsWith("|done")) noPrefix.removeSuffix("|done") else noPrefix
    }

    // "시|분|제목|알림코드" 형태(일정 화면에서 만든 일정)인지 확인
    internal fun isTimed(raw: String): Boolean {
        val p = raw.split("|")
        return p.size >= 3 &&
            p[0].trim().toIntOrNull() != null &&
            p[1].trim().toIntOrNull() != null
    }

    internal fun markDone(raw: String): String {
        val base = undone(raw)
        return if (isTimed(base)) {
            if (base.split("|").size >= 4) "$base|done" else "$base||done"
        } else {
            "[완료] $base"
        }
    }

    // 09:30  제목 형태로 보기 좋게 바꿈
    internal fun eventText(raw: String): String {
        val core = undone(raw)
        if (isTimed(core)) {
            val p = core.split("|")
            return String.format(
                Locale.getDefault(),
                "%02d:%02d  %s",
                p[0].trim().toInt(),
                p[1].trim().toInt(),
                p[2]
            )
        }
        return core
    }

    internal fun cancelAlarmsOf(y: Int, m: Int, d: Int, raw: String) {
        val core = undone(raw)
        if (!isTimed(core)) return
        val p = core.split("|")
        val h = p[0].trim().toInt()
        val mi = p[1].trim().toInt()
        if (p.size > 3) {
            for (cd in p[3].split(",")) {
                val off = cd.toIntOrNull() ?: continue
                try {
                    Scheduler.cancel(this, y, m, d, h, mi, off)
                } catch (_: Exception) {
                }
            }
        }
    }

    internal fun shiftDay(y: Int, m: Int, d: Int, delta: Int): Triple<Int, Int, Int> {
        val c = Calendar.getInstance()
        c.set(y, m - 1, d, 12, 0, 0)
        c.add(Calendar.DAY_OF_MONTH, delta)
        return Triple(
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH)
        )
    }

    internal fun weekdayKo(y: Int, m: Int, d: Int): String {
        val c = Calendar.getInstance()
        c.set(y, m - 1, d, 12, 0, 0)
        val names = arrayOf("일", "월", "화", "수", "목", "금", "토")
        return names[c.get(Calendar.DAY_OF_WEEK) - 1]
    }

    // 일정 하나를 다른 날짜로 옮김 (알림도 새 날짜로 다시 예약, 미완료로 되돌림)
    internal fun moveEvent(y: Int, m: Int, d: Int, index: Int, delta: Int): Boolean {
        val list = Scheduler.loadEvents(this, y, m, d).toMutableList()
        if (index !in list.indices) return false

        val item = list.removeAt(index)
        val base = undone(item)
        val t = shiftDay(y, m, d, delta)
        val target = Scheduler.loadEvents(this, t.first, t.second, t.third).toMutableList()

        if (isTimed(base)) {
            val p = base.split("|")
            val h = p[0].trim().toInt()
            val mi = p[1].trim().toInt()
            if (p.size > 3) {
                for (cd in p[3].split(",")) {
                    val off = cd.toIntOrNull() ?: continue
                    try {
                        Scheduler.cancel(this, y, m, d, h, mi, off)
                        Scheduler.schedule(this, t.first, t.second, t.third, h, mi, off, p[2])
                    } catch (_: Exception) {
                    }
                }
            }
        }
        target.add(base)

        Scheduler.saveEvents(this, y, m, d, list)
        Scheduler.saveEvents(this, t.first, t.second, t.third, target)
        return true
    }

    // 어제 못 끝낸 일정을 오늘로 가져옴
    internal fun carryOverYesterday() {
        val now = Calendar.getInstance()
        val y = now.get(Calendar.YEAR)
        val m = now.get(Calendar.MONTH) + 1
        val d = now.get(Calendar.DAY_OF_MONTH)
        val yd = shiftDay(y, m, d, -1)

        val yesterdayList = Scheduler.loadEvents(this, yd.first, yd.second, yd.third)
        val todayList = Scheduler.loadEvents(this, y, m, d).toMutableList()
        val keep = mutableListOf<String>()
        var moved = 0

        for (e in yesterdayList) {
            if (isDone(e)) {
                keep.add(e)
            } else {
                todayList.add(e)
                moved++
            }
        }

        Scheduler.saveEvents(this, yd.first, yd.second, yd.third, keep)
        Scheduler.saveEvents(this, y, m, d, todayList)

        Toast.makeText(this, "${moved}건을 오늘로 가져왔어요", Toast.LENGTH_SHORT).show()
        WidgetProvider.refresh(this)
        show(0)
    }

    internal fun showScrollDateDialog(
        title: String,
        initYear: Int,
        initMonth: Int,
        initDay: Int,
        onPicked: (yy: Int, mm: Int, dd: Int) -> Unit
    ) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        row.setPadding(dp(12), dp(12), dp(12), dp(4))

        val yearPicker = NumberPicker(this)
        yearPicker.minValue = 1920
        yearPicker.maxValue = 2100
        yearPicker.value = initYear.coerceIn(1920, 2100)
        yearPicker.wrapSelectorWheel = false

        val monthPicker = NumberPicker(this)
        monthPicker.minValue = 1
        monthPicker.maxValue = 12
        monthPicker.value = initMonth.coerceIn(1, 12)
        monthPicker.wrapSelectorWheel = true

        val dayPicker = NumberPicker(this)
        dayPicker.minValue = 1
        dayPicker.maxValue = daysInMonthOf(yearPicker.value, monthPicker.value)
        dayPicker.value = initDay.coerceIn(1, daysInMonthOf(yearPicker.value, monthPicker.value))
        dayPicker.wrapSelectorWheel = true

        fun syncDays() {
            val maxD = daysInMonthOf(yearPicker.value, monthPicker.value)
            dayPicker.maxValue = maxD
            if (dayPicker.value > maxD) {
                dayPicker.value = maxD
            }
        }
        yearPicker.setOnValueChangedListener { _, _, _ -> syncDays() }
        monthPicker.setOnValueChangedListener { _, _, _ -> syncDays() }

        val yl = label("년", 15f, true)
        yl.setTextColor(Color.parseColor("#222222"))
        yl.setPadding(dp(2), 0, dp(8), 0)
        val ml = label("월", 15f, true)
        ml.setTextColor(Color.parseColor("#222222"))
        ml.setPadding(dp(2), 0, dp(8), 0)
        val dl = label("일", 15f, true)
        dl.setTextColor(Color.parseColor("#222222"))
        dl.setPadding(dp(2), 0, 0, 0)

        row.addView(yearPicker)
        row.addView(yl)
        row.addView(monthPicker)
        row.addView(ml)
        row.addView(dayPicker)
        row.addView(dl)

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(row)
            .setPositiveButton("확인") { _, _ ->
                onPicked(yearPicker.value, monthPicker.value, dayPicker.value)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    internal fun pickYearMonth() {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        row.setPadding(dp(16), dp(12), dp(16), dp(4))

        val yearPicker = NumberPicker(this)
        yearPicker.minValue = 1970
        yearPicker.maxValue = 2100
        yearPicker.value = year.coerceIn(1970, 2100)
        yearPicker.wrapSelectorWheel = false

        val monthPicker = NumberPicker(this)
        monthPicker.minValue = 1
        monthPicker.maxValue = 12
        monthPicker.value = month.coerceIn(1, 12)
        monthPicker.wrapSelectorWheel = true

        val yl = label("년", 16f, true)
        yl.setTextColor(Color.parseColor("#222222"))
        yl.setPadding(dp(4), 0, dp(16), 0)
        val ml = label("월", 16f, true)
        ml.setTextColor(Color.parseColor("#222222"))
        ml.setPadding(dp(4), 0, 0, 0)

        row.addView(yearPicker)
        row.addView(yl)
        row.addView(monthPicker)
        row.addView(ml)

        AlertDialog.Builder(this)
            .setTitle("연·월 선택")
            .setView(row)
            .setPositiveButton("이동") { _, _ ->
                year = yearPicker.value
                month = monthPicker.value
                drawMonth()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    internal fun quickAddEventForDay(y: Int, m: Int, d: Int) {
        val input = EditText(this)
        input.hint = "${m}월 ${d}일 할 일 또는 메모 입력"
        val container = FrameLayout(this)
        container.setPadding(dp(20), dp(8), dp(20), 0)
        container.addView(input, FrameLayout.LayoutParams(-1, -2))

        AlertDialog.Builder(this)
            .setTitle("${y}년 ${m}월 ${d}일 빠른 추가")
            .setView(container)
            .setPositiveButton("저장") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    val current = Scheduler.loadEvents(this, y, m, d).toMutableList()
                    current.add(text)
                    Scheduler.saveEvents(this, y, m, d, current)
                    WidgetProvider.refresh(this)
                    Toast.makeText(this, "저장했어요", Toast.LENGTH_SHORT).show()
                    show(0)
                } else {
                    Toast.makeText(this, "내용을 입력해 주세요", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    internal fun handleEventTap(y: Int, m: Int, d: Int, index: Int, rawText: String) {
        val done = isDone(rawText)
        val toggleLabel = if (done) "미완료로 되돌리기" else "완료 표시하기"
        val items = arrayOf<CharSequence>(toggleLabel, "내일로 미루기", "삭제하기")

        AlertDialog.Builder(this)
            .setTitle(eventText(rawText))
            .setItems(items) { _, which ->
                val list = Scheduler.loadEvents(this, y, m, d).toMutableList()
                if (index in list.indices) {
                    if (which == 0) {
                        list[index] = if (done) undone(rawText) else markDone(rawText)
                        Scheduler.saveEvents(this, y, m, d, list)
                        Toast.makeText(
                            this,
                            if (done) "완료 해제했어요" else "완료 처리했어요",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else if (which == 1) {
                        if (moveEvent(y, m, d, index, 1)) {
                            Toast.makeText(this, "내일로 미뤘어요", Toast.LENGTH_SHORT).show()
                        }
                    } else if (which == 2) {
                        cancelAlarmsOf(y, m, d, list[index])
                        list.removeAt(index)
                        Scheduler.saveEvents(this, y, m, d, list)
                        Toast.makeText(this, "일정을 삭제했어요", Toast.LENGTH_SHORT).show()
                    }
                    WidgetProvider.refresh(this)
                    show(0)
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    internal fun pickedRingtoneUri(data: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= 33) {
            data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        keepNested = true
        if (requestCode == REQ_NOTIFICATION) {
            return
        }
        LocalMusic.onResult(requestCode, grantResults)
    }

    override fun onResume() {
        super.onResume()

        if (ready && lockEnabled()) {
            val away = leftAt > 0L && System.currentTimeMillis() - leftAt > 30000L
            if (!unlocked || away) {
                unlocked = false
                showLockDialog()
            }
        }

        if (!keepNested && nestedDay != null && leftAt > 0L &&
            System.currentTimeMillis() - leftAt > 2000L
        ) {
            nestedDay = null
            nestedSection = null
            nestedSubAction = null
        }
        val comingBack = keepNested
        keepNested = false

        if (AlarmRinger.ringing) showRingingDialog()
        if (ready) {
            if (themeIndex() != appliedTheme && !isEmbeddedActive()) {
                applyTheme()
            }
            if (cur == 0 && (!isEmbeddedActive() || comingBack)) {
                show(0)
            }
            WidgetProvider.refresh(this)
            Weather.refresh(this) {
                runOnUiThread {
                    if (cur == 0 && !isFinishing && !isEmbeddedActive()) show(0)
                }
            }

            if (!lockEnabled() || unlocked) {
                Capsule.showDue(this)
            }
        }
    }

    internal fun showRingingDialog() {
        if (ringDialog?.isShowing == true) return
        ringDialog = AlertDialog.Builder(this)
            .setTitle("⏰ 알람이 울리고 있어요")
            .setCancelable(false)
            .setPositiveButton("끄기") { _, _ -> AlarmRinger.stopAll(this) }
            .setNeutralButton("5분 뒤 다시") { _, _ ->
                AlarmScheduler.snooze(this, "알람", 5)
                AlarmRinger.stopAll(this)
            }
            .show()
    }

    internal fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "예: 1분 후 약속 알람 울려줘")
        try {
            voiceLauncher.launch(i)
        } catch (_: Exception) {
            Toast.makeText(this, "이 폰에서 음성 인식을 쓸 수 없어요", Toast.LENGTH_SHORT).show()
        }
    }

    internal fun pickRingtone() {
        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "알람음 선택")
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, AlarmRinger.uri(this))
        ringtoneLauncher.launch(i)
    }

    // ───────── 목업 디자인: 상단 헤더 ─────────

    internal fun quoteOfDay(): String {
        val quotes = arrayOf(
            "오늘도, 좋은 하루가 되세요.",
            "작은 하루가 모여 큰 흐름이 돼요.",
            "천천히, 그러나 멈추지 않고.",
            "오늘의 나에게 수고했다고 말해 주세요.",
            "좋은 일은 가까이에 있어요.",
            "한 걸음이면 충분해요.",
            "당신의 하루를 응원해요."
        )
        val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1
        return quotes[dow.coerceIn(0, quotes.lastIndex)]
    }

    internal fun buildHeader(): View {
        val box = FrameLayout(this)
        val bgd = BgImage.drawable(this)
        if (bgd != null) {
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setImageDrawable(bgd)
            box.addView(iv, FrameLayout.LayoutParams(-1, -1))
        } else {
            DailyBanner.attach(box)
        }

        val scrim = View(this)
        scrim.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#A6FFF6D6"), Color.parseColor("#00FFF6D6"))
        )
        box.addView(scrim, FrameLayout.LayoutParams(-1, dp(170), Gravity.TOP))

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(0, dp(34), 0, 0)
        val t1 = serif("DAYFLOW DAILY", 38f, true, "#FFE9A6")
        t1.setShadowLayer(8f, 0f, 2f, Color.parseColor("#99000000"))
        t1.letterSpacing = 0.05f
        t1.gravity = Gravity.CENTER
        val t2 = serif("Live the Day, Flow the Life", 14f, false, "#F6EFD0")
        t2.typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        t2.setShadowLayer(6f, 0f, 1f, Color.parseColor("#99000000"))
        t2.gravity = Gravity.CENTER

        val plate = LinearLayout(this)
        plate.orientation = LinearLayout.VERTICAL
        plate.gravity = Gravity.CENTER_HORIZONTAL
        plate.setPadding(dp(24), dp(8), dp(24), dp(10))
        plate.background = goldBorder(round("#B3202414", 22), 22, 3.5f, 3600L, true)
        plate.addView(t1)
        plate.addView(t2)
        col.addView(plate, LinearLayout.LayoutParams(-2, -2))
        box.addView(col, FrameLayout.LayoutParams(-1, -2))

        val menuBtn = label("☰", 26f, true)
        menuBtn.setTextColor(Color.parseColor("#4A4A1E"))
        menuBtn.setPadding(dp(14), dp(8), dp(14), dp(8))
        menuBtn.setOnClickListener { showMainMenu() }
        val mlp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
        mlp.topMargin = dp(34)
        box.addView(menuBtn, mlp)

        val gearBtn = label("⚙", 26f, true)
        gearBtn.setTextColor(Color.parseColor("#4A4A1E"))
        gearBtn.setPadding(dp(14), dp(8), dp(14), dp(8))
        gearBtn.setOnClickListener {
            val n = Calendar.getInstance()
            openNestedDay(
                n.get(Calendar.YEAR),
                n.get(Calendar.MONTH) + 1,
                n.get(Calendar.DAY_OF_MONTH),
                "my",
                null
            )
        }
        val glp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
        glp.topMargin = dp(34)
        box.addView(gearBtn, glp)

        val p = pal()
        val quote = label("“" + quoteOfDay() + "”", 14f, false)
        quote.setTextColor(Color.parseColor("#F6F0D2"))
        quote.setShadowLayer(2f, 0f, 1f, Color.parseColor("#66000000"))
        quote.gravity = Gravity.CENTER
        quote.setPadding(dp(26), dp(10), dp(26), dp(10))
        quote.background = softGradient(22, p.dark1, p.dark2, p.edge)
        val qlp = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        qlp.bottomMargin = dp(22)
        box.addView(quote, qlp)

        return box
    }

    internal fun showMainMenu() {
        val items = arrayOf<CharSequence>(
            "오늘로 이동",
            "🔍 일정·메모 검색",
            "🎨 테마 바꾸기",
            "🛒 오늘 쇼핑 링크",
            "💌 타임캡슐",
            "MY 설정"
        )
        AlertDialog.Builder(this)
            .setItems(items) { _, which ->
                val n = Calendar.getInstance()
                val y = n.get(Calendar.YEAR)
                val m = n.get(Calendar.MONTH) + 1
                val d = n.get(Calendar.DAY_OF_MONTH)
                when (which) {
                    0 -> {
                        resetToday()
                        closeNestedDay()
                    }
                    1 -> showSearchDialog()
                    2 -> pickTheme()
                    3 -> {
                        ShopLinks.onChanged = { drawMonth() }
                        ShopLinks.show(this, y, m, d)
                    }
                    4 -> Capsule.list(this)
                    else -> openNestedDay(y, m, d, "my", null)
                }
            }
            .show()
    }

    // ───────── 목업 디자인: 하단 탭 ─────────

    internal fun updateNav() {
        navBox.removeAllViews()

        val active = when {
            nestedDay == null -> 0
            nestedSection == "memo" -> 1
            nestedSection == "music" -> 2
            nestedSection == "my" -> 3
            else -> 0
        }
        val icons = arrayOf("🏠", "📝", "🎵", "👤")
        val names = arrayOf("홈", "메모", "음악", "MY")
        val p = pal()

        for (idx in 0..3) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER
            if (idx == active) {
                item.background = softGradient(24, p.dark1, p.dark2, p.edge)
            }
            val ic = label(icons[idx], 19f, false)
            ic.gravity = Gravity.CENTER
            val tx = label(names[idx], 11f, true)
            tx.setTextColor(Color.parseColor("#F3ECC8"))
            tx.gravity = Gravity.CENTER
            tx.setPadding(0, dp(1), 0, 0)
            item.addView(ic)
            item.addView(tx)
            item.setOnClickListener { onNavTap(idx) }

            val lp = LinearLayout.LayoutParams(0, dp(56), 1f)
            lp.setMargins(dp(2), 0, dp(2), 0)
            navBox.addView(item, lp)
        }

        navBox.visibility =
            if (nestedDay != null && nestedSubAction == "memo_view") View.GONE else View.VISIBLE
    }

    internal fun onNavTap(idx: Int) {
        val n = Calendar.getInstance()
        val y = n.get(Calendar.YEAR)
        val m = n.get(Calendar.MONTH) + 1
        val d = n.get(Calendar.DAY_OF_MONTH)
        when (idx) {
            0 -> closeNestedDay()
            1 -> openNestedDay(y, m, d, "memo", null)
            2 -> openNestedDay(y, m, d, "music", null)
            else -> openNestedDay(y, m, d, "my", null)
        }
    }

    internal fun installInsets(outer: View) {
        outer.setOnApplyWindowInsetsListener { _, insets ->
            val bottomInset = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(android.view.WindowInsets.Type.systemBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            val lp = navBox.layoutParams as LinearLayout.LayoutParams
            lp.bottomMargin = dp(10) + bottomInset
            navBox.layoutParams = lp
            insets
        }
    }

    internal fun openNestedDay(y: Int, m: Int, d: Int, section: String? = null, subAction: String? = null) {
        nestedDay = Triple(y, m, d)
        nestedSection = section
        nestedSubAction = subAction
        show(0)
    }

    internal fun closeNestedDay() {
        nestedDay = null
        nestedSection = null
        nestedSubAction = null
        show(0)
    }

    override fun startActivity(intent: Intent?, options: Bundle?) {
        keepNested = true
        super.startActivity(intent, options)
    }

    // 메모장 맨 위에 바로 글을 쓰는 입력칸
    internal fun buildMemoEditor(y: Int, m: Int, d: Int): View {
        val c = card()
        c.setPadding(dp(14), dp(12), dp(14), dp(12))

        val titleRow = LinearLayout(this)
        titleRow.orientation = LinearLayout.HORIZONTAL
        titleRow.gravity = Gravity.CENTER_VERTICAL

        val dateLabel = label("✏️ ${y}년 ${m}월 ${d}일 메모", 14f, true)
        dateLabel.setTextColor(Color.parseColor("#555943"))
        titleRow.addView(dateLabel, wrap())

        val dateBtn = label("날짜 변경", 12f, true)
        styleButton(dateBtn, 1, 12)
        dateBtn.setPadding(dp(10), dp(5), dp(10), dp(5))
        dateBtn.setOnClickListener {
            showScrollDateDialog("메모 날짜 선택", y, m, d) { yy, mm, dd ->
                nestedDay = Triple(yy, mm, dd)
                show(0)
            }
        }
        titleRow.addView(dateBtn)
        c.addView(titleRow)

        val existing = Scheduler.getMemo(this, y, m, d)
        if (existing.isNotBlank()) {
            val note = label("이 날짜에 이미 메모가 있어요. 저장하면 아래에 이어서 붙어요.", 11.5f, false)
            note.setTextColor(Color.parseColor("#8895A7"))
            note.setPadding(0, dp(4), 0, 0)
            c.addView(note)
        }

        val input = EditText(this)
        input.hint = "여기에 바로 적어 보세요"
        input.minLines = 5
        input.gravity = Gravity.TOP or Gravity.START
        input.textSize = 15f
        input.setTextColor(Color.parseColor("#222222"))
        input.setHintTextColor(Color.parseColor("#A7A092"))
        input.background = round("#F8F5ED", 12)
        input.setPadding(dp(12), dp(10), dp(12), dp(10))
        val ilp = LinearLayout.LayoutParams(-1, -2)
        ilp.topMargin = dp(8)
        c.addView(input, ilp)

        val save = label("저장", 14f, true)
        save.gravity = Gravity.CENTER
        styleButton(save, 0, 12)
        save.setPadding(0, dp(10), 0, dp(10))
        save.setOnClickListener {
            val text = input.text.toString().trim()
            if (text.isEmpty()) {
                Toast.makeText(this, "내용을 입력해 주세요", Toast.LENGTH_SHORT).show()
            } else {
                val old = Scheduler.getMemo(this, y, m, d)
                val merged = if (old.isBlank()) text else old.trimEnd() + "\n" + text
                Scheduler.setMemo(this, y, m, d, merged)
                Toast.makeText(this, "저장했어요", Toast.LENGTH_SHORT).show()
                WidgetProvider.refresh(this)
                show(0)
            }
        }
        val slp = LinearLayout.LayoutParams(-1, -2)
        slp.topMargin = dp(8)
        c.addView(save, slp)

        return c
    }

    // 날짜 상세 화면(DayActivity) 열기
    internal fun openDayEditor(y: Int, m: Int, d: Int) {
        val i = Intent(this, DayActivity::class.java)
        i.putExtra("y", y)
        i.putExtra("m", m)
        i.putExtra("d", d)
        keepNested = true
        startActivity(i)
    }

    // ───────── 재설치 후 데이터 복구 ─────────

    internal fun applyRestore(text: String): Boolean {
        val n = DataMirror.restore(this, text)
        if (n < 0) return false
        DataMirror.markReady(this)
        Fortune.load(this)
        rescheduleAlarmsAfterRestore()
        return true
    }

    internal fun autoRestoreIfNeeded() {
        if (DataMirror.isReady(this)) return

        val text = DataMirror.readLatest(this)
        if (text != null && applyRestore(text)) {
            Toast.makeText(this, "이전 데이터를 자동으로 복구했어요", Toast.LENGTH_LONG).show()
            return
        }

        if (DataMirror.backupFolderExists()) {
            needRestorePrompt = true
        } else {
            DataMirror.markReady(this)
        }
    }

    internal fun promptRestore() {
        AlertDialog.Builder(this)
            .setTitle("이전 데이터 복구")
            .setMessage(
                "이전에 쓰던 일정·메모·D-day 백업 파일이 휴대폰에 남아 있어요.\n\n" +
                    "이번 한 번만 파일을 골라 주세요. 그 뒤로는 자동으로 저장되고, 다시 설치해도 자동으로 복구돼요.\n\n" +
                    "'나중에'를 누르면 MY → 백업·홈 배너에서 언제든 불러올 수 있어요."
            )
            .setPositiveButton("파일 선택해서 복구") { _, _ -> pickBackupFile() }
            .setNeutralButton("나중에") { _, _ -> DataMirror.markReady(this) }
            .setNegativeButton("새로 시작") { _, _ ->
                AlertDialog.Builder(this)
                    .setMessage("이전 기록 없이 새로 시작할까요? (이전 백업 파일은 그대로 남아 있어요)")
                    .setPositiveButton("새로 시작") { _, _ -> DataMirror.markReady(this) }
                    .setNegativeButton("취소") { _, _ -> promptRestore() }
                    .setCancelable(false)
                    .show()
            }
            .setOnCancelListener { DataMirror.markReady(this) }
            .show()
    }

    internal fun pickBackupFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.putExtra(
            Intent.EXTRA_MIME_TYPES,
            arrayOf("application/json", "text/plain", "application/octet-stream")
        )
        if (Build.VERSION.SDK_INT >= 26) {
            i.putExtra(
                "android.provider.extra.INITIAL_URI",
                Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADocuments%2FDAYFLOW_DAILY")
            )
        }
        try {
            restoreLauncher.launch(i)
        } catch (_: Exception) {
            Toast.makeText(this, "파일 선택 화면을 열 수 없어요", Toast.LENGTH_SHORT).show()
        }
    }

    internal fun rescheduleAlarmsAfterRestore() {
        try {
            val now = System.currentTimeMillis()
            for (i in 0..400) {
                val day = Calendar.getInstance()
                day.add(Calendar.DAY_OF_MONTH, i)
                val y = day.get(Calendar.YEAR)
                val m = day.get(Calendar.MONTH) + 1
                val d = day.get(Calendar.DAY_OF_MONTH)

                for (raw in Scheduler.loadEvents(this, y, m, d)) {
                    if (isDone(raw)) continue
                    val core = undone(raw)
                    if (!isTimed(core)) continue
                    val p = core.split("|")
                    if (p.size <= 3) continue

                    val h = p[0].trim().toInt()
                    val mi = p[1].trim().toInt()
                    for (cd in p[3].split(",")) {
                        val off = cd.toIntOrNull() ?: continue
                        val t = Calendar.getInstance()
                        t.set(y, m - 1, d, h, mi, 0)
                        t.add(Calendar.DAY_OF_MONTH, -off)
                        if (t.timeInMillis > now) {
                            try {
                                Scheduler.schedule(this, y, m, d, h, mi, off, p[2])
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    internal fun showBackupDiagnosis(uri: Uri) {
        var info = "파일을 읽지 못했어요."
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) {
                val isZip = bytes.size >= 2 && bytes[0].toInt() == 0x50 && bytes[1].toInt() == 0x4B
                info = if (isZip) {
                    "압축(ZIP) 파일이에요.\n크기: ${bytes.size}바이트"
                } else {
                    "크기: ${bytes.size}바이트\n\n" + String(bytes, Charsets.UTF_8).take(600)
                }
            }
        } catch (_: Throwable) {
        }

        val name = uri.lastPathSegment ?: "알 수 없음"
        val tv = TextView(this)
        tv.text = "파일 이름: $name\n\n$info"
        tv.textSize = 12f
        tv.setTextIsSelectable(true)
        tv.setPadding(dp(18), dp(12), dp(18), dp(12))
        val sv = ScrollView(this)
        sv.addView(tv)

        AlertDialog.Builder(this)
            .setTitle("새 앱 형식이 아니에요")
            .setView(sv)
            .setPositiveButton("확인", null)
            .show()
    }

    internal fun isEmbeddedActive(): Boolean {
        return nestedDay != null &&
            (nestedSubAction == "memo_view" || nestedSubAction == "player")
    }

    override fun onStop() {
        super.onStop()
        leftAt = System.currentTimeMillis()
        try {
            DataMirror.saveIfReady(this)
        } catch (_: Throwable) {
        }
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (nestedSubAction != null) {
                    nestedSubAction = null
                    show(0)
                } else if (nestedSection != null) {
                    nestedSection = null
                    show(0)
                } else if (nestedDay != null) {
                    closeNestedDay()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    // 메모장·플레이어를 스크롤 안에 넣지 않고 화면 전체로 보여줌
    internal fun buildEmbeddedScreen(
        title: String,
        backLabel: String,
        extra: View?,
        content: () -> View
    ): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(0, dp(24), 0, 0)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12), dp(4), dp(12), dp(8))

        val back = label(backLabel, 13f, true)
        styleButton(back, 0, 12)
        back.setPadding(dp(12), dp(6), dp(12), dp(6))
        back.setOnClickListener {
            nestedSubAction = null
            show(0)
        }
        bar.addView(back)

        val titleView = label(title, 16f, true)
        titleView.setTextColor(Color.parseColor("#F6F0D2"))
        titleView.setPadding(dp(10), 0, dp(8), 0)
        bar.addView(titleView, wrap())

        val close = label("✕", 14f, true)
        styleButton(close, 1, 12)
        close.setPadding(dp(10), dp(5), dp(10), dp(5))
        close.setOnClickListener { closeNestedDay() }
        bar.addView(close)

        col.addView(bar, LinearLayout.LayoutParams(-1, -2))

        if (extra != null) {
            val elp = LinearLayout.LayoutParams(-1, -2)
            elp.setMargins(dp(12), 0, dp(12), dp(8))
            col.addView(extra, elp)
        }

        val holder = FrameLayout(this)
        holder.addView(content(), FrameLayout.LayoutParams(-1, -1))
        col.addView(holder, LinearLayout.LayoutParams(-1, 0, 1f))
        return col
    }

    internal fun circleButton(text: String): TextView {
        val p = pal()
        val t = label(text, 22f, true)
        t.gravity = Gravity.CENTER
        t.setTextColor(Color.parseColor("#F6F0D2"))
        t.background = goldBorder(softGradient(18, p.dark1, p.dark2, null), 18, 2f, 3600L)
        return t
    }

    internal fun buildHome(): View {
        val currentNested = nestedDay
        if (currentNested != null) {
            if (nestedSection == "memo" && nestedSubAction == "memo_view") {
                val editor = buildMemoEditor(
                    currentNested.first,
                    currentNested.second,
                    currentNested.third
                )
                return buildEmbeddedScreen("📝 메모장", "‹ 메모 메뉴", editor) { MemoView.build(this) }
            }
            if (nestedSection == "music" && nestedSubAction == "player") {
                return buildEmbeddedScreen("🎵 음악 플레이어", "‹ 음악 메뉴", null) { MusicView.build(this) }
            }
            return buildNestedFrame(currentNested.first, currentNested.second, currentNested.third)
        }

        val sv = ScrollView(this)
        sv.setBackgroundColor(Color.TRANSPARENT)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(0, 0, 0, dp(16))
        sv.addView(root)

        root.addView(buildHeader(), LinearLayout.LayoutParams(-1, dp(250)))

        val cal = LinearLayout(this)
        cal.orientation = LinearLayout.VERTICAL
        cal.background = goldBorder(softGradient(28, "#FCF8E8", "#E9E0BE", null), 28, 2.5f, 6000L)
        cal.elevation = dp(6).toFloat()
        cal.setPadding(dp(6), dp(4), dp(6), dp(12))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(dp(6), dp(10), dp(6), dp(10))

        val prev = circleButton("‹")
        head.addView(prev, LinearLayout.LayoutParams(dp(36), dp(36)))

        monthTitle = serif("", 23f, true, "#2B2A1C")
        monthTitle.gravity = Gravity.CENTER
        monthTitle.setOnClickListener { pickYearMonth() }
        head.addView(monthTitle, wrap())

        todayBtn = label("오늘", 12f, true)
        todayBtn.gravity = Gravity.CENTER
        styleButton(todayBtn, 0, 12)
        todayBtn.background = goldBorder(engraved(0, 12), 12, 1.8f, 3200L)
        todayBtn.setPadding(dp(10), dp(5), dp(10), dp(5))
        todayBtn.setOnClickListener { goToday() }
        val tlp = LinearLayout.LayoutParams(-2, -2)
        tlp.setMargins(0, 0, dp(8), 0)
        head.addView(todayBtn, tlp)

        val next = circleButton("›")
        head.addView(next, LinearLayout.LayoutParams(dp(36), dp(36)))
        cal.addView(head)

        val week = LinearLayout(this)
        week.orientation = LinearLayout.HORIZONTAL
        week.setBackgroundColor(Color.parseColor("#EFE6C6"))
        val dayNames = arrayOf("일", "월", "화", "수", "목", "금", "토")
        for (i in 0..6) {
            var color = "#3A3920"
            if (i == 0) color = "#C62828"
            if (i == 6) color = "#2E6B2E"
            val w = serif(dayNames[i], 15f, true, color)
            w.gravity = Gravity.CENTER
            w.setPadding(0, dp(9), 0, dp(9))
            week.addView(w, wrap())
        }
        cal.addView(week)

        gridBox = LinearLayout(this)
        gridBox.orientation = LinearLayout.VERTICAL
        cal.addView(gridBox)

        prev.setOnClickListener {
            month -= 1
            if (month < 1) {
                month = 12
                year -= 1
            }
            drawMonth()
        }
        next.setOnClickListener {
            month += 1
            if (month > 12) {
                month = 1
                year += 1
            }
            drawMonth()
        }

        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(dp(12), dp(-6), dp(12), dp(12))
        root.addView(cal, lp)

        addCard(root, weatherCard(), 12)
        addCard(root, fortuneHeroCard(), 12)
        addCard(root, reportCard(), 12)
        addCard(root, todayFocusCard(), 12)
        addCard(root, upcomingCard(), 12)
        addCard(root, briefCard(), 20)

        drawMonth()
        return sv
    }

    internal fun addDday() {
        val n = Calendar.getInstance()
        showScrollDateDialog(
            "D-day 날짜 선택",
            n.get(Calendar.YEAR),
            n.get(Calendar.MONTH) + 1,
            n.get(Calendar.DAY_OF_MONTH)
        ) { yy, mm, dd ->
            val e = EditText(this)
            e.hint = "이름 (예: 여행, 시험)"
            val container = FrameLayout(this)
            container.setPadding(dp(20), dp(8), dp(20), 0)
            container.addView(e, FrameLayout.LayoutParams(-1, -2))
            AlertDialog.Builder(this)
                .setTitle("D-day 이름")
                .setView(container)
                .setPositiveButton("저장") { _, _ ->
                    val t = e.text.toString().trim()
                    if (t.isNotEmpty()) {
                        Extra.ddaySet(this, yy, mm, dd, t)
                        WidgetProvider.refresh(this)
                        show(cur)
                    } else {
                        Toast.makeText(this, "D-day 이름을 입력해 주세요", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("취소", null)
                .show()
        }
    }

    internal fun clearAllDdays() {
        getSharedPreferences("dayflow_daily_dday", Context.MODE_PRIVATE).edit().clear().apply()
        WidgetProvider.refresh(this)
        show(cur)
    }

    internal fun pickBirth() {
        showScrollDateDialog("생일 선택 (위아래로 스크롤)", 1990, 1, 1) { yy, mm, dd ->
            Fortune.setBirth(this, yy, mm, dd)
            WidgetProvider.refresh(this)
            show(cur)
        }
    }

    internal fun show(i: Int) {
        cur = i
        if (i != 0) {
            nestedDay = null
            nestedSection = null
            nestedSubAction = null
        }
        pages.removeAllViews()
        val v: View = when (i) {
            0 -> buildHome()
            1 -> MemoView.build(this)
            2 -> MusicView.build(this)
            else -> buildHome()
        }
        pages.addView(v, FrameLayout.LayoutParams(-1, -1))
        if (::navBox.isInitialized) updateNav()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val crashPrefs = getSharedPreferences("crash", MODE_PRIVATE)
        val crash = crashPrefs.getString("msg", null)
        if (crash != null) {
            crashPrefs.edit().clear().apply()
            val tv = TextView(this)
            tv.text = crash
            tv.setPadding(40, 100, 40, 40)
            setContentView(tv)
            return
        }
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            val st = e.stackTrace.take(8).joinToString("\n")
            getSharedPreferences("crash", MODE_PRIVATE).edit()
                .putString("msg", e.toString() + "\n" + st).apply()
            android.os.Process.killProcess(android.os.Process.myPid())
        }

        setupBackHandling()
        autoRestoreIfNeeded()
        Fortune.load(this)

        if (Build.VERSION.SDK_INT >= 33) {
            notificationPermLauncher.launch("android.permission.POST_NOTIFICATIONS")
        }

        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        resetToday()

        pages = FrameLayout(this)

        val p = pal()
        navBox = LinearLayout(this)
        navBox.orientation = LinearLayout.HORIZONTAL
        navBox.gravity = Gravity.CENTER
        navBox.background = softGradient(30, p.navTop, p.navBot, p.navEdge)
        navBox.elevation = dp(8).toFloat()
        navBox.setPadding(dp(6), dp(6), dp(6), dp(6))

        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        outer.background = pageBackground()
        outerRoot = outer
        appliedTheme = themeIndex()
        outer.addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
        val nlp = LinearLayout.LayoutParams(-1, -2)
        nlp.setMargins(dp(10), dp(4), dp(10), dp(10))
        outer.addView(navBox, nlp)
        installInsets(outer)
        setContentView(outer)

        ready = true
        show(0)
        if (needRestorePrompt) {
            needRestorePrompt = false
            promptRestore()
        }
        WidgetProvider.refresh(this)
        Weather.refresh(this) {
            runOnUiThread {
                if (cur == 0 && !isFinishing && !isEmbeddedActive()) show(0)
            }
        }
    }

    internal fun dotRow(event: Boolean, memo: Boolean): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER

        val colors = ArrayList<String>()
        if (event) colors.add("#E53935")
        if (memo) colors.add("#6F8A3A")

        for (c in colors) {
            val dot = View(this)
            val g = GradientDrawable()
            g.shape = GradientDrawable.OVAL
            g.setColor(Color.parseColor(c))
            dot.background = g
            val lp = LinearLayout.LayoutParams(dp(6), dp(6))
            lp.setMargins(dp(1), 0, dp(1), 0)
            row.addView(dot, lp)
        }
        return row
    }

    internal fun cellTag(text: String, color: String, dotColor: String): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER

        val dot = View(this)
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(Color.parseColor(dotColor))
        dot.background = g
        val dlp = LinearLayout.LayoutParams(dp(6), dp(6))
        dlp.setMargins(0, 0, dp(2), 0)
        row.addView(dot, dlp)

        val tv = label(text, 8.5f, false)
        tv.setTextColor(Color.parseColor(color))
        tv.maxLines = 1
        tv.ellipsize = TextUtils.TruncateAt.END
        tv.maxWidth = dp(44)
        row.addView(tv)
        return row
    }

    internal fun gridLine(): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(Color.TRANSPARENT)
        g.setStroke(1, Color.parseColor("#E2D8B6"))
        return g
    }

    internal fun drawMonth() {
        if (!::gridBox.isInitialized || !::monthTitle.isInitialized) return
        monthTitle.text = "${year}년 ${month}월"
        gridBox.removeAllViews()

        val p = pal()
        val first = Calendar.getInstance()
        first.set(year, month - 1, 1, 12, 0, 0)
        val startOffset = first.get(Calendar.DAY_OF_WEEK) - 1
        val daysInMonth = first.getActualMaximum(Calendar.DAY_OF_MONTH)

        val today = Calendar.getInstance()
        val ty = today.get(Calendar.YEAR)
        val tm = today.get(Calendar.MONTH) + 1
        val td = today.get(Calendar.DAY_OF_MONTH)

        val capsuleKeys = Capsule.dateKeys(this)

        todayBtn.visibility = if (year == ty && month == tm) View.INVISIBLE else View.VISIBLE

        var day = 1 - startOffset
        while (day <= daysInMonth) {
            val weekRow = LinearLayout(this)
            weekRow.orientation = LinearLayout.HORIZONTAL
            for (col in 0..6) {
                val inMonth = day in 1..daysInMonth
                val dt: Triple<Int, Int, Int> = if (inMonth) {
                    Triple(year, month, day)
                } else if (day < 1) {
                    shiftDay(year, month, 1, day - 1)
                } else {
                    shiftDay(year, month, daysInMonth, day - daysInMonth)
                }
                val cy = dt.first
                val cm = dt.second
                val cd = dt.third

                val cell = LinearLayout(this)
                cell.orientation = LinearLayout.VERTICAL
                cell.gravity = Gravity.CENTER
                cell.background = gridLine()

                val isToday = cy == ty && cm == tm && cd == td
                val holiday = if (inMonth) CalData.holidayOf(cy, cm, cd) else null

                var numColor = "#2B2A1C"
                if (col == 0 || holiday != null) {
                    numColor = "#B71C1C"
                } else if (col == 6) {
                    numColor = "#2F6B2F"
                }
                if (!inMonth) numColor = "#ADA891"
                if (isToday) numColor = "#F7F1D2"

                val numView = serif(cd.toString(), 20f, true, numColor)
                numView.gravity = Gravity.CENTER
                val mood = if (inMonth) getMood(cy, cm, cd) else 0
                if (mood in 1..moodEmojis.size) {
                    val numRow = LinearLayout(this)
                    numRow.orientation = LinearLayout.HORIZONTAL
                    numRow.gravity = Gravity.CENTER
                    numRow.addView(numView)
                    val moodView = label(moodEmojis[mood - 1], 10f, false)
                    moodView.setPadding(dp(1), 0, 0, 0)
                    numRow.addView(moodView)
                    cell.addView(numRow)
                } else {
                    cell.addView(numView)
                }

                val tagText: String? = if (inMonth) {
                    holiday ?: Extra.ddayGet(this, cy, cm, cd)
                } else {
                    null
                }

                if (isToday) {
                    cell.addView(cellTag("오늘", "#F7F1D2", "#FFF3B0"))
                    if (tagText != null) {
                        cell.addView(cellTag(tagText, "#F7F1D2", "#FFB74D"))
                    } else if (inMonth) {
                        val hasEvent = Scheduler.loadEvents(this, cy, cm, cd).isNotEmpty()
                        val hasMemo = Scheduler.getMemo(this, cy, cm, cd).isNotBlank()
                        if (hasEvent || hasMemo) {
                            cell.addView(dotRow(hasEvent, hasMemo))
                        }
                    }
                    cell.background = InsetDrawable(
                        goldBorder(softGradient(12, p.dark1, p.dark2, null), 12, 2f, 2800L),
                        dp(3)
                    )
                } else if (tagText != null) {
                    cell.addView(cellTag(tagText, "#3B3A1C", "#FB8C00"))
                } else if (inMonth) {
                    val hasEvent = Scheduler.loadEvents(this, cy, cm, cd).isNotEmpty()
                    val hasMemo = Scheduler.getMemo(this, cy, cm, cd).isNotBlank()
                    if (hasEvent || hasMemo) {
                        cell.addView(dotRow(hasEvent, hasMemo))
                    }
                }

                if (inMonth) {
                    val wl = Weather.label(this, cy, cm, cd)
                    if (wl.isNotEmpty()) {
                        val wcolor = if (isToday) "#F7F1D2" else "#5A5C34"
                        cell.addView(cellText(wl, 9f, wcolor, false))
                    }
                }

                if (inMonth) {
                    val hasShop = ShopLinks.count(this, cy, cm, cd) > 0
                    val hasCapsule = (cy * 10000 + cm * 100 + cd) in capsuleKeys
                    if (hasShop || hasCapsule) {
                        val mark = TextView(this)
                        mark.text = (if (hasShop) "🛒" else "") + (if (hasCapsule) "💌" else "")
                        mark.textSize = 8f
                        mark.gravity = Gravity.CENTER
                        cell.addView(mark)
                    }
                }

                cell.setOnClickListener {
                    openNestedDay(cy, cm, cd, null, null)
                }

                cell.setOnLongClickListener {
                    ShopLinks.onChanged = { drawMonth() }
                    ShopLinks.show(this, cy, cm, cd)
                    true
                }

                weekRow.addView(cell, LinearLayout.LayoutParams(0, dp(74), 1f))
                day += 1
            }
            gridBox.addView(weekRow)
        }
        fillReport()
    }
}
