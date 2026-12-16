package com.dayflow.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale

// 날짜별 쇼핑 링크 저장 / 열기
object ShopLinks {
    private const val PREF = "dayflow_shop"

    // 저장·삭제할 때마다 호출돼요 (달력 칸 표시를 새로 그리는 데 씀)
    var onChanged: (() -> Unit)? = null

    class Item(val name: String, val url: String, val price: Long)

    private fun key(y: Int, m: Int, d: Int) = "$y-$m-$d"

    fun load(c: Context, y: Int, m: Int, d: Int): MutableList<Item> {
        val out = mutableListOf<Item>()
        val raw = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(key(y, m, d), null) ?: return out
        try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Item(o.optString("name"), o.optString("url"), o.optLong("price", 0L)))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun save(c: Context, y: Int, m: Int, d: Int, list: List<Item>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("name", it.name).put("url", it.url).put("price", it.price))
        }
        val e = c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
        if (list.isEmpty()) e.remove(key(y, m, d)) else e.putString(key(y, m, d), a.toString())
        e.apply()
        onChanged?.invoke()
    }

    fun count(c: Context, y: Int, m: Int, d: Int): Int = load(c, y, m, d).size

    private fun money(v: Long): String =
        if (v > 0) NumberFormat.getInstance(Locale.KOREA).format(v) + "원" else ""

    private fun searchUrl(coupang: Boolean, word: String): String {
        val q = URLEncoder.encode(word, "UTF-8")
        return if (coupang) {
            "https://www.coupang.com/np/search?q=$q"
        } else {
            "https://search.shopping.naver.com/search/all?query=$q"
        }
    }

    // 링크를 열면 설치된 쇼핑앱이 있으면 앱으로, 없으면 브라우저로 열림
    fun openUrl(a: Activity, url: String) {
        try {
            val u = if (url.startsWith("http")) url else "https://$url"
            a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
        } catch (_: Exception) {
            Toast.makeText(a, "링크를 열 수 없어요", Toast.LENGTH_SHORT).show()
        }
    }

    fun show(a: Activity, y: Int, m: Int, d: Int) {
        val list = load(a, y, m, d)
        val rows = mutableListOf<CharSequence>()
        rows.add("➕ 품목 추가")
        rows.add("🔍 쿠팡에서 찾기")
        rows.add("🔍 네이버쇼핑에서 찾기")
        list.forEach {
            rows.add(it.name + (if (it.price > 0) "  ·  " + money(it.price) else ""))
        }
        AlertDialog.Builder(a)
            .setTitle("🛒 ${m}월 ${d}일 쇼핑")
            .setItems(rows.toTypedArray()) { _, which ->
                when (which) {
                    0 -> addDialog(a, y, m, d)
                    1 -> searchDialog(a, y, m, d, true)
                    2 -> searchDialog(a, y, m, d, false)
                    else -> itemDialog(a, y, m, d, which - 3)
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun field(a: Activity, hint: String, number: Boolean): EditText {
        val e = EditText(a)
        e.hint = hint
        e.setSingleLine(true)
        if (number) e.inputType = InputType.TYPE_CLASS_NUMBER
        return e
    }

    private fun addDialog(a: Activity, y: Int, m: Int, d: Int) {
        val box = LinearLayout(a)
        box.orientation = LinearLayout.VERTICAL
        val pad = (20 * a.resources.displayMetrics.density).toInt()
        box.setPadding(pad, pad / 2, pad, 0)
        val name = field(a, "품목 이름 (예: 물티슈)", false)
        val url = field(a, "상품 링크 (비우면 네이버쇼핑 검색)", false)
        val price = field(a, "목표 금액 (원, 선택)", true)
        box.addView(name)
        box.addView(url)
        box.addView(price)

        AlertDialog.Builder(a)
            .setTitle("품목 추가")
            .setView(box)
            .setPositiveButton("저장") { _, _ ->
                val n = name.text.toString().trim()
                if (n.isEmpty()) {
                    Toast.makeText(a, "품목 이름을 입력해 주세요", Toast.LENGTH_SHORT).show()
                } else {
                    var u = url.text.toString().trim()
                    if (u.isEmpty()) u = searchUrl(false, n)
                    val p = price.text.toString().trim().toLongOrNull() ?: 0L
                    val list = load(a, y, m, d)
                    list.add(Item(n, u, p))
                    save(a, y, m, d, list)
                    Toast.makeText(a, "저장했어요", Toast.LENGTH_SHORT).show()
                    show(a, y, m, d)
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun searchDialog(a: Activity, y: Int, m: Int, d: Int, coupang: Boolean) {
        val word = field(a, "찾을 품목", false)
        val box = LinearLayout(a)
        val pad = (20 * a.resources.displayMetrics.density).toInt()
        box.setPadding(pad, pad / 2, pad, 0)
        box.addView(word, LinearLayout.LayoutParams(-1, -2))
        AlertDialog.Builder(a)
            .setTitle(if (coupang) "쿠팡에서 찾기" else "네이버쇼핑에서 찾기")
            .setView(box)
            .setPositiveButton("열기") { _, _ ->
                val w = word.text.toString().trim()
                if (w.isNotEmpty()) openUrl(a, searchUrl(coupang, w))
            }
            .setNegativeButton("취소") { _, _ -> show(a, y, m, d) }
            .show()
    }

    private fun itemDialog(a: Activity, y: Int, m: Int, d: Int, index: Int) {
        val list = load(a, y, m, d)
        if (index !in list.indices) return
        val item = list[index]
        AlertDialog.Builder(a)
            .setTitle(item.name)
            .setItems(arrayOf<CharSequence>("앱·웹으로 열기", "삭제하기")) { _, which ->
                if (which == 0) {
                    openUrl(a, item.url)
                } else {
                    list.removeAt(index)
                    save(a, y, m, d, list)
                    Toast.makeText(a, "삭제했어요", Toast.LENGTH_SHORT).show()
                    show(a, y, m, d)
                }
            }
            .setNegativeButton("닫기") { _, _ -> show(a, y, m, d) }
            .show()
    }
}