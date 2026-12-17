package com.ketupatlabs.perisaikasih

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.viewpager2.widget.ViewPager2
import com.ketupatlabs.perisaikasih.databinding.ActivityIntroBinding

class IntroActivity : AppCompatActivity() {

    private lateinit var binding: ActivityIntroBinding
    private lateinit var prefs: PrefsManager
    private lateinit var adapter: IntroPagerAdapter

    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            updatePageControls(position)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityIntroBinding.inflate(layoutInflater)
        setContentView(binding.root)

        UiUtils.applyEdgeToEdgePadding(binding.headerIntro, binding.footerIntro, binding.rootIntro)
        prefs = PrefsManager(this)

        adapter = IntroPagerAdapter(buildSlides())
        binding.vpIntro.adapter = adapter
        binding.vpIntro.registerOnPageChangeCallback(pageChangeCallback)

        if (prefs.language == PrefsManager.LANG_EN) {
            binding.toggleIntroLang.check(R.id.btnIntroLangEn)
        } else {
            binding.toggleIntroLang.check(R.id.btnIntroLangMs)
        }

        binding.toggleIntroLang.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            prefs.language = if (checkedId == R.id.btnIntroLangEn) {
                PrefsManager.LANG_EN
            } else {
                PrefsManager.LANG_MS
            }
            applyLanguage()
        }

        binding.btnSkipIntro.setOnClickListener {
            goToPermissionsStep()
        }

        binding.btnIntroNext.setOnClickListener {
            val current = binding.vpIntro.currentItem
            if (current < adapter.itemCount - 1) {
                binding.vpIntro.currentItem = current + 1
            } else {
                goToPermissionsStep()
            }
        }

        applyLanguage()
    }

    private fun applyLanguage() {
        val isEn = prefs.language == PrefsManager.LANG_EN
        adapter.updateSlides(buildSlides())
        binding.btnSkipIntro.text = if (isEn) "Skip" else "Langkau"
        updatePageControls(binding.vpIntro.currentItem)
    }

    private fun updatePageControls(position: Int) {
        val isEn = prefs.language == PrefsManager.LANG_EN
        val lastIndex = (adapter.itemCount - 1).coerceAtLeast(0)
        val isLast = position == lastIndex

        binding.btnSkipIntro.visibility = if (isLast) View.INVISIBLE else View.VISIBLE
        binding.btnIntroNext.text = when {
            isLast && isEn -> "Get Started"
            isLast -> "Mula"
            isEn -> "Next"
            else -> "Seterusnya"
        }

        renderPageDots(position, adapter.itemCount)
    }

    private fun renderPageDots(activeIndex: Int, total: Int) {
        binding.llPageDots.removeAllViews()
        val density = resources.displayMetrics.density
        for (i in 0 until total) {
            val isActive = i == activeIndex
            val dot = View(this).apply {
                val widthPx = ((if (isActive) 28 else 10) * density).toInt()
                val heightPx = (10 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(widthPx, heightPx).apply {
                    marginEnd = if (i < total - 1) (8 * density).toInt() else 0
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 5 * density
                    setColor(
                        ContextCompat.getColor(
                            this@IntroActivity,
                            if (isActive) R.color.pk_navy_primary else R.color.pk_border
                        )
                    )
                }
            }
            binding.llPageDots.addView(dot)
        }
    }

    private fun buildSlides(): List<IntroSlide> {
        val isEn = prefs.language == PrefsManager.LANG_EN
        return if (isEn) {
            listOf(
                IntroSlide(
                    badge = "1 / 4",
                    iconRes = R.drawable.ic_shield_check,
                    title = "One-Tap Floating Shield",
                    body = "A friendly check button stays gently on your screen across WhatsApp, Facebook Messenger, and Telegram.",
                    highlight = "Works across apps without changing how you chat"
                ),
                IntroSlide(
                    badge = "2 / 4",
                    iconRes = R.drawable.ic_lock,
                    title = "On-Device Privacy First",
                    body = "Before any screen check is analyzed, PerisaiKasih automatically blacks out bank account numbers, IC/NRIC, and OTP codes on your phone.",
                    highlight = "Private numbers are masked locally before leaving device"
                ),
                IntroSlide(
                    badge = "3 / 4",
                    iconRes = R.drawable.ic_mic,
                    title = "AI Scam & Deepfake Detection",
                    body = "Spots love-scam grooming, secrecy pressure (\"don't tell your children\"), cross-app traps, and fake AI voice or video cues.",
                    highlight = "Checks both chat screenshots and 3-second audio"
                ),
                IntroSlide(
                    badge = "4 / 4",
                    iconRes = R.drawable.ic_phone_shield,
                    title = "Clear Alerts & Family Backup",
                    body = "Get a large Red, Amber, or Green verdict with automatic spoken advice—plus one-tap WhatsApp sharing to ask a trusted child.",
                    highlight = "Never transfer money in secret—check with family first"
                )
            )
        } else {
            listOf(
                IntroSlide(
                    badge = "1 / 4",
                    iconRes = R.drawable.ic_shield_check,
                    title = "Butang Perisai Satu Ketikan",
                    body = "Butang semakan sentiasa sedia di skrin anda merentasi WhatsApp, Facebook Messenger, dan Telegram.",
                    highlight = "Melindungi merentas aplikasi tanpa mengubah cara anda berhubung"
                ),
                IntroSlide(
                    badge = "2 / 4",
                    iconRes = R.drawable.ic_lock,
                    title = "Privasi Diutamakan di Telefon",
                    body = "Sebelum skrin disemak, PerisaiKasih memadam nombor akaun bank, nombor IC/NRIC, dan kod OTP secara automatik di telefon anda.",
                    highlight = "Maklumat sulit ditapis di telefon sebelum dihantar"
                ),
                IntroSlide(
                    badge = "3 / 4",
                    iconRes = R.drawable.ic_mic,
                    title = "Kesan Penipuan & Deepfake AI",
                    body = "Mengesan taktik Love Scam, arahan berahsia (\"jangan beritahu anak\"), pindah aplikasi, serta petunjuk suara atau video palsu AI.",
                    highlight = "Menyemak paparan skrin serta klip audio 3 saat"
                ),
                IntroSlide(
                    badge = "4 / 4",
                    iconRes = R.drawable.ic_phone_shield,
                    title = "Amaran Jelas & Bantuan Keluarga",
                    body = "Paparan Merah, Kuning, atau Hijau yang besar dengan bacaan suara automatik—dan butang WhatsApp satu ketikan untuk tanya anak anda.",
                    highlight = "Jangan pindah wang secara rahsia—semak bersama keluarga"
                )
            )
        }
    }

    private fun goToPermissionsStep() {
        startActivity(Intent(this, PermissionsActivity::class.java))
    }

    override fun onDestroy() {
        binding.vpIntro.unregisterOnPageChangeCallback(pageChangeCallback)
        super.onDestroy()
    }
}
