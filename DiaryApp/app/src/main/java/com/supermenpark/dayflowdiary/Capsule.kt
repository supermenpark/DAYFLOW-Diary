package com.supermenpark.dayflowdiary

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

// 미래의 나에게 쓰는 글: 정한 날짜가 되면 열려요
object Capsule {
    private const val PREF = "dayflow_capsule"
    private var dialog: AlertDialog? = null

    class Item(
        val id: Long,
        val y: Int,
        val m: Int,
        val d: Int,
        val text: String,
        val written: String,
        var opened: Boolean
    ) {
        val key: Int get() = y * 10000 + m * 100 + d
        val dateLabel: String get() = "${y}년 ${m}월 ${d}일"
    }

    private fun todayKey(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.YEAR) * 10000 +
            (c.get(Calendar.MONTH) + 1) * 100 +
            c.get(Calendar.DAY_OF_MONTH)
    }

    private fun todayLabel(): String {
        val c = Calendar.getInstance()
        return "${c.get(Calendar.YEAR)}년 ${c.get(Calendar.MONTH) + 1}월 ${c.get(Calendar.DAY_OF_MONTH)}일"
    }

    fun loadAll(c: Context): MutableList<Item> {
        val out = mutableListOf<Item>()
        val raw = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString("list", null) ?: return out
        try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(
                    Item(
                        o.optLong("id"),
                        o.optInt("y"), o.optInt("m"), o.optInt("d"),
                        o.optString("text"),
                        o.optString("written"),
                        o.optBoolean("opened", false)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun saveAll(c: Context, list: List<Item>) {
        val a = JSONArray()
        list.forEach {
            a.put(
                JSONObject()
                    .put("id", it.id)
                    .put("y", it.y).put("m", it.m).put("d", it.d)
                    .put("text", it.text)
                    .put("written", it.written)
                    .put("opened", it.opened)
            )
        }
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString("list", a.toString()).apply()
    }

    // 달력 칸 표시용: 캡슐이 있는 날짜들 (y*10000+m*100+d)
    fun dateKeys(c: Context): Set<Int> = loadAll(c).map { it.key }.toSet()

    fun due(c: Context): List<Item> =
        loadAll(c).filter { !it.opened && it.key <= todayKey() }

    private fun markOpened(c: Context, id: Long) {
        val list = loadAll(c)
        list.forEach { if (it.id == id) it.opened = true }
        saveAll(c, list)
    }

    // 새 캡슐 쓰기: 날짜 고르기 -> 글 쓰기
    fun write(a: MainActivity, onDone: () -> Unit) {
        val n = Calendar.getInstance()
        n.add(Calendar.YEAR, 1)
        a.showScrollDateDialog(
            title = "열어볼 날짜 선택",
            initYear = n.get(Calendar.YEAR),
            initMonth = n.get(Calendar.MONTH) + 1,
            initDay = n.get(Calendar.DAY_OF_MONTH),
            onPicked = { yy, mm, dd ->
                if (yy * 10000 + mm * 100 + dd <= todayKey()) {
                    Toast.makeText(a, "내일 이후 날짜를 골라 주세요", Toast.LENGTH_SHORT).show()
                    return@showScrollDateDialog
                }
                val input = EditText(a)
                input.hint = "미래의 나에게 하고 싶은 말"
                input.minLines = 5
                input.gravity = Gravity.TOP or Gravity.START
                input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                val box = FrameLayout(a)
                box.setPadding(a.dp(20), a.dp(8), a.dp(20), 0)
                box.addView(input, FrameLayout.LayoutParams(-1, -2))

                AlertDialog.Builder(a)
                    .setTitle("${yy}년 ${mm}월 ${dd}일의 나에게")
                    .setView(box)
                    .setPositiveButton("봉인하기") { _, _ ->
                        val t = input.text.toString().trim()
                        if (t.isEmpty()) {
                            Toast.makeText(a, "내용을 입력해 주세요", Toast.LENGTH_SHORT).show()
                        } else {
                            val list = loadAll(a)
                            list.add(Item(System.currentTimeMillis(), yy, mm, dd, t, todayLabel(), false))
                            saveAll(a, list)
                            Toast.makeText(a, "봉인했어요 💌 ${yy}년 ${mm}월 ${dd}일에 열려요", Toast.LENGTH_LONG).show()
                            onDone()
                        }
                    }
                    .setNegativeButton("취소", null)
                    .show()
            }
        )
    }

    // 도착한 캡슐을 하나씩 보여줌 (앱을 열 때 호출)
    fun showDue(a: MainActivity) {
        if (dialog?.isShowing == true) return
        val item = due(a).firstOrNull() ?: return
        dialog = AlertDialog.Builder(a)
            .setTitle("💌 타임캡슐이 도착했어요")
            .setMessage("${item.written}의 내가 ${item.dateLabel}에 열어 보라고 남겼어요.\n\n${item.text}")
            .setCancelable(false)
            .setPositiveButton("확인") { _, _ ->
                markOpened(a, item.id)
                dialog = null
                showDue(a)
            }
            .show()
    }

    // 목록
    fun list(a: MainActivity) {
        val all = loadAll(a).sortedBy { it.key }
        val rows = mutableListOf<CharSequence>("➕ 새 타임캡슐 쓰기")
        all.forEach {
            rows.add(
                when {
                    it.opened -> "📖 ${it.dateLabel} (열어 봄)"
                    it.key <= todayKey() -> "💌 ${it.dateLabel} (도착)"
                    else -> "🔒 ${it.dateLabel} (열림 예정)"
                }
            )
        }
        AlertDialog.Builder(a)
            .setTitle("💌 타임캡슐")
            .setItems(rows.toTypedArray()) { _, which ->
                if (which == 0) write(a) { list(a) } else detail(a, all[which - 1])
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun detail(a: MainActivity, item: Item) {
        val locked = !item.opened && item.key > todayKey()
        val message = if (locked) {
            "${item.dateLabel}이 되면 열려요.\n그 전에는 내용을 볼 수 없어요."
        } else {
            "${item.written}에 쓴 글\n\n${item.text}"
        }
        if (!locked && !item.opened) markOpened(a, item.id)

        AlertDialog.Builder(a)
            .setTitle(if (locked) "🔒 ${item.dateLabel}" else "📖 ${item.dateLabel}")
            .setMessage(message)
            .setPositiveButton("닫기") { _, _ -> list(a) }
            .setNeutralButton("삭제하기") { _, _ ->
                AlertDialog.Builder(a)
                    .setMessage("이 타임캡슐을 삭제할까요? 되돌릴 수 없어요.")
                    .setPositiveButton("삭제") { _, _ ->
                        saveAll(a, loadAll(a).filter { it.id != item.id })
                        Toast.makeText(a, "삭제했어요", Toast.LENGTH_SHORT).show()
                        list(a)
                    }
                    .setNegativeButton("취소") { _, _ -> list(a) }
                    .show()
            }
            .show()
    }
}

