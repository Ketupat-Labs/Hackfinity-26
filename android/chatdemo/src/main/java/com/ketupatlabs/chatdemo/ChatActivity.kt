package com.ketupatlabs.chatdemo

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A single conversation. Message text is *selectable*: long-press it and the system
 * text-selection menu shows Copy / Share / Select all and — because ScamGuard is installed —
 * "Scan message" (ACTION_PROCESS_TEXT). That's exactly the cross-app flow we want to demo.
 */
class ChatActivity : AppCompatActivity() {

    private lateinit var chat: Chat
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        chat = FakeChats.find(intent.getStringExtra(EXTRA_CHAT_ID)) ?: run { finish(); return }
        setContentView(R.layout.activity_chat)

        messages = findViewById(R.id.llMessages)
        scroll = findViewById(R.id.scrollMessages)
        applyInsets(findViewById(R.id.rootChat), findViewById(R.id.headerChat), findViewById(R.id.composer))

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvChatName).text = chat.name
        findViewById<TextView>(R.id.tvChatSubtitle).text = chat.subtitle
        findViewById<FrameLayout>(R.id.avatarSlot).addView(avatarView(chat.name, chat.avatarColor, 42))

        val input = findViewById<EditText>(R.id.etMessage)
        findViewById<View>(R.id.btnSend).setOnClickListener {
            val text = input.text.toString().trim()
            if (text.isEmpty()) return@setOnClickListener
            val msg = Message(false, text, SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date()))
            chat.messages.add(msg)
            messages.addView(buildBubble(msg))
            input.text.clear()
            scrollToBottom()
        }

        if (chat.subtitle.contains("Not in your contacts")) messages.addView(buildUnknownSenderNotice())
        chat.messages.forEach { messages.addView(buildBubble(it)) }
        scrollToBottom()
    }

    private fun scrollToBottom() = scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }

    private fun buildUnknownSenderNotice(): View = TextView(this).apply {
        text = "This sender is not in your contacts. Be careful with requests for money or codes."
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(0xFFA1401F.toInt())
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(ContextCompat.getColor(context, R.color.kc_hint_bg))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    }

    private fun buildBubble(msg: Message): View {
        val row = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                if (msg.incoming) Gravity.START else Gravity.END
            )
            background = GradientDrawable().apply {
                val r = dp(16).toFloat()
                val s = dp(4).toFloat()
                // Tail corner: top-left for incoming, top-right for outgoing
                cornerRadii = if (msg.incoming) {
                    floatArrayOf(s, s, r, r, r, r, r, r)
                } else {
                    floatArrayOf(r, r, s, s, r, r, r, r)
                }
                setColor(
                    ContextCompat.getColor(context, if (msg.incoming) R.color.kc_bubble_in else R.color.kc_bubble_out)
                )
                setStroke(1, ContextCompat.getColor(context, R.color.kc_divider))
            }
        }
        val body = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            text = msg.text
            textSize = 16f
            maxWidth = (resources.displayMetrics.widthPixels * 0.75f).toInt()
            setTextColor(ContextCompat.getColor(context, R.color.kc_text))
            setTextIsSelectable(true) // enables the system selection menu → "Scan message"
            // TextView.canProcessText() requires a view ID, otherwise PROCESS_TEXT actions are hidden.
            id = View.generateViewId()
        }
        // Some Android versions (e.g. API 37) no longer list other apps' PROCESS_TEXT actions in the
        // floating toolbar, so add them ourselves — first in the toolbar, like Translate.
        body.customSelectionActionModeCallback = ProcessTextActionsCallback(body)
        val time = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
                topMargin = dp(2)
            }
            text = msg.time
            textSize = 11f
            setTextColor(ContextCompat.getColor(context, R.color.kc_text_muted))
        }
        bubble.addView(body)
        bubble.addView(time)
        row.addView(bubble)
        return row
    }

    /**
     * Puts every installed "text action" app (ACTION_PROCESS_TEXT, e.g. ScamGuard's "Scan message")
     * at the front of the selection toolbar. System-added duplicates are removed first, so the
     * result is the same on every Android version.
     */
    private inner class ProcessTextActionsCallback(private val textView: TextView) : ActionMode.Callback {

        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            // Drop any PROCESS_TEXT items the platform already added.
            for (i in menu.size() - 1 downTo 0) {
                if (menu.getItem(i).intent?.action == Intent.ACTION_PROCESS_TEXT) {
                    menu.removeItem(menu.getItem(i).itemId)
                }
            }
            processTextActivities().forEachIndexed { index, info ->
                menu.add(Menu.NONE, MENU_ID_PROCESS_TEXT_BASE + index, index, info.loadLabel(packageManager))
                    .setIntent(
                        Intent(Intent.ACTION_PROCESS_TEXT)
                            .setType("text/plain")
                            .setClassName(info.activityInfo.packageName, info.activityInfo.name)
                    )
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            }
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            if (item.itemId < MENU_ID_PROCESS_TEXT_BASE) return false
            val intent = item.intent ?: return false
            // A long-press only selects one word; send the whole message bubble so the scan has context.
            intent.putExtra(Intent.EXTRA_PROCESS_TEXT, textView.text.toString())
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            runCatching { startActivity(intent) }
            mode.finish()
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) = Unit

        private fun processTextActivities() =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain"),
                    PackageManager.ResolveInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain"), 0)
            }.filter { it.activityInfo.exported }
                // ScamGuard first so the demo action is always visible without opening the overflow.
                .sortedByDescending { it.activityInfo.packageName == SCAMGUARD_PACKAGE }
    }

    companion object {
        const val EXTRA_CHAT_ID = "chat_id"
        private const val SCAMGUARD_PACKAGE = "com.ketupatlabs.perisaikasih"
        private const val MENU_ID_PROCESS_TEXT_BASE = 0x5C00
    }
}
