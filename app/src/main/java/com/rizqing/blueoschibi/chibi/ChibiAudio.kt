package com.rizqing.blueoschibi.chibi

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import com.rizqing.blueoschibi.R
import com.rizqing.blueoschibi.data.ChibiPrefs

class ChibiAudio(private val context: Context) {
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val pool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(attrs)
        .build()

    private val hopId = pool.load(context, R.raw.blueos_chibi_hop, 1)
    private val landId = pool.load(context, R.raw.blueos_chibi_land, 1)
    private val pickId = pool.load(context, R.raw.blueos_chibi_pick, 1)
    private var voicePlayer: MediaPlayer? = null

    fun playHop(soundMode: Int) {
        if (soundMode >= 1) pool.play(hopId, 0.55f, 0.55f, 1, 0, 1f)
    }

    fun playLand(soundMode: Int) {
        if (soundMode >= 1) pool.play(landId, 0.55f, 0.55f, 1, 0, 1f)
    }

    fun playPick(soundMode: Int) {
        if (soundMode >= 1) pool.play(pickId, 0.65f, 0.65f, 1, 0, 1f)
    }

    fun playRandomVoice(soundMode: Int) {
        if (soundMode < 2) return
        val voices = ChibiPrefs.listVoices(context)
        if (voices.isEmpty()) return
        val picked = voices.random()
        try {
            voicePlayer?.release()
            voicePlayer = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(picked.absolutePath)
                setOnCompletionListener { mp ->
                    mp.release()
                    if (voicePlayer === mp) voicePlayer = null
                }
                prepare()
                start()
            }
        } catch (_: Exception) {
            voicePlayer?.release()
            voicePlayer = null
        }
    }

    fun release() {
        try {
            voicePlayer?.release()
            voicePlayer = null
            pool.release()
        } catch (_: Exception) {
        }
    }
}
