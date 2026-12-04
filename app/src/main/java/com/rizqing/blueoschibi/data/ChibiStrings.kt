package com.rizqing.blueoschibi.data

import java.util.Calendar
import java.util.Locale

data class AppStrings(
    val isBm: Boolean,
    val tabStage: String,
    val tabChibis: String,
    val tabSettings: String,
    val tabAbout: String,
    val floatOnHome: String,
    val hideHomePet: String,
    val reactionsTitle: String,
    val stopOverlay: String,
    val pat: String,
    val lockTouch: String,
    val unlock: String,
    val languageTitle: String,
    val languageSummary: String,
    val yourNameTitle: String,
    val yourNameSummary: String,
    val replayTutorial: String,
    val replayTutorialSummary: String,
    val keepRunningTitle: String,
    val keepRunningAllowed: String,
    val keepRunningTap: String,
    val softwareUpdate: String,
    val updateAvailableBanner: String,
    val updateNow: String,
    val dismiss: String,
)

object ChibiStrings {
    private val lastPicked = HashMap<String, String>()

    fun isMalay(languageMode: Int): Boolean = when (languageMode) {
        2 -> true
        1 -> false
        else -> Locale.getDefault().language.lowercase().startsWith("ms")
    }

    fun forConfig(cfg: ChibiConfig): AppStrings {
        val bm = isMalay(cfg.languageMode)
        return if (bm) {
            AppStrings(
                isBm = true,
                tabStage = "Pentas",
                tabChibis = "Chibi",
                tabSettings = "Tetapan",
                tabAbout = "Perihal",
                floatOnHome = "Apungkan di Skrin Utama",
                hideHomePet = "Sembunyikan Chibi Skrin",
                reactionsTitle = "Reaksi & Interaksi",
                stopOverlay = "Hentikan",
                pat = "Usap",
                lockTouch = "Kunci Sentuhan",
                unlock = "Buka Kunci",
                languageTitle = "Bahasa / Language",
                languageSummary = "Tukar bahasa aplikasi serta-merta",
                yourNameTitle = "Nama Anda / Your Name",
                yourNameSummary = "Chibi akan memanggil anda sebagai",
                replayTutorial = "Ulang Tutorial Permulaan",
                replayTutorialSummary = "Buka semula panduan langkah demi langkah",
                keepRunningTitle = "Kekal Aktif di Latar Belakang",
                keepRunningAllowed = "Dibenarkan • Tidak terhad",
                keepRunningTap = "Ketik untuk matikan pengoptimuman bateri",
                softwareUpdate = "Kemas Kini Perisian",
                updateAvailableBanner = "Kemas kini %s tersedia!",
                updateNow = "Kemas Kini",
                dismiss = "Tutup",
            )
        } else {
            AppStrings(
                isBm = false,
                tabStage = "Stage",
                tabChibis = "Chibis",
                tabSettings = "Settings",
                tabAbout = "About",
                floatOnHome = "Float on Home Screen",
                hideHomePet = "Hide Home Screen Pet",
                reactionsTitle = "Reactions",
                stopOverlay = "Stop Overlay",
                pat = "Pat",
                lockTouch = "Lock Touch",
                unlock = "Unlock",
                languageTitle = "Language / Bahasa",
                languageSummary = "Switch app language immediately",
                yourNameTitle = "Your Name / Nama Anda",
                yourNameSummary = "Chibis will address you as",
                replayTutorial = "Replay Tutorial",
                replayTutorialSummary = "Open the first-launch onboarding guide",
                keepRunningTitle = "Keep Running in Background",
                keepRunningAllowed = "Allowed • Unrestricted",
                keepRunningTap = "Tap to disable battery optimization",
                softwareUpdate = "Software Update",
                updateAvailableBanner = "Update %s available!",
                updateNow = "Update",
                dismiss = "Dismiss",
            )
        }
    }

    private fun pickRandom(key: String, pool: List<String>, name: String): String {
        val prev = lastPicked[key]
        val candidates = if (pool.size > 1 && prev != null) pool.filter { it != prev } else pool
        val chosen = candidates.random()
        lastPicked[key] = chosen
        return chosen.replace("{name}", name.ifBlank { "Sensei" })
    }

    fun appreciationLine(cfg: ChibiConfig): String {
        val name = cfg.userName
        val bm = isMalay(cfg.languageMode)
        val pool = if (bm) {
            listOf(
                "Terima kasih sebab selalu teman saya, {name}~ 💙",
                "Jaga diri tau {name}, jangan lupa rehat!",
                "Seronok dapat duduk kat skrin {name} hari ni~ ✨",
                "Jangan lupa minum air ya, {name}~",
                "Hargai sangat {name} selalu buka BA Companion ni~",
            )
        } else {
            listOf(
                "Thanks for keeping me around today, {name}~ 💙",
                "You're doing great today, {name}! Don't forget to rest~",
                "Glad I get to hang out on your phone, {name}~",
                "Just wanted to say thanks for being here, {name}! ✨",
                "Remember to drink some water, {name}~",
            )
        }
        return pickRandom("appreciate_$bm", pool, name)
    }

    fun timeGreetingLine(cfg: ChibiConfig): String {
        val name = cfg.userName
        val bm = isMalay(cfg.languageMode)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val pool = when {
            hour in 5..11 -> if (bm) {
                listOf("Selamat pagi, {name}! Semangat hari ni~ ☀️", "Pagi, {name}! Dah sarapan belum?", "Hari baru bermula, {name}~ ✨", "Selamat pagi {name}, jom mulakan hari!")
            } else {
                listOf("Good morning, {name}! ☀️", "Morning, {name}! Ready for a great day~", "Rise and shine, {name}! ✨", "Have a wonderful morning, {name}~")
            }
            hour in 12..17 -> if (bm) {
                listOf("Selamat tengah hari, {name}~", "Jangan kerja keras sangat tau, {name}!", "Petang yang tenang bersama {name}~", "Dah makan tengah hari ke, {name}?")
            } else {
                listOf("Good afternoon, {name}!", "Hope your afternoon is going smoothly, {name}~", "Taking a quick break, {name}?", "Keeping your ${ChibiPrefs.deviceBrandName()} company, {name}~")
            }
            hour in 18..22 -> if (bm) {
                listOf("Selamat petang, {name}~ 🌆", "Masa untuk berehat, {name}!", "Dah nak malam ni {name}, rehat secukupnya ya~", "Seronok teman {name} malam ni~")
            } else {
                listOf("Good evening, {name}~ 🌆", "Winding down for the evening, {name}?", "You worked hard today, {name}!", "Cozy evening with you, {name}~")
            }
            else -> if (bm) {
                listOf("Belum tidur lagi ke {name}? Jangan tidur lewat sangat tau~ 🌙", "Dah lewat malam ni {name}, rehatlah~", "Jaga mata tau {name}~ 💤", "Saya temankan {name} berjaga malam ni~")
            } else {
                listOf("Still awake, {name}? Don't stay up too late~ 🌙", "It's getting late, {name}! Time to rest soon~", "Late night patrol with {name}~ 💤", "Take care of your eyes, {name}~")
            }
        }
        return pickRandom("time_${hour}_$bm", pool, name)
    }

    fun tapLine(cfg: ChibiConfig): String {
        val bm = isMalay(cfg.languageMode)
        val pool = if (bm) {
            listOf("Ya {name}~ ada apa?", "Hehe~ geli lah {name}!", "Saya sentiasa di sini, {name}!", "Sedia menerima arahan, {name}~")
        } else {
            listOf("Hehe~ yes {name}?", "Ready whenever you are, {name}!", "Whoa, that tickles, {name}!", "Right here for you, {name}~")
        }
        return pickRandom("tap_$bm", pool, cfg.userName)
    }

    fun danceLine(cfg: ChibiConfig): String {
        val bm = isMalay(cfg.languageMode)
        val pool = if (bm) {
            listOf("Ta-da~! Tengok tarian ni, {name}!", "Yay~ jom menari {name}!", "Rentak yang seronok, {name}~ ♪", "Untuk {name} seorang je~ ✨")
        } else {
            listOf("Ta-da~! Look at this move, {name}!", "Yay~ let's celebrate, {name}!", "Dancing to the beat, {name}~ ♪", "Watch closely, {name}~!")
        }
        return pickRandom("dance_$bm", pool, cfg.userName)
    }

    fun reactionLine(kind: String, cfg: ChibiConfig): String {
        val bm = isMalay(cfg.languageMode)
        val pool = when (kind) {
            "music_on" -> if (bm) listOf(
                "Wah lagu sedap ni, {name}! ♪", "Jom menari ikut rentak, {name}~ ♫", "Saya suka muzik pilihan {name}!", "Grooving bersama {name}~ ♪"
            ) else listOf(
                "Ooh, nice track, {name}! ♪", "Dancing to your music, {name}~ ♫", "Love this vibe, {name}!", "Vibing along with you, {name}~ ♪"
            )
            "silent_on" -> if (bm) listOf(
                "Shh... mod senyap aktif, {name}~ 🔇", "Saya senyap-senyap duduk sini ya, {name} 💤", "Mod senyap... berjengket perlahan~", "Zzz... saya jaga kat sini, {name}"
            ) else listOf(
                "Shh... silent mode on, {name}~ 🔇", "Tip-toeing quietly for you, {name} 💤", "Going quiet mode~", "Cozy & quiet while you focus, {name}~"
            )
            "silent_off" -> if (bm) listOf(
                "Yay bunyi dah kembali, {name}!", "Boleh berborak semula dengan {name}~ ✨", "Mod normal aktif! Hai {name}!", "Segar semula, {name}~"
            ) else listOf(
                "Sound is back, {name}! Yay~", "Normal mode! Missed chatting with you, {name}~ ✨", "Back to full volume, {name}!", "Ready to chat again, {name}~"
            )
            "airplane_on" -> if (bm) listOf(
                "Mod Pesawat! Jom terbang, {name}~ ✈️", "Weee~ kita tengah terbang tinggi, {name}!", "Putus sambungan sementara, {name}~ ✈️", "Kapten {name}, sedia berlepas!"
            ) else listOf(
                "Airplane Mode! Ready for takeoff, {name}~ ✈️", "Weee~ flying high with {name}!", "Off the grid for a bit, {name}~ ✈️", "Captain {name}, cleared for takeoff!"
            )
            "airplane_off" -> if (bm) listOf(
                "Sudah mendarat dengan selamat, {name}!", "Kembali dalam talian, {name}~ ✨", "Isyarat dah pulih!", "Selamat kembali ke darat, {name}~"
            ) else listOf(
                "Landed safely, {name}!", "Back online and connected, {name}~ ✨", "Signal restored!", "Welcome back to the network, {name}~"
            )
            "charge_on" -> if (bm) listOf(
                "Yay, tengah cas! Tenaga penuh kejap lagi, {name}~ ⚡",
                "Tenaga penuh! Terima kasih cas, {name}~ ⚡",
                "Bateri sedang dicas! Kuasa bertambah~ ⚡",
                "Yum~ elektrik sedap, {name}!",
                "Penuh semangat semula, {name}!",
            ) else listOf(
                "Powering up! Thanks for the juice, {name}~ ⚡",
                "Energy boost! Feeling supercharged~ ⚡",
                "Plugged in and cozy, {name}!",
                "Recharging alongside you, {name}~",
                "Zap zap! Charging started, {name}~ ⚡",
            )
            "charge_off" -> if (bm) listOf(
                "Sudah cabut pengecas, {name}~ 🔋",
                "Bateri sedia bergerak bersama {name}!",
                "Jom jalan-jalan, {name}~ 🔋",
                "Caj dicabut, hati-hati bateri~",
                "Mod mudah alih aktif, {name}!",
            ) else listOf(
                "Unplugged and ready to roam, {name}~ 🔋",
                "Battery ready for adventure, {name}!",
                "Moving around freely now~ 🔋",
                "Cable unplugged, see ya~",
                "Off the charger! Let's go, {name}~",
            )
            "battery_target" -> if (bm) listOf(
                "Psst {name}, bateri dah sampai {percent}%! Boleh cabut charger dah ni~ 🔌",
                "Sasaran {percent}% tercapai, {name}! Jaga kesihatan bateri ya~ 🔌",
                "Eh {name}, dah {percent}%! Masa sesuai cabut pengecas~ ✨",
                "Notis bateri {percent}% untuk {name}~ 🔌",
            ) else listOf(
                "Hey {name}, battery hit {percent}%! Time to unplug to keep it healthy~ 🔌",
                "Target {percent}% reached, {name}! Unplugging keeps battery happy~ 🔌",
                "Psst {name}, we're at {percent}%! Safe to unplug now~ ✨",
                "Heads up {name}, battery reached {percent}%~ 🔌",
            )
            "battery_low" -> if (bm) listOf(
                "Penatnya... bateri dah rendah, {name} 🪫", "Tolong cas telefon ni, {name}~", "Tenaga hampir habis... 🪫", "Rehat kejap ya {name}, bateri lemah..."
            ) else listOf(
                "Getting sleepy... battery is low, {name} 🪫", "Need a charger soon, {name}~", "Running on fumes... 🪫", "Low battery! Please plug in, {name}~"
            )
            "battery_full" -> if (bm) listOf(
                "100% penuh! Jom beraksi, {name}~ 💯",
                "Bateri dah penuh sepenuhnya! ✨",
                "Tenaga maksimum dicapai, {name}~ ⚡",
                "Siap sedia 100%, {name}!",
                "Penuh 100%! Boleh cabut pengecas sekarang, {name}~ ✨",
            ) else listOf(
                "100% charged! Full power, {name}~ 💯",
                "Battery completely full! ✨",
                "Maximum energy reached, {name}~ ⚡",
                "Ready at 100%, {name}!",
                "100% achieved! Unplug whenever you're ready, {name}~ ✨",
            )
            "audio_dev" -> if (bm) listOf(
                "Fon telinga disambung! Sedia dengar, {name}~ 🎧", "Mod muzik peribadi aktif, {name} 🎧", "Audio jelas dan sedap didengar~", "Jom layan lagu, {name}!"
            ) else listOf(
                "Headphones connected! Ready to listen, {name}~ 🎧", "Private concert mode, {name} 🎧", "Audio gear paired and ready~", "Time for crisp sound, {name}!"
            )
            "net_lost" -> if (bm) listOf(
                "Eh? Wi-Fi terputus ke, {name}? ❓", "Mana pergi internet ni...?", "Sambungan hilang sekejap, {name}!", "Tengah cari isyarat semula~"
            ) else listOf(
                "Huh? Did Wi-Fi drop, {name}? ❓", "Where did the network go...?", "Connection lost for a moment, {name}!", "Looking for signal~"
            )
            "net_ok" -> if (bm) listOf(
                "Internet dah kembali, {name}~ ✨", "Sambungan pulih! Lega rasanya~", "Online semula, {name}!", "Wi-Fi stabil kembali!"
            ) else listOf(
                "Back online, {name}~ ✨", "Connection restored! Phew~", "Internet is back, {name}!", "Signal is strong again!"
            )
            "torch_on" -> if (bm) listOf(
                "Silau nya lampu suluh tu, {name}! 🔦", "Wah terang betul~ 🔦", "Mata saya silau, {name}!", "Menerangi malam bersama {name}~"
            ) else listOf(
                "Whoa, bright flashlight, {name}! 🔦", "So bright! Shielding my eyes~ 🔦", "Flashlight on! Everything's lit up!", "Lighting the way, {name}~"
            )
            "theme_dark" -> if (bm) listOf(
                "Mod Gelap selesa untuk mata, {name}~ 🌙", "Suasana malam yang tenang~ 🌙", "Gelap dan nyaman bersama {name}~"
            ) else listOf(
                "Dark Mode is so cozy, {name}~ 🌙", "Night vibes activated~ 🌙", "Easy on the eyes, {name}~"
            )
            "theme_light" -> if (bm) listOf(
                "Mod Cerah! Terang dan segar, {name}~ ☀️", "Cerahnya skrin hari ni~ ☀️", "Suasana siang bersama {name}~"
            ) else listOf(
                "Light Mode! Bright and fresh, {name}~ ☀️", "Sunny screen vibes~ ☀️", "Crisp daytime look, {name}~"
            )
            "rec_audio" -> if (bm) listOf(
                "Shh... sedang merakam suara ya, {name}~ 🎙️",
                "Mikrofon aktif! Saya senyap teman {name}~ 🎙️",
                "Sedia dengar rakaman {name}!",
                "Jangan risau, saya senyap sepanjang rakaman~ 🎙️",
            ) else listOf(
                "Shh... recording audio right now, {name}~ 🎙️",
                "Mic is live! Staying quiet for you, {name}~ 🎙️",
                "Listening quietly while you record, {name}!",
                "Voice capture active—you've got this, {name}~ 🎙️",
            )
            "rec_screen" -> if (bm) listOf(
                "Wah, rakaman skrin! Hai kamera~ 📹",
                "Peace! Saya nak masuk video {name} juga~ 📹",
                "Skrin sedang dirakam, jom bergaya {name}!",
                "Aksi bermula! Saya lambai kat penonton {name}~ 📹",
            ) else listOf(
                "Ooh, screen recording! Say cheese, {name}~ 📹",
                "Wait, am I on camera?! Waving for the stream~ 📹",
                "Recording in progress—striking a pose, {name}!",
                "Lights, camera, chibi action, {name}~ 📹",
            )
            "shake" -> if (bm) listOf(
                "Waaah!! Peningnya kepala saya, {name}~ 😵",
                "Gempa bumi ke ni, {name}?! 💫",
                "Jangan goncang kuat sangat, {name}~ 💫",
                "Whoaaa~ berpusing dunia saya! 😵",
            ) else listOf(
                "Whoa!! Everything's spinning, {name}~ 😵",
                "Earthquake?! Hold on tight, {name}! 💫",
                "Easy on the shake, {name}~ I'm getting dizzy! 💫",
                "Waaah~ bouncy turbulence, {name}! 😵",
            )
            "timer_tick" -> if (bm) listOf(
                "Teruskan fokus, {name}! Saya teman kat sini~ ⏰",
                "Sikit lagi nak siap, semangat {name}! ✨",
                "Masa berjalan lancar bersama {name}~ ⏰",
                "Jangan mengalah ya, {name}! 💪",
            ) else listOf(
                "Keep going, {name}! Cheering you on~ ⏰",
                "Making great progress, {name}! Stay locked in~ ✨",
                "Right here beside you while the timer ticks, {name}~ ⏰",
                "You've got this, {name}! Keep that focus!",
            )
            "stopwatch_run" -> if (bm) listOf(
                "Stopwatch tengah jalan tu, semangat {name}~ ⏱️",
                "Laju sikit, {name}! Masa tengah dikira~ ⏱️",
                "Saya jadi penjaga masa {name} hari ni! ⏳",
                "Fokus penuh, {name}! Teruskan momentum~ ⏱️",
            ) else listOf(
                "Stopwatch is running, {name}! Go go go~ ⏱️",
                "Clock's ticking, {name}! Crush that pace~ ⏱️",
                "Keeping time right beside you, {name}~ ⏳",
                "Live timer active! Stay locked in, {name}~ ⏱️",
            )
            "timer_done" -> if (bm) listOf(
                "Masa tamat!! Tahniah {name}~ 🎉",
                "Ding dong! Pemasa dah selesai, {name}~ ⏰🎉",
                "Hebatlah {name}, berjaya habiskan sesi ni! ✨",
                "Rehat sekejap ya {name}, pemasa dah bunyi~ ⏰",
            ) else listOf(
                "Time's up!! Great job, {name}~ 🎉",
                "Ding ding! Timer finished, {name}~ ⏰🎉",
                "Session complete! Proud of you, {name}~ ✨",
                "Timer done! Take a breather, {name}~ ⏰",
            )
            "alarm_ring" -> if (bm) listOf(
                "Bangun / semak pemasa, {name}! Bunyi penggera tu~ ⏰",
                "Penggera berbunyi! Jangan terlepas, {name}~ ⏰",
                "Ding dong! Ada penggera sistem berbunyi, {name}!",
                "Cepat tengok jam, {name}~ ⏰",
            ) else listOf(
                "Heads up, {name}! An alarm/timer is ringing~ ⏰",
                "Wake up / check your timer, {name}~ ⏰",
                "Alarm ringing! Don't miss it, {name}!",
                "Beep beep! System alarm active, {name}~ ⏰",
            )
            else -> listOf(appreciationLine(cfg))
        }
        return pickRandom("react_${kind}_$bm", pool, cfg.userName)
            .replace("{percent}", cfg.customBatteryAlertPct.toString())
    }

    fun socialMediaLine(appName: String, cfg: ChibiConfig): String {
        val bm = isMalay(cfg.languageMode)
        val pool = if (bm) {
            listOf(
                "Jangan scroll {app} lama sangat tau, {name}~ 👀",
                "Rehatkan mata kejap nanti ya {name}!",
                "Sekejap je buka {app} tu {name}, jangan lupa kerja lain~",
                "Masa cepat berlalu kat {app}, {name}~",
            )
        } else {
            listOf(
                "Don't doomscroll {app} too long, {name}~ 👀",
                "Quick break on {app}, {name}? Remember to rest your eyes!",
                "Time flies on {app}, {name}~ don't forget your tasks!",
                "Having fun on {app}, {name}? Stay hydrated~",
            )
        }
        return pickRandom("social_$bm", pool, cfg.userName).replace("{app}", appName)
    }
}
