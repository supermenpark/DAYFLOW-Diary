
package com.dayflow.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

class MainActivity : Activity() {

    private var year = 0
    private var month = 0
    private lateinit var monthTitle: TextView
    private lateinit var todayBtn: TextView
    private lateinit var gridBox: LinearLayout
    private lateinit var pages: FrameLayout
    private lateinit var tabs: ArrayList<TextView>
    private lateinit var rail: LinearLayout
    private lateinit var openBtn: TextView
    private var ready = false
    private var cur = 0
    private var ringDialog: AlertDialog? = null

    private fun dp(v: Int): Int {
        return (v * resources.displayMetrics.density).toInt()
    }

    private fun heavyTypeface(bold: Boolean): Typeface {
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

    private fun label(s: String, size: Float, bold: Boolean): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.typeface = heavyTypeface(bold)
        return t
    }

    private fun cellText(s: String, size: Float, color: String, bold: Boolean): TextView {
        val t = label(s, size, bold)
        t.gravity = Gravity.CENTER
        t.setTextColor(Color.parseColor(color))
        return t
    }

    private fun wrap(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun round(color: String, r: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(Color.parseColor(color))
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    private fun softGradient(radiusDp: Int, top: String, bottom: String, edge: String? = null): GradientDrawable {
        val g = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor(top), Color.parseColor(bottom))
        )
        g.cornerRadius = dp(radiusDp).toFloat()
        if (edge != null) g.setStroke(dp(1), Color.parseColor(edge))
        return g
    }

    private fun engraved(tint: Int, radiusDp: Int = 14): Drawable {
        val top: String
        val bottom: String
        val edge: String
        when (tint) {
            0 -> { top = "#D3E2F8"; bottom = "#EAF2FD"; edge = "#B7CBEA" }
            1 -> { top = "#D8E6F7"; bottom = "#EEF5FC"; edge = "#BCD0E8" }
            2 -> { top = "#DCE3F3"; bottom = "#F0F3FB"; edge = "#C2CBE3" }
            3 -> { top = "#D5E4EE"; bottom = "#ECF4F8"; edge = "#B9CCDA" }
            else -> { top = "#DDE3EC"; bottom = "#F2F5F9"; edge = "#C5CED9" }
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
            intArrayOf(Color.argb(38, 70, 100, 150), Color.TRANSPARENT)
        )
        innerShadow.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)

        val layers = LayerDrawable(arrayOf<Drawable>(highlight, body, innerShadow))
        layers.setLayerInset(0, 0, dp(1), 0, 0)
        layers.setLayerInset(1, 0, 0, 0, dp(1))
        layers.setLayerInset(2, dp(1), dp(1), dp(1), 0)
        layers.setLayerHeight(2, dp(7))
        layers.setLayerGravity(2, Gravity.TOP)
        return layers
    }

    private fun styleButton(v: TextView, tint: Int, radiusDp: Int = 14) {
        v.background = engraved(tint, radiusDp)
        v.setTextColor(Color.parseColor("#1F3A68"))
        v.setShadowLayer(1f, 0f, 1f, Color.WHITE)
        v.isAllCaps = false
        v.elevation = 0f
        v.stateListAnimator = null
    }

    private fun resetToday() {
        val n = Calendar.getInstance()
        year = n.get(Calendar.YEAR)
        month = n.get(Calendar.MONTH) + 1
    }

    private fun goToday() {
        resetToday()
        drawMonth()
    }

    private fun daysInMonthOf(y: Int, m: Int): Int {
        val c = Calendar.getInstance()
        c.set(Calendar.YEAR, y)
        c.set(Calendar.MONTH, m - 1)
        c.set(Calendar.DAY_OF_MONTH, 1)
        return c.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    private fun showScrollDateDialog(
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
        yearPicker.value = initYear
        yearPicker.wrapSelectorWheel = false

        val monthPicker = NumberPicker(this)
        monthPicker.minValue = 1
        monthPicker.maxValue = 12
        monthPicker.value = initMonth
        monthPicker.wrapSelectorWheel = true

        val dayPicker = NumberPicker(this)
        dayPicker.minValue = 1
        dayPicker.maxValue = daysInMonthOf(initYear, initMonth)
        dayPicker.value = initDay.coerceIn(1, daysInMonthOf(initYear, initMonth))
        dayPicker.wrapSelectorWheel = true

        val syncDays = {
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

    private fun pickYearMonth() {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        row.setPadding(dp(16), dp(12), dp(16), dp(4))

        val yearPicker = NumberPicker(this)
        yearPicker.minValue = 1970
        yearPicker.maxValue = 2100
        yearPicker.value = year
        yearPicker.wrapSelectorWheel = false

        val monthPicker = NumberPicker(this)
        monthPicker.minValue = 1
        monthPicker.maxValue = 12
        monthPicker.value = month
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

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_BANNER && resultCode == RESULT_OK && data != null) {
            val u: Uri? = data.data
            if (u != null && BgImage.save(this, u)) {
                recreate()
            } else {
                Toast.makeText(this, "사진을 불러오지 못했어요", Toast.LENGTH_SHORT).show()
            }
        }
        if (requestCode == REQ_VOICE && resultCode == RESULT_OK && data != null) {
            val r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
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
        if (requestCode == REQ_RINGTONE && resultCode == RESULT_OK && data != null) {
            val u: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            AlarmRinger.setUri(this, u)
            show(4)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFICATION) {
            return
        }
        LocalMusic.onResult(requestCode, grantResults)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        val t = intent?.getIntExtra("tab", -1) ?: -1
        if (t in 0..4 && ready) show(t)
    }

    override fun onResume() {
        super.onResume()
        if (AlarmRinger.ringing) showRingingDialog()
        if (ready) {
            if (cur == 0) {
                show(0)
            }
            WidgetProvider.refresh(this)
            Weather.refresh(this) {
                runOnUiThread {
                    if (cur == 0 && !isFinishing) show(0)
                }
            }
        }
    }

    private fun showRingingDialog() {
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

    private fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "예: 1분 후 약속 알람 울려줘")
        try {
            startActivityForResult(i, REQ_VOICE)
        } catch (e: Exception) {
            Toast.makeText(this, "이 폰에서 음성 인식을 쓸 수 없어요", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pickRingtone() {
        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "알람음 선택")
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, AlarmRinger.uri(this))
        startActivityForResult(i, REQ_RINGTONE)
    }

    private fun banner(): View {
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
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(40), dp(20), 0)
        val t1 = label("DAYFLOW", 28f, true)
        t1.setTextColor(Color.WHITE)
        t1.setShadowLayer(6f, 0f, 2f, Color.parseColor("#66000000"))
        val t2 = label("오늘도, 더 나은 하루를 위해", 14f, false)
        t2.setTextColor(Color.WHITE)
        t2.setShadowLayer(6f, 0f, 2f, Color.parseColor("#66000000"))
        col.addView(t1)
        col.addView(t2)
        box.addView(col, FrameLayout.LayoutParams(-1, -2))
        return box
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = round("#FFFFFF", 18)
        c.elevation = dp(4).toFloat()
        c.setPadding(dp(16), dp(14), dp(16), dp(14))
        return c
    }

    private fun addCard(root: LinearLayout, v: View, bottom: Int) {
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(dp(12), 0, dp(12), dp(bottom))
        root.addView(v, lp)
    }

    private fun weatherIcon(text: String): String {
        return when {
            text.contains("눈") -> "❄️"
            text.contains("비") || text.contains("소나기") -> "🌧️"
            text.contains("안개") -> "🌫️"
            text.contains("흐림") -> "☁️"
            text.contains("구름") -> "⛅"
            else -> "☀️"
        }
    }

    private fun summaryCard(): View {
        val now = Calendar.getInstance()
        val y = now.get(Calendar.YEAR)
        val m = now.get(Calendar.MONTH) + 1
        val d = now.get(Calendar.DAY_OF_MONTH)
        val c = card()
        c.orientation = LinearLayout.HORIZONTAL
        c.gravity = Gravity.CENTER_VERTICAL

        val detail = Weather.detail(this, y, m, d)
        val w = label(weatherIcon(detail) + " 오늘 날씨\n" + detail, 14f, false)
        w.setTextColor(Color.parseColor("#333333"))
        c.addView(w, wrap())

        val f = LinearLayout(this)
        f.orientation = LinearLayout.VERTICAL
        f.gravity = Gravity.END
        val a = label(if (Fortune.label.isEmpty()) "오늘의 운세(재미용)" else Fortune.label, 13f, false)
        a.setTextColor(Color.parseColor("#666666"))
        val b = label(Fortune.score(y, m, d, 0).toString() + "점", 24f, true)
        b.setTextColor(Color.parseColor("#6A3DE8"))
        f.addView(a)
        f.addView(b)
        c.addView(f, LinearLayout.LayoutParams(-2, -2))
        return c
    }

    private fun fortuneCard(): View {
        val now = Calendar.getInstance()
        val y = now.get(Calendar.YEAR)
        val m = now.get(Calendar.MONTH) + 1
        val d = now.get(Calendar.DAY_OF_MONTH)
        val c = card()
        val h = label("🔮 오늘의 운세 한마디 (재미용)", 15f, true)
        h.setTextColor(Color.parseColor("#26364A"))
        c.addView(h)
        val b = label(Fortune.today(y, m, d), 14f, false)
        b.setTextColor(Color.parseColor("#333333"))
        b.setLineSpacing(0f, 1.25f)
        b.setPadding(0, dp(6), 0, 0)
        c.addView(b)
        if (Fortune.label.isEmpty()) {
            val t = label("MY 탭에서 생일을 넣으면 띠·별자리 운세로 바뀌어요", 12f, false)
            t.setTextColor(Color.parseColor("#8895A7"))
            t.setPadding(0, dp(6), 0, 0)
            c.addView(t)
        }
        return c
    }

    private fun briefCard(): View {
        val c = card()
        val h = label("📋 오늘의 브리핑", 15f, true)
        h.setTextColor(Color.parseColor("#26364A"))
        c.addView(h)
        var text = Extra.brief(this)
        val tl = Terms.line()
        if (tl != null) text = text + "\n" + tl
        val b = label(text, 14f, false)
        b.setTextColor(Color.parseColor("#333333"))
        b.setLineSpacing(0f, 1.2f)
        b.setPadding(0, dp(6), 0, 0)
        c.addView(b)
        return c
    }

    private fun buildHome(): View {
        val sv = ScrollView(this)
        sv.setBackgroundColor(Color.TRANSPARENT)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(0, 0, 0, dp(48))
        sv.addView(root)

        root.addView(banner(), LinearLayout.LayoutParams(-1, dp(170)))

        val cal = LinearLayout(this)
        cal.orientation = LinearLayout.VERTICAL
        cal.background = softGradient(22, "#FFFFFF", "#F3F0E9", "#E6DECC")
        cal.elevation = dp(4).toFloat()
        cal.setPadding(dp(6), dp(10), dp(6), dp(10))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val prev = label("‹", 28f, true)
        prev.gravity = Gravity.CENTER
        prev.setPadding(dp(14), 0, dp(14), 0)
        head.addView(prev)
        monthTitle = label("", 20f, true)
        monthTitle.gravity = Gravity.CENTER
        monthTitle.setTextColor(Color.parseColor("#1F3A68"))
        monthTitle.setOnClickListener { pickYearMonth() }
        head.addView(monthTitle, wrap())

        todayBtn = label("오늘", 12f, true)
        todayBtn.gravity = Gravity.CENTER
        styleButton(todayBtn, 0, 12)
        todayBtn.setPadding(dp(12), dp(5), dp(12), dp(5))
        todayBtn.setOnClickListener { goToday() }
        val tlp = LinearLayout.LayoutParams(-2, -2)
        tlp.setMargins(0, 0, dp(2), 0)
        head.addView(todayBtn, tlp)

        val next = label("›", 28f, true)
        next.gravity = Gravity.CENTER
        next.setPadding(dp(14), 0, dp(14), 0)
        head.addView(next)
        cal.addView(head)

        val week = LinearLayout(this)
        week.orientation = LinearLayout.HORIZONTAL
        val names = arrayOf("일", "월", "화", "수", "목", "금", "토")
        for (i in 0..6) {
            var color = "#444444"
            if (i == 0) color = "#E53935"
            if (i == 6) color = "#1976D2"
            val w = cellText(names[i], 13f, color, true)
            w.setPadding(0, dp(10), 0, dp(10))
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
        lp.setMargins(dp(8), dp(-24), dp(8), dp(12))
        root.addView(cal, lp)

        addCard(root, summaryCard(), 12)
        addCard(root, fortuneCard(), 12)
        addCard(root, briefCard(), 20)

        drawMonth()
        return sv
    }

    private fun addDday() {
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
                        show(4)
                    } else {
                        Toast.makeText(this, "D-day 이름을 입력해 주세요", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("취소", null)
                .show()
        }
    }

    private fun group(root: LinearLayout, title: String): LinearLayout {
        val t = label(title, 12f, true)
        t.setTextColor(Color.parseColor("#8895A7"))
        val tlp = LinearLayout.LayoutParams(-1, -2)
        tlp.setMargins(dp(6), dp(20), 0, dp(6))
        root.addView(t, tlp)
        val c = card()
        c.setPadding(dp(4), dp(2), dp(4), dp(2))
        root.addView(c, LinearLayout.LayoutParams(-1, -2))
        return c
    }

    private fun row(card: LinearLayout, icon: String, title: String, value: String, last: Boolean, action: () -> Unit) {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(12), dp(15), dp(12), dp(15))
        val i = label(icon, 16f, false)
        i.setPadding(0, 0, dp(12), 0)
        r.addView(i)
        val t = label(title, 14.5f, true)
        t.setTextColor(Color.parseColor("#26364A"))
        r.addView(t, wrap())
        if (value.isNotEmpty()) {
            val v = label(value, 12.5f, false)
            v.setTextColor(Color.parseColor("#8895A7"))
            v.setPadding(dp(8), 0, dp(6), 0)
            r.addView(v)
        }
        val a = label("›", 18f, true)
        a.setTextColor(Color.parseColor("#B3BECC"))
        r.addView(a)
        r.setOnClickListener { action() }
        card.addView(r, LinearLayout.LayoutParams(-1, -2))
        if (!last) {
            val line = View(this)
            line.setBackgroundColor(Color.parseColor("#EDF1F6"))
            val llp = LinearLayout.LayoutParams(-1, dp(1))
            llp.setMargins(dp(12), 0, dp(12), 0)
            card.addView(line, llp)
        }
    }

    private fun buildMy(): View {
        val sv = ScrollView(this)
        sv.setBackgroundColor(Color.TRANSPARENT)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(40), dp(16), dp(30))
        sv.addView(root)
        root.addView(label("MY", 26f, true))

        val g1 = group(root, "알림 · 일정")
        row(g1, "🎤", "말로 일정 추가", "알람 포함", false) { startVoice() }
        row(g1, "🔔", "알람음", AlarmRinger.name(this), false) { pickRingtone() }
        row(g1, "📳", "진동", if (AlarmRinger.vibrate(this)) "켜짐" else "꺼짐", false) {
            AlarmRinger.setVibrate(this, !AlarmRinger.vibrate(this))
            show(4)
        }
        row(g1, "⏰", "알람 테스트", "10초 뒤 울림", false) {
            AlarmScheduler.set(this, 1, System.currentTimeMillis() + 10_000L, "알람 테스트")
            Toast.makeText(this, "10초 뒤에 알람이 울려요", Toast.LENGTH_SHORT).show()
        }
        row(g1, "🔕", "울리는 알람 끄기", "", true) {
            AlarmRinger.stopAll(this)
            Toast.makeText(this, "알람을 껐어요", Toast.LENGTH_SHORT).show()
        }

        val g2 = group(root, "내 정보")
        val hasBirth = Fortune.label.isNotEmpty()
        row(g2, "🎂", "생일", if (hasBirth) Fortune.label else "미등록", false) { pickBirth() }
        row(g2, "📍", "날씨 지역", Weather.names[Weather.city(this)], !hasBirth) {
            AlertDialog.Builder(this)
                .setTitle("날씨 지역 선택")
                .setItems(Weather.names) { _, which ->
                    Weather.setCity(this, which)
                    Weather.refresh(this) {
                        runOnUiThread { if (cur == 0 && !isFinishing) show(0) }
                    }
                    show(4)
                }
                .show()
        }
        if (hasBirth) {
            row(g2, "✕", "생일 지우기", "", true) {
                Fortune.clearBirth(this)
                WidgetProvider.refresh(this)
                show(4)
            }
        }

        val g3 = group(root, "D-day")
        val nx = Extra.ddayNext(this)
        row(g3, "📌", "D-day 등록", nx ?: "", false) { addDday() }
        row(g3, "🗑", "D-day 모두 지우기", "", true) { clearAllDdays() }

        val g4 = group(root, "데이터 · 화면")
        row(g4, "💾", "백업 내보내기", "", false) { Backup.export(this) }
        row(g4, "📥", "백업 불러오기", "", false) { Backup.import(this) { show(4) } }
        row(g4, "🖼", "홈 배너 사진", "", false) {
            val i = Intent(Intent.ACTION_GET_CONTENT)
            i.type = "image/*"
            startActivityForResult(i, REQ_PICK_BANNER)
        }
        row(g4, "↺", "배너 기본값으로", "매일 랜덤", true) {
            BgImage.clear(this)
            show(4)
        }

        val note = label("운세 점수는 재미로 보는 샘플이에요.\n홈 위젯: 바탕화면 길게 누르기 → 위젯 → DAYFLOW", 12f, false)
        note.setTextColor(Color.parseColor("#8895A7"))
        note.setPadding(dp(6), dp(20), 0, 0)
        root.addView(note)
        return sv
    }

    private fun show(i: Int) {
        cur = i
        pages.removeAllViews()
        val v: View = when (i) {
            0 -> buildHome()
            1 -> MemoView.build(this)
            2 -> MusicView.build(this)
            3 -> DiaryView.build(this)
            else -> buildMy()
        }
        pages.addView(v, FrameLayout.LayoutParams(-1, -1))
        for (j in 0..4) {
            if (j == i) {
                tabs[j].setTextColor(Color.parseColor("#1F3A68"))
                tabs[j].background = engraved(0, 16)
            } else {
                tabs[j].setTextColor(Color.parseColor("#6B7A90"))
                tabs[j].background = null
            }
        }
    }

    private fun setRail(open: Boolean) {
        getSharedPreferences("dayflow_ui", MODE_PRIVATE).edit().putBoolean("rail", open).apply()
        rail.visibility = if (open) View.VISIBLE else View.GONE
        openBtn.visibility = if (open) View.GONE else View.VISIBLE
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

        Fortune.load(this)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATION)
        }

        resetToday()

        pages = FrameLayout(this)

        rail = LinearLayout(this)
        rail.orientation = LinearLayout.VERTICAL
        rail.gravity = Gravity.CENTER_HORIZONTAL
        rail.background = softGradient(26, "#FFFFFF", "#E9E4D8", "#DCD2BC")
        rail.elevation = dp(10).toFloat()
        rail.setPadding(dp(4), dp(10), dp(4), dp(10))

        val fold = label("«", 18f, true)
        fold.gravity = Gravity.CENTER
        fold.setTextColor(Color.parseColor("#6B7A90"))
        fold.setPadding(0, dp(4), 0, dp(8))
        fold.setOnClickListener { setRail(false) }
        rail.addView(fold, LinearLayout.LayoutParams(dp(54), -2))

        val tabNames = arrayOf("🏠\n홈", "📝\n메모", "🎵\n음악", "📖\n일기", "👤\nMY")
        tabs = ArrayList()
        for (i in 0..4) {
            val t = label(tabNames[i], 11f, true)
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(10), 0, dp(10))
            val tl = LinearLayout.LayoutParams(dp(54), -2)
            tl.setMargins(0, dp(3), 0, dp(3))
            rail.addView(t, tl)
            tabs.add(t)
            t.setOnClickListener {
                if (i == 0) resetToday()
                show(i)
            }
        }

        openBtn = label("»", 20f, true)
        openBtn.gravity = Gravity.CENTER
        openBtn.setTextColor(Color.parseColor("#1F3A68"))
        openBtn.background = engraved(0, 14)
        openBtn.elevation = dp(6).toFloat()
        openBtn.setOnClickListener { setRail(true) }

        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.HORIZONTAL
        outer.background = softGradient(0, "#F6F3EC", "#E3E7EE")
        val rlp = LinearLayout.LayoutParams(-2, -2)
        rlp.gravity = Gravity.CENTER_VERTICAL
        rlp.setMargins(dp(6), dp(30), 0, dp(10))
        outer.addView(rail, rlp)
        val olp = LinearLayout.LayoutParams(dp(28), dp(56))
        olp.gravity = Gravity.CENTER_VERTICAL
        olp.setMargins(dp(4), 0, 0, 0)
        outer.addView(openBtn, olp)
        outer.addView(pages, LinearLayout.LayoutParams(0, -1, 1f))
        setContentView(outer)

        setRail(getSharedPreferences("dayflow_ui", MODE_PRIVATE).getBoolean("rail", true))

        ready = true
        show(0)
        WidgetProvider.refresh(this)
        Weather.refresh(this) {
            runOnUiThread {
                if (cur == 0 && !isFinishing) show(0)
            }
        }
    }

    private fun drawMonth() {
        if (!::gridBox.isInitialized || !::monthTitle.isInitialized) return
        monthTitle.text = year.toString() + "년 " + month + "월"
        gridBox.removeAllViews()

        val first = Calendar.getInstance()
        first.set(year, month - 1, 1, 12, 0, 0)
        val startOffset = first.get(Calendar.DAY_OF_WEEK) - 1
        val daysInMonth = first.getActualMaximum(Calendar.DAY_OF_MONTH)

        val today = Calendar.getInstance()
        val ty = today.get(Calendar.YEAR)
        val tm = today.get(Calendar.MONTH) + 1
        val td = today.get(Calendar.DAY_OF_MONTH)

        todayBtn.visibility = if (year == ty && month == tm) View.INVISIBLE else View.VISIBLE

        var day = 1 - startOffset
        while (day <= daysInMonth) {
            val weekRow = LinearLayout(this)
            weekRow.orientation = LinearLayout.HORIZONTAL
            for (col in 0..6) {
                val cell = LinearLayout(this)
                cell.orientation = LinearLayout.VERTICAL
                cell.gravity = Gravity.CENTER_HORIZONTAL
                cell.setPadding(0, dp(6), 0, dp(6))
                if (day in 1..daysInMonth) {
                    val d = day
                    val holiday = CalData.holidayOf(year, month, d)
                    val isToday = year == ty && month == tm && d == td
                    var color = "#222222"
                    if (col == 0 || holiday != null) color = "#E53935"
                    else if (col == 6) color = "#1976D2"
                    if (isToday) color = "#1F3A68"

                    val hasEvent = Scheduler.loadEvents(this, year, month, d).isNotEmpty()
                    val dot = if (hasEvent) "●" else " "
                    val pin = if (Extra.ddayGet(this, year, month, d) != null) "📌" else ""
                    val wcolor = if (isToday) "#1F3A68" else "#1976D2"
                    val scolor = if (isToday) "#1F3A68" else "#7A5AE0"

                    cell.addView(cellText(d.toString() + " " + dot + pin, 14f, color, true))

                    var wtxt = Weather.label(this, year, month, d)
                    if (wtxt.isEmpty()) wtxt = " "
                    cell.addView(cellText(wtxt, 9f, wcolor, false))

                    cell.addView(cellText(Fortune.score(year, month, d, 0).toString() + "점", 9f, scolor, false))

                    if (isToday) cell.background = engraved(0, 12)
                    cell.setOnClickListener {
                        val i = Intent(this, DayActivity::class.java)
                        i.putExtra("y", year)
                        i.putExtra("m", month)
                        i.putExtra("d", d)
                        startActivity(i)
                    }
                }
                weekRow.addView(cell, wrap())
                day += 1
            }
            gridBox.addView(weekRow)
        }
    }

    // 클래스 내부로 이동한 D-day 전체 삭제 함수
    private fun clearAllDdays() {
        getSharedPreferences("dayflow_dday", Context.MODE_PRIVATE).edit().clear().apply()
        WidgetProvider.refresh(this)
        show(4)
    }

    // 클래스 내부로 이동한 생일 선택 함수
    private fun pickBirth() {
        showScrollDateDialog("생일 선택 (위아래로 스크롤)", 1990, 1, 1) { yy, mm, dd ->
            Fortune.setBirth(this, yy, mm, dd)
            WidgetProvider.refresh(this)
            show(4)
        }
    }

    companion object {
        private const val REQ_NOTIFICATION = 1
        private const val REQ_PICK_BANNER = 77
        private const val REQ_VOICE = 55
        private const val REQ_RINGTONE = 88
    }
}

