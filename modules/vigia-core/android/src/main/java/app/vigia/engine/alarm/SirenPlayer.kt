package app.vigia.engine.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import app.vigia.engine.R

/**
 * Sirena en bucle por el canal de ALARMA: suena aunque el teléfono esté en silencio.
 * Sube el volumen de alarma al máximo y lo restaura al detenerse.
 */
class SirenPlayer(context: Context) {
    private val ctx = context.applicationContext
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private var player: MediaPlayer? = null
    private var savedVolume: Int? = null

    val isPlaying: Boolean get() = player != null

    fun start() {
        if (player != null) return
        savedVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        runCatching {
            audio.setStreamVolume(
                AudioManager.STREAM_ALARM,
                audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),
                0,
            )
        }
        player = createPlayer()
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 400), 0), attrs)
    }

    fun stop() {
        player?.run {
            runCatching { stop() }
            release()
        }
        player = null
        vibrator.cancel()
        savedVolume?.let { runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } }
        savedVolume = null
    }

    private fun createPlayer(): MediaPlayer? =
        runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                ctx.resources.openRawResourceFd(R.raw.sirena).use {
                    setDataSource(it.fileDescriptor, it.startOffset, it.length)
                }
                isLooping = true
                prepare()
                start()
            }
        }.recoverCatching {
            // Respaldo: el tono de alarma del propio teléfono.
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                isLooping = true
                prepare()
                start()
            }
        }.getOrNull()
}
