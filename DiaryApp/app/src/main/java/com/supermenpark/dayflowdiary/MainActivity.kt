package com.supermenpark.dayflowdiary

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : FragmentActivity() {

    private lateinit var titleInput: EditText
    private lateinit var contentInput: EditText
    private lateinit var listContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F7F5EF"))
            setPadding(48, 80, 48, 80)
        }

        val header = TextView(this).apply {
            text = "DAYFLOW Diary"
            textSize = 24f
            setTextColor(Color.parseColor("#1F3A68"))
            setPadding(0, 0, 0, 24)
        }
        root.addView(header)

        titleInput = EditText(this).apply {
            hint = "오늘의 제목"
            setBackgroundColor(Color.WHITE)
            setPadding(32, 24, 32, 24)
        }
        root.addView(
            titleInput,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 16
            }
        )

        contentInput = EditText(this).apply {
            hint = "오늘 있었던 일을 적어보세요..."
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
            setBackgroundColor(Color.WHITE)
            setPadding(32, 24, 32, 24)
        }
        root.addView(
            contentInput,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 20
            }
        )

        val saveBtn = Button(this).apply {
            text = "일기 저장"
            isAllCaps = false
            setOnClickListener { saveEntry() }
        }
        root.addView(
            saveBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 36
            }
        )

        val listTitle = TextView(this).apply {
            text = "저장된 일기"
            textSize = 18f
            setTextColor(Color.parseColor("#26364A"))
            setPadding(0, 0, 0, 16)
        }
        root.addView(listTitle)

        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(listContainer)

        val scrollView = ScrollView(this).apply {
            addView(root)
        }
        setContentView(scrollView)

        renderEntries()
    }

    private fun saveEntry() {
        val title = titleInput.text.toString().trim()
        val content = contentInput.text.toString().trim()
        if (title.isEmpty() && content.isEmpty()) {
            Toast.makeText(this, "제목이나 내용을 입력해 주세요.", Toast.LENGTH_SHORT).show()
            return
        }

        val nowText = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val entry = JSONObject().apply {
            put("date", nowText)
            put("title", if (title.isEmpty()) "제목 없음" else title)
            put("content", content)
        }

        val entries = loadEntries()
        val updated = JSONArray().apply {
            put(entry)
            for (i in 0 until entries.length()) {
                put(entries.getJSONObject(i))
            }
        }

        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, updated.toString())
            .apply()

        titleInput.text.clear()
        contentInput.text.clear()
        renderEntries()
        Toast.makeText(this, "일기가 저장되었습니다.", Toast.LENGTH_SHORT).show()
    }

    private fun loadEntries(): JSONArray {
        val raw = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun renderEntries() {
        listContainer.removeAllViews()
        val entries = loadEntries()
        if (entries.length() == 0) {
            val emptyView = TextView(this).apply {
                text = "아직 작성된 일기가 없습니다."
                textSize = 14f
                setTextColor(Color.parseColor("#7A8899"))
                setPadding(16, 16, 16, 16)
            }
            listContainer.addView(emptyView)
            return
        }

        for (i in 0 until entries.length()) {
            val item = entries.getJSONObject(i)
            val date = item.optString("date", "")
            val title = item.optString("title", "")
            val content = item.optString("content", "")

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.WHITE)
                setPadding(32, 24, 32, 24)
            }

            val metaView = TextView(this).apply {
                text = "$date  ·  $title"
                textSize = 15f
                setTextColor(Color.parseColor("#1F3A68"))
            }
            val bodyView = TextView(this).apply {
                text = content
                textSize = 14f
                setTextColor(Color.parseColor("#333333"))
                setPadding(0, 8, 0, 0)
            }

            card.addView(metaView)
            card.addView(bodyView)

            listContainer.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = 16
                }
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "dayflow_diary_prefs"
        private const val KEY_ENTRIES = "diary_entries_json"
    }
}
