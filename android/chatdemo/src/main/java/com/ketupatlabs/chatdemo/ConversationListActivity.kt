package com.ketupatlabs.chatdemo

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class ConversationListActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_conversations)
        list = findViewById(R.id.llConversations)
        applyInsets(
            findViewById(R.id.rootConversations),
            findViewById(R.id.headerConversations),
            findViewById(R.id.scrollConversations)
        )
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        list.removeAllViews()
        FakeChats.chats.forEach { chat ->
            list.addView(buildRow(chat))
            list.addView(View(this).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.kc_divider))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
            })
        }
    }

    private fun buildRow(chat: Chat): View {
        val last = chat.messages.lastOrNull()
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(ContextCompat.getColor(context, R.color.kc_card))
            isClickable = true
            isFocusable = true
            foreground = ContextCompat.getDrawable(
                context,
                android.R.drawable.list_selector_background
            )
            setOnClickListener {
                startActivity(
                    Intent(context, ChatActivity::class.java).putExtra(ChatActivity.EXTRA_CHAT_ID, chat.id)
                )
            }

            addView(avatarView(chat.name, chat.avatarColor, 52).apply {
                layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
            })

            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginStart = dp(14) }
                addView(TextView(context).apply {
                    text = chat.name
                    textSize = 17f
                    typeface = Typeface.DEFAULT_BOLD
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(ContextCompat.getColor(context, R.color.kc_text))
                })
                addView(TextView(context).apply {
                    text = last?.let { (if (it.incoming) "" else "You: ") + it.text }.orEmpty()
                    textSize = 14f
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(ContextCompat.getColor(context, R.color.kc_text_muted))
                    setPadding(0, dp(2), 0, 0)
                })
            })

            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(8) }
                addView(TextView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { gravity = Gravity.END }
                    text = last?.time.orEmpty()
                    textSize = 12f
                    setTextColor(
                        ContextCompat.getColor(context, if (chat.unread > 0) R.color.kc_accent else R.color.kc_text_muted)
                    )
                })
                if (chat.unread > 0) {
                    addView(TextView(context).apply {
                        text = chat.unread.toString()
                        textSize = 12f
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        minWidth = dp(22)
                        setTextColor(0xFFFFFFFF.toInt())
                        setPadding(dp(6), dp(2), dp(6), dp(2))
                        background = GradientDrawable().apply {
                            cornerRadius = dp(11).toFloat()
                            setColor(ContextCompat.getColor(context, R.color.kc_accent))
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            topMargin = dp(6)
                            gravity = Gravity.END
                        }
                    })
                }
            })
        }
    }
}
