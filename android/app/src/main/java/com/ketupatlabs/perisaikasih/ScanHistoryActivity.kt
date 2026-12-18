package com.ketupatlabs.perisaikasih

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ketupatlabs.perisaikasih.databinding.ActivityScanHistoryBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Every saved scan plus a summary of scams collected over time, by day, app and type. */
class ScanHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityScanHistoryBinding
    private lateinit var prefs: PrefsManager
    private val isEn get() = prefs.language == PrefsManager.LANG_EN
    private val density get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        binding = ActivityScanHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        UiUtils.applyEdgeToEdgePadding(binding.headerHistory, binding.scrollHistory, binding.rootHistory)
        binding.btnHistoryBack.setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val history = prefs.getScanHistory()
        binding.tvHistoryTitle.text = if (isEn) "Scan History" else "Sejarah Semakan"
        binding.tvHistoryListTitle.text = if (isEn) "All scans (${history.size})" else "Semua semakan (${history.size})"
        renderSummary(history)
        renderList(history)
    }

    private fun renderSummary(history: List<ScanRecord>) {
        val box = binding.llHistorySummary
        box.removeAllViews()

        val threats = history.count { it.isThreat }
        box.addView(label(if (isEn) "Scams collected" else "Penipuan dikumpul", 15f, R.color.pk_text_secondary, bold = true))
        box.addView(label("$threats", 40f, R.color.pk_red_bg, bold = true))
        box.addView(
            label(
                if (isEn) {
                    "Today: ${ScanStats.threatsToday(history)} · Last 7 days: ${ScanStats.threatsLast7Days(history)} · Safe: ${history.count { it.riskLevel == "GREEN" }}"
                } else {
                    "Hari ini: ${ScanStats.threatsToday(history)} · 7 hari: ${ScanStats.threatsLast7Days(history)} · Selamat: ${history.count { it.riskLevel == "GREEN" }}"
                },
                14f, R.color.pk_text_muted
            )
        )

        // Mini bar chart: scams per day for the last 7 days
        box.addView(sectionTitle(if (isEn) "Last 7 days" else "7 hari lepas"))
        box.addView(buildBarChart(ScanStats.dailyThreats(history)))

        val bySource = ScanStats.threatsBySource(history)
        if (bySource.isNotEmpty()) {
            box.addView(sectionTitle(if (isEn) "By app" else "Mengikut aplikasi"))
            bySource.take(5).forEach { (name, count) -> box.addView(countRow(name, count, threats)) }
        }
        val byCategory = ScanStats.threatsByCategory(history)
        if (byCategory.isNotEmpty()) {
            box.addView(sectionTitle(if (isEn) "By scam type" else "Mengikut jenis penipuan"))
            byCategory.take(5).forEach { (name, count) -> box.addView(countRow(name, count, threats)) }
        }
    }

    private fun buildBarChart(days: List<Pair<Long, Int>>): View {
        val max = (days.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
        val dayFmt = SimpleDateFormat("EEE", if (isEn) Locale.ENGLISH else Locale("ms", "MY"))
        val chartHeight = dp(80)
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            days.forEach { (dayStart, count) ->
                addView(LinearLayout(this@ScanHistoryActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    addView(label(if (count > 0) "$count" else "", 12f, R.color.pk_text_secondary, bold = true).apply {
                        gravity = Gravity.CENTER
                    })
                    addView(View(this@ScanHistoryActivity).apply {
                        val h = if (count == 0) dp(3) else (chartHeight * count / max).coerceAtLeast(dp(6))
                        layoutParams = LinearLayout.LayoutParams(dp(22), h).apply { topMargin = dp(2) }
                        background = GradientDrawable().apply {
                            cornerRadius = dp(4).toFloat()
                            setColor(ContextCompat.getColor(context, if (count > 0) R.color.pk_red_bg else R.color.pk_border))
                        }
                    })
                    addView(label(dayFmt.format(Date(dayStart)), 12f, R.color.pk_text_muted).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(4), 0, 0)
                    })
                })
            }
        }
    }

    private fun renderList(history: List<ScanRecord>) {
        val list = binding.llHistoryList
        list.removeAllViews()
        if (history.isEmpty()) {
            list.addView(label(
                if (isEn) {
                    "No scans yet. In Messages, Gmail or Phone, select or share a message and choose \"Scan message\"."
                } else {
                    "Belum ada semakan. Dalam Messages, Gmail atau Phone, pilih atau kongsi mesej dan pilih \"Scan message\"."
                },
                15f, R.color.pk_text_muted
            ).apply {
                setBackgroundResource(R.drawable.bg_status_pill)
                setPadding(dp(16), dp(14), dp(16), dp(14))
            })
            return
        }
        val timeFmt = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH)
        history.forEach { record -> list.addView(buildRecordCard(record, timeFmt)) }
    }

    private fun buildRecordCard(record: ScanRecord, timeFmt: SimpleDateFormat): View {
        val (badge, colorRes, bgRes) = when (record.riskLevel) {
            "RED" -> Triple(if (isEn) "SCAM" else "PENIPUAN", R.color.pk_red_bg, R.color.pk_red_light)
            "GREEN" -> Triple(if (isEn) "SAFE" else "SELAMAT", R.color.pk_emerald_primary, R.color.pk_emerald_light)
            else -> Triple(if (isEn) "CAUTION" else "AWAS", R.color.pk_amber_bg, R.color.pk_amber_light)
        }
        val color = ContextCompat.getColor(this, colorRes)

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(10) }
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(ContextCompat.getColor(context, R.color.pk_card_bg))
                setStroke(dp(1), ContextCompat.getColor(context, R.color.pk_border))
            }

            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(label(record.category, 16f, R.color.pk_text_primary, bold = true).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(TextView(context).apply {
                    text = badge
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(color)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(ContextCompat.getColor(context, bgRes))
                    }
                })
            })
            addView(label("${record.sourceApp} · ${timeFmt.format(Date(record.timestampMs))}", 13f, R.color.pk_text_muted).apply {
                setPadding(0, dp(2), 0, 0)
            })
            if (record.snippet.isNotBlank()) {
                addView(label("“${record.snippet}”", 14f, R.color.pk_text_secondary).apply {
                    setTypeface(typeface, Typeface.ITALIC)
                    maxLines = 3
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(6), 0, 0)
                })
            }
            if (record.isThreat && record.redFlags.isNotEmpty()) {
                addView(label(record.redFlags.take(3).joinToString("\n") { "•  $it" }, 13f, R.color.pk_text_primary).apply {
                    setPadding(0, dp(6), 0, 0)
                })
            }
        }
    }

    private fun sectionTitle(text: String) =
        label(text, 15f, R.color.pk_text_primary, bold = true).apply { setPadding(0, dp(16), 0, dp(8)) }

    private fun countRow(name: String, count: Int, total: Int): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(3), 0, dp(3))
        addView(label(name, 14f, R.color.pk_text_secondary).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val pct = if (total > 0) count * 100 / total else 0
        addView(label("$count  ($pct%)", 14f, R.color.pk_text_primary, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
    }

    private fun label(text: String, size: Float, colorRes: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(ContextCompat.getColor(this@ScanHistoryActivity, colorRes))
        if (bold) typeface = Typeface.DEFAULT_BOLD
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }
}
