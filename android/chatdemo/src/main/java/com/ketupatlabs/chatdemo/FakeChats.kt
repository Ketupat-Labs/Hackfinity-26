package com.ketupatlabs.chatdemo

/**
 * Made-up conversations for demoing ScamGuard. Every name, number, account and link here is fake.
 * Messages you type in the app are kept in memory only (lost when the app is closed).
 */
data class Message(val incoming: Boolean, val text: String, val time: String)

data class Chat(
    val id: String,
    val name: String,
    val subtitle: String,
    val avatarColor: Int,
    val unread: Int,
    val messages: MutableList<Message>
)

object FakeChats {

    val chats: List<Chat> = listOf(
        Chat(
            id = "adik", name = "+60 11-2345 6789", subtitle = "Not in your contacts",
            avatarColor = 0xFFE76F51.toInt(), unread = 3,
            messages = mutableListOf(
                Message(true, "Mak, ini adik. Phone adik jatuh dalam air, ni nombor baru. Jangan call nombor lama.", "9:12 AM"),
                Message(false, "Adik? Okay ke?", "9:14 AM"),
                Message(true, "Adik ada masalah. Perlu RM 2,500 hari ini untuk deposit hospital. Jangan beritahu Ayah ya, minggu depan adik bayar balik.", "9:15 AM"),
                Message(true, "Transfer ke akaun kawan adik: 1234 5678 9012 (Ali bin Ahmad). SEGERA sebelum 11 pagi!!", "9:15 AM")
            )
        ),
        Chat(
            id = "bank", name = "Bank Security Team", subtitle = "Not in your contacts",
            avatarColor = 0xFF264653.toInt(), unread = 2,
            messages = mutableListOf(
                Message(true, "ALERT: Suspicious activity detected. Your bank account has been FROZEN.", "11:41 PM"),
                Message(true, "To unlock, reply with your IC number and the 6-digit TAC code we just sent. Failure to verify within 30 minutes will result in permanent closure.", "11:41 PM")
            )
        ),
        Chat(
            id = "police", name = "Inspector Lim (Police HQ)", subtitle = "Not in your contacts",
            avatarColor = 0xFF1D3557.toInt(), unread = 1,
            messages = mutableListOf(
                Message(true, "Saya Inspektor Lim dari ibu pejabat polis. Nama puan terlibat dalam kes pengubahan wang haram dan ada waran tangkap.", "2:05 PM"),
                Message(true, "Untuk elak ditangkap, puan perlu pindahkan semua simpanan ke akaun selamat 8800 1234 5566 untuk siasatan. Jangan beritahu sesiapa, ini rahsia mahkamah.", "2:06 PM")
            )
        ),
        Chat(
            id = "love", name = "David 💕", subtitle = "Offshore engineer",
            avatarColor = 0xFFB5179E.toInt(), unread = 2,
            messages = mutableListOf(
                Message(true, "Good morning my darling, you are my soulmate. I cannot wait to finally meet you ❤️", "7:30 AM"),
                Message(false, "Good morning David 😊", "7:45 AM"),
                Message(true, "Sayang, my gift parcel for you is stuck at customs. They need RM 3,000 clearance fee urgently or it will be destroyed.", "7:50 AM"),
                Message(true, "Please help me transfer today, I will pay you back double. Don't tell your children, they won't understand our love.", "7:51 AM")
            )
        ),
        Chat(
            id = "job", name = "HR Recruiter Jessica", subtitle = "Not in your contacts",
            avatarColor = 0xFF2A9D8F.toInt(), unread = 1,
            messages = mutableListOf(
                Message(true, "Hi! You are selected for a part-time job. Just like YouTube videos and earn RM 300-800 per day 💰 No experience needed!", "4:20 PM"),
                Message(true, "To unlock VIP tasks, top up RM 200 deposit first. It will be refunded with 30% profit: http://easy-job-my.xyz/join", "4:22 PM")
            )
        ),
        Chat(
            id = "parcel", name = "Parcel Delivery MY", subtitle = "Business account",
            avatarColor = 0xFFF4A261.toInt(), unread = 1,
            messages = mutableListOf(
                Message(true, "Your parcel MY82736451 is held at the warehouse due to an incomplete address. Pay the RM 3.50 redelivery fee within 24 hours: http://parcel-my-redelivery.top/pay", "2:03 PM")
            )
        ),
        Chat(
            id = "kaklong", name = "Kak Long", subtitle = "Family",
            avatarColor = 0xFF6A4C93.toInt(), unread = 0,
            messages = mutableListOf(
                Message(true, "Mak, Sabtu ni jadi makan malam di rumah mak?", "6:30 PM"),
                Message(false, "Jadi, datang pukul 7. Mak masak rendang.", "6:35 PM"),
                Message(true, "Okay! Saya bawa pencuci mulut. Jumpa nanti 😊", "6:36 PM")
            )
        ),
        Chat(
            id = "family", name = "Keluarga Bahagia 🏡", subtitle = "Group · 6 members",
            avatarColor = 0xFF588157.toInt(), unread = 0,
            messages = mutableListOf(
                Message(true, "Abang: Dah sampai rumah, terima kasih semua!", "Yesterday"),
                Message(true, "Adik: Gambar raya semalam cantik 😍", "Yesterday"),
                Message(false, "Alhamdulillah, jaga diri semua.", "Yesterday")
            )
        )
    )

    fun find(id: String?): Chat? = chats.firstOrNull { it.id == id }
}
