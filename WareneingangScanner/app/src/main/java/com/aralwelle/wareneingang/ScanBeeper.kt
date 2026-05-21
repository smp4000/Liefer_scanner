package com.aralwelle.wareneingang

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

object ScanBeeper {

    private const val SAMPLE_RATE = 44100

    /** Kurzer hoher Ton: Artikel gefunden */
    fun beepSuccess() = play(listOf(Beep(1800, 130)))

    /** Hoch → Tief (Fehlermelodie): EAN unbekannt */
    fun beepUnknown() = play(listOf(Beep(1000, 160), Beep(350, 340)), pause = 40)

    private data class Beep(val freqHz: Int, val durationMs: Int)

    private fun play(beeps: List<Beep>, pause: Int = 0) {
        Thread {
            for ((index, beep) in beeps.withIndex()) {
                playTone(beep.freqHz, beep.durationMs)
                if (pause > 0 && index < beeps.size - 1) {
                    Thread.sleep(pause.toLong())
                }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun playTone(freqHz: Int, durationMs: Int) {
        val samples  = SAMPLE_RATE * durationMs / 1000
        val fadeSmpl = SAMPLE_RATE * 15 / 1000          // 15 ms fade
        val pcm      = ShortArray(samples)
        val twoPiF   = 2.0 * PI * freqHz / SAMPLE_RATE

        for (i in 0 until samples) {
            var amp = 0.9 * Short.MAX_VALUE               // 90 % Lautstärke
            if (i < fadeSmpl) amp *= i.toDouble() / fadeSmpl
            if (i > samples - fadeSmpl) amp *= (samples - i).toDouble() / fadeSmpl
            pcm[i] = (amp * sin(twoPiF * i)).toInt().toShort()
        }

        val bufSize = maxOf(
            AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT),
            pcm.size * 2
        )

        // USAGE_MEDIA → nutzt Medienlautstärke, wird nicht vom System stumm geschaltet
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufSize)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(pcm, 0, pcm.size)
        track.play()
        Thread.sleep(durationMs.toLong() + 20L)
        track.stop()
        track.release()
    }
}
