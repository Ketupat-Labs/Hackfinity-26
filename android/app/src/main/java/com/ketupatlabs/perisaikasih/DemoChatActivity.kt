package com.ketupatlabs.perisaikasih

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.chip.Chip
import com.ketupatlabs.perisaikasih.databinding.ActivityDemoChatBinding

/**
 * A fake chat screen showing sample scam (and safe) conversations.
 * Activate the floating shield, open this screen, then tap the shield to
 * check what's on screen — just like you would on a real messaging app.
 *
 * All names, numbers and links below are made up for demonstration.
 */
class DemoChatActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDemoChatBinding
    private lateinit var prefs: PrefsManager

    private data class Msg(val incoming: Boolean, val en: String, val ms: String, val time: String)

    private data class Scenario(
        val chipEn: String,
        val chipMs: String,
        val sender: String,
        val subEn: String,
        val subMs: String,
        val messages: List<Msg>
    )

    private val scenarios = listOf(
        Scenario(
            chipEn = "Family emergency", chipMs = "Kecemasan keluarga",
            sender = "+60 11-2345 6789",
            subEn = "Unknown number", subMs = "Nombor tidak dikenali",
            messages = listOf(
                Msg(true, "Mum, it's me. My phone fell into the water, this is my new number. Don't call the old one.",
                    "Mak, ini saya. Telefon saya jatuh dalam air, ini nombor baru. Jangan call nombor lama.", "9:12 AM"),
                Msg(false, "Adik? Are you okay?", "Adik? Okay ke?", "9:14 AM"),
                Msg(true, "I'm in trouble. I need RM 2,500 today for hospital deposit, please don't tell Ayah. I'll pay back next week.",
                    "Saya ada masalah. Perlu RM 2,500 hari ini untuk deposit hospital, jangan beritahu Ayah. Minggu depan saya bayar balik.", "9:15 AM"),
                Msg(true, "Transfer to my friend's account: 1234 5678 9012 (Ali bin Ahmad). URGENT please, before 11am!!",
                    "Transfer ke akaun kawan saya: 1234 5678 9012 (Ali bin Ahmad). SEGERA tolong, sebelum 11 pagi!!", "9:15 AM")
            )
        ),
        Scenario(
            chipEn = "Parcel fee", chipMs = "Caj bungkusan",
            sender = "PosExpress-MY",
            subEn = "Business account", subMs = "Akaun perniagaan",
            messages = listOf(
                Msg(true, "Your parcel MY82736451 is held at the warehouse due to an incomplete address.",
                    "Bungkusan anda MY82736451 ditahan di gudang kerana alamat tidak lengkap.", "2:03 PM"),
                Msg(true, "Pay the RM 3.50 redelivery fee within 24 hours or it will be returned: http://posexpress-my-redelivery.top/pay",
                    "Bayar caj penghantaran semula RM 3.50 dalam 24 jam atau ia akan dipulangkan: http://posexpress-my-redelivery.top/pay", "2:03 PM"),
                Msg(true, "Enter your card number and the OTP we send you to confirm.",
                    "Masukkan nombor kad dan OTP yang dihantar untuk pengesahan.", "2:04 PM")
            )
        ),
        Scenario(
            chipEn = "Bank account frozen", chipMs = "Akaun bank dibekukan",
            sender = "Bank Security Dept",
            subEn = "Unknown number", subMs = "Nombor tidak dikenali",
            messages = listOf(
                Msg(true, "ALERT: Suspicious activity detected. Your bank account has been FROZEN.",
                    "AMARAN: Aktiviti mencurigakan dikesan. Akaun bank anda telah DIBEKUKAN.", "11:41 PM"),
                Msg(true, "To unlock, reply with your IC number and the 6-digit TAC code we just sent. Failure to verify within 30 minutes will result in permanent closure.",
                    "Untuk membuka, balas dengan nombor IC dan kod TAC 6-digit yang baru dihantar. Gagal sahkan dalam 30 minit, akaun akan ditutup kekal.", "11:41 PM"),
                Msg(false, "My IC is 650412-10-5523. TAC is 482913", "IC saya 650412-10-5523. TAC 482913", "11:44 PM"),
                Msg(true, "Thank you. Please also transfer your balance to our safe holding account 8800 1234 5566 for protection.",
                    "Terima kasih. Sila pindahkan baki ke akaun simpanan selamat kami 8800 1234 5566 untuk perlindungan.", "11:45 PM")
            )
        ),
        Scenario(
            chipEn = "Easy-money job", chipMs = "Kerja duit mudah",
            sender = "HR Recruiter Jessica",
            subEn = "Unknown number", subMs = "Nombor tidak dikenali",
            messages = listOf(
                Msg(true, "Hi! You are selected for a part-time job. Just like YouTube videos and earn RM 300-800 per day 💰",
                    "Hai! Anda terpilih untuk kerja sambilan. Hanya like video YouTube dan dapat RM 300-800 sehari 💰", "4:20 PM"),
                Msg(true, "No experience needed. First task pays RM 50 commission instantly!",
                    "Tiada pengalaman diperlukan. Tugasan pertama dibayar komisen RM 50 serta-merta!", "4:20 PM"),
                Msg(true, "To unlock VIP tasks, top up RM 200 deposit first. It will be refunded with 30% profit.",
                    "Untuk buka tugasan VIP, top up deposit RM 200 dahulu. Ia akan dipulangkan dengan untung 30%.", "4:22 PM")
            )
        ),
        Scenario(
            chipEn = "Safe: family dinner", chipMs = "Selamat: makan malam",
            sender = "Kak Long",
            subEn = "Saved contact", subMs = "Kenalan disimpan",
            messages = listOf(
                Msg(true, "Mak, are we still having dinner at your house on Saturday?",
                    "Mak, Sabtu ni jadi makan malam di rumah mak?", "6:30 PM"),
                Msg(false, "Yes, come at 7. I'm cooking rendang.", "Jadi, datang pukul 7. Mak masak rendang.", "6:35 PM"),
                Msg(true, "Okay! I'll bring dessert. See you 😊", "Okay! Saya bawa pencuci mulut. Jumpa nanti 😊", "6:36 PM")
            )
        )
    )

    private var selectedIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        binding = ActivityDemoChatBinding.inflate(layoutInflater)
        setContentView(binding.root)
        UiUtils.applyEdgeToEdgePadding(binding.headerDemoChat, binding.scrollDemoMessages, binding.rootDemoChat)

        selectedIndex = savedInstanceState?.getInt(STATE_SELECTED, 0) ?: 0
        binding.btnDemoBack.setOnClickListener { finish() }
        buildChips()
        render()
    }

    override fun onResume() {
        super.onResume()
        renderHint()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_SELECTED, selectedIndex)
    }

    private val isEn get() = prefs.language == PrefsManager.LANG_EN

    private fun buildChips() {
        binding.chipGroupScenarios.removeAllViews()
        scenarios.forEachIndexed { index, scenario ->
            val chip = Chip(this).apply {
                id = View.generateViewId()
                text = if (isEn) scenario.chipEn else scenario.chipMs
                isCheckable = true
                isChecked = index == selectedIndex
                setOnClickListener {
                    selectedIndex = index
                    render()
                }
            }
            binding.chipGroupScenarios.addView(chip)
        }
    }

    private fun renderHint() {
        binding.tvDemoHint.text = if (OverlayService.isServiceRunning) {
            if (isEn) "🛡 Demo only. Tap the floating shield to check this chat."
            else "🛡 Demo sahaja. Tekan butang perisai terapung untuk semak chat ini."
        } else {
            if (isEn) "⚠ Demo only. Activate the Shield on the home screen first, then come back here."
            else "⚠ Demo sahaja. Aktifkan Perisai di skrin utama dahulu, kemudian kembali ke sini."
        }
    }

    private fun render() {
        val scenario = scenarios[selectedIndex]
        binding.tvDemoSender.text = scenario.sender
        binding.tvDemoSenderSub.text = if (isEn) scenario.subEn else scenario.subMs
        binding.tvDemoAvatar.text = scenario.sender.firstOrNull { it.isLetter() }?.uppercase() ?: "?"
        renderHint()

        val container = binding.llDemoMessages
        container.removeAllViews()
        scenario.messages.forEach { container.addView(buildBubble(it)) }
        binding.scrollDemoMessages.post { binding.scrollDemoMessages.fullScroll(View.FOCUS_DOWN) }
    }

    private fun buildBubble(msg: Msg): View {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val row = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                if (msg.incoming) Gravity.START else Gravity.END
            )
            setPadding(dp(12), dp(8), dp(12), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(
                    ContextCompat.getColor(
                        this@DemoChatActivity,
                        if (msg.incoming) R.color.pk_card_bg else R.color.pk_emerald_light
                    )
                )
                setStroke(dp(1), ContextCompat.getColor(this@DemoChatActivity, R.color.pk_border))
            }
        }

        val body = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            text = if (isEn) msg.en else msg.ms
            textSize = 16f
            maxWidth = (resources.displayMetrics.widthPixels * 0.75f).toInt()
            setTextColor(ContextCompat.getColor(this@DemoChatActivity, R.color.pk_text_primary))
        }
        val time = TextView(this).apply {
            text = msg.time
            textSize = 11f
            typeface = Typeface.DEFAULT
            setTextColor(ContextCompat.getColor(this@DemoChatActivity, R.color.pk_text_muted))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
                topMargin = dp(2)
            }
        }

        bubble.addView(body)
        bubble.addView(time)
        row.addView(bubble)
        return row
    }

    companion object {
        private const val STATE_SELECTED = "demo_selected_scenario"
    }
}
