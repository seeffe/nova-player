package com.nova.player.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import com.nova.player.data.Prefs

/** Equalizer, bass boost, virtualizer and volume boost (up to 200%) bound to the player's audio session. */
object AudioFx {
    var eq: Equalizer? = null
        private set
    var bass: BassBoost? = null
        private set
    var virt: Virtualizer? = null
        private set
    private var loud: LoudnessEnhancer? = null

    /** 0..1, where 1 = +100% (≈ +10 dB). */
    var boost = 0f
        private set

    fun attach(sessionId: Int) {
        release()
        if (sessionId <= 0) return
        eq = runCatching { Equalizer(0, sessionId) }.getOrNull()
        bass = runCatching { BassBoost(0, sessionId) }.getOrNull()
        virt = runCatching { Virtualizer(0, sessionId) }.getOrNull()
        loud = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
        applyAll()
    }

    fun applyAll() {
        applyEq()
        applyBass()
        applyVirt()
        setBoost(boost)
    }

    fun applyEq() {
        val e = eq ?: return
        try {
            e.enabled = Prefs.eqEnabled
            if (!Prefs.eqEnabled) return
            val preset = Prefs.eqPreset
            if (preset >= 0 && preset < e.numberOfPresets) {
                e.usePreset(preset.toShort())
            } else {
                val levels = savedBands()
                for (b in 0 until e.numberOfBands) e.setBandLevel(b.toShort(), (levels.getOrNull(b) ?: 0).toShort())
            }
        } catch (_: Exception) {
        }
    }

    private fun savedBands(): List<Int> = Prefs.eqBands.split(',').mapNotNull { it.toIntOrNull() }

    fun currentBands(): List<Int> {
        val e = eq ?: return emptyList()
        return try {
            (0 until e.numberOfBands).map { e.getBandLevel(it.toShort()).toInt() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun setBand(band: Int, level: Int) {
        val cur = currentBands().toMutableList()
        if (band in cur.indices) cur[band] = level
        Prefs.eqPreset = -1
        Prefs.eqBands = cur.joinToString(",")
        try {
            eq?.setBandLevel(band.toShort(), level.toShort())
        } catch (_: Exception) {
        }
    }

    fun usePreset(index: Int) {
        Prefs.eqPreset = index
        applyEq()
        Prefs.eqBands = currentBands().joinToString(",")
    }

    fun applyBass() {
        val b = bass ?: return
        try {
            val s = Prefs.bassStrength
            if (b.strengthSupported) b.setStrength(s.toShort())
            b.enabled = Prefs.eqEnabled && s > 0
        } catch (_: Exception) {
        }
    }

    fun applyVirt() {
        val v = virt ?: return
        try {
            val s = Prefs.virtStrength
            if (v.strengthSupported) v.setStrength(s.toShort())
            v.enabled = Prefs.eqEnabled && s > 0
        } catch (_: Exception) {
        }
    }

    fun setBoost(fraction: Float) {
        boost = fraction.coerceIn(0f, 1f)
        val l = loud ?: return
        try {
            l.setTargetGain((boost * 1000).toInt())
            l.enabled = boost > 0.001f
        } catch (_: Exception) {
        }
    }

    fun release() {
        listOf(eq, bass, virt, loud).forEach { runCatching { it?.release() } }
        eq = null
        bass = null
        virt = null
        loud = null
    }
}
