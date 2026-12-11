package com.wanderstar.app

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * The game's music, composed as it plays (no recordings): slow pads that drift from chord to chord, sparse bell
 * notes echoing off into the distance and a soft bass. It follows what you're doing: warm and bright on a world,
 * darker and wider out in space, and a driving beat with a pulsing bass and quick arpeggios in a fight.
 * [next] gives one sample; [mood] picks the music; the change is a slow fade (quicker into a fight).
 */
class Music(private val rate: Int) {
    /** 0 exploring a world, 1 out in space, 2 in a fight. */
    @Volatile var mood = 0
    /** Overall level (the settings: 1, 0.5 or 0). */
    @Volatile var level = 1f

    private var playing = 0
    private var gain = 0f
    private var lvl = 0f
    private var t = 0.0
    private var seed = 0x2545F491
    private fun rnd(): Float { seed = seed * 1103515245 + 12345; return ((seed ushr 8) and 0xffffff) / 16777216f }

    // A sine table, for speed
    private val sine = FloatArray(TABLE + 1) { sin(2 * PI * it / TABLE).toFloat() }
    private fun sn(ph: Double): Float {
        val x = (ph - kotlin.math.floor(ph)) * TABLE
        val i = x.toInt()
        val f = (x - i).toFloat()
        return sine[i] + (sine[i + 1] - sine[i]) * f
    }

    // ---- Pads: two sets of four notes, one fading in as the other fades out ----
    private val padHz = Array(2) { DoubleArray(4) }
    private val padPh = Array(2) { DoubleArray(8) }
    private val padAmp = FloatArray(2)
    private val padTarget = FloatArray(2)
    private var padSet = 0
    private var chord = -1
    private var chordT = 0.0
    private var padLp = 0f; private var padLp2 = 0f
    private var lfo = 0.0

    // ---- Bells (and the fight's arpeggio): a few plucked voices ----
    private val bHz = DoubleArray(BELLS); private val bPh = DoubleArray(BELLS); private val bAge = DoubleArray(BELLS) { 99.0 }
    private val bAmp = FloatArray(BELLS); private val bKind = IntArray(BELLS)
    private var nextBell = 2.0

    // ---- Bass ----
    private var bassHz = 55.0; private var bassPh = 0.0; private var bassAmp = 0f; private var bassTarget = 0f; private var bassAge = 0.0
    private var fightBass = 0f

    // ---- The fight's beat ----
    private var step = -1
    private var kickAge = 99.0; private var kickPh = 0.0
    private var hatAge = 99.0; private var snareAge = 99.0
    private var hatHp = 0f; private var hatLast = 0f; private var snareLp = 0f

    // ---- Echo ----
    private val delay = FloatArray((rate * 0.43).toInt())
    private var dPos = 0

    private fun hz(midi: Int) = 440.0 * 2.0.pow((midi - 69) / 12.0)

    /** One sample of the music (about -0.3..0.3). */
    fun next(): Float {
        val dt = 1.0 / rate
        t += dt
        // Changing mood: fade out, switch, fade back in
        val want = mood
        if (want != playing) {
            gain -= (if (want == 2) 1.4f else 0.35f) / rate
            if (gain <= 0f) { gain = 0f; playing = want; chord = -1; chordT = 0.0; step = -1; nextBell = 1.5 }
        } else if (gain < 1f) gain = minOf(1f, gain + (if (playing == 2) 1.2f else 0.18f) / rate)
        lvl += (level - lvl) * 0.0004f
        if (lvl < 0.001f && level == 0f) return 0f

        val m = playing
        val chords = CHORDS[m]
        val chordLen = CHORD_SECONDS[m]
        // The next chord
        chordT -= dt
        if (chordT <= 0.0) {
            chord = (chord + 1) % chords.size
            chordT = chordLen
            padSet = 1 - padSet
            val c = chords[chord]
            for (k in 0 until 4) padHz[padSet][k] = hz(c[k % c.size] + (if (m == 2 && k == 3) 12 else 0))
            padTarget[padSet] = 1f; padTarget[1 - padSet] = 0f
            bassHz = hz(c[0] - 12)
            if (m != 2) { bassTarget = 1f; bassAge = 0.0 }
        }
        // Pads swell in and out slowly
        var pad = 0f
        lfo += dt * 0.07
        for (set in 0..1) {
            val rateK = if (padTarget[set] > padAmp[set]) (if (m == 2) 1.5f else 0.42f) else (if (m == 2) 1.2f else 0.3f)
            padAmp[set] += (padTarget[set] - padAmp[set]) * rateK / rate
            if (padAmp[set] < 0.0005f) continue
            var sum = 0f
            for (k in 0 until 4) {
                val f = padHz[set][k]
                // two oscillators a few cents apart for each note, each a soft triangle-ish tone
                padPh[set][k * 2] += f * 0.9977 * dt
                padPh[set][k * 2 + 1] += f * 1.0023 * dt
                val a = padPh[set][k * 2]; val b = padPh[set][k * 2 + 1]
                sum += sn(a) + sn(b) + 0.12f * (sn(a * 3) + sn(b * 3))
            }
            pad += sum * padAmp[set]
        }
        val cut = PAD_CUT[m] * (0.7f + 0.3f * sn(lfo))
        padLp += (pad - padLp) * cut; padLp2 += (padLp - padLp2) * cut
        var out = padLp2 * PAD_LEVEL[m]

        // Bass: a soft low tone under each chord (in a fight, a pulse on every eighth note)
        bassAge += dt
        bassAmp += ((if (m == 2) 0f else bassTarget * 0.9f) - bassAmp) * 0.6f / rate
        bassPh += bassHz * dt
        out += (sn(bassPh) + 0.25f * sn(bassPh * 2)) * bassAmp * BASS_LEVEL[m]

        // Bells now and then (in a fight: an arpeggio and the beat instead)
        if (m != 2) {
            nextBell -= dt
            if (nextBell <= 0.0) {
                val scale = BELL_SCALES[m]
                bell(hz(scale[(rnd() * scale.size).toInt().coerceIn(0, scale.size - 1)]), 0, 0.5f + 0.5f * rnd())
                // Sometimes a second note just after, as a little figure
                if (rnd() < 0.3f) nextBell = 0.28 + rnd() * 0.25 else nextBell = BELL_GAP[m] * (0.6 + rnd() * 0.9)
            }
        } else {
            val beat = 60.0 / BPM / 2   // eighth notes
            val s = (t / beat).toInt()
            if (s != step) {
                step = s
                val c = chords[chord.coerceAtLeast(0)]
                val e = s % 8
                // Bass on every eighth note, a little accent on the beat
                bassHz = hz(c[0] - 12); bassAge = 0.0; fightBass = if (e % 2 == 0) 1f else 0.7f
                // The arpeggio: up and down the chord, an octave up
                val pat = intArrayOf(0, 1, 2, 3, 2, 1, 2, 3)
                val n = c[pat[e] % c.size] + 12 + (if (pat[e] == 3) 12 else 0)
                bell(hz(n), 1, 0.55f + (if (e % 2 == 0) 0.25f else 0f))
                if (e == 0 || e == 4) { kickAge = 0.0; kickPh = 0.0 }
                if (e == 2 || e == 6) snareAge = 0.0
                hatAge = 0.0
            }
            // The fight's bass: a punchy, quickly fading tone
            out += (sn(bassPh) + 0.45f * sn(bassPh * 2) + 0.2f * sn(bassPh * 3)) * fightBass * exp(-bassAge * 7.0).toFloat() * 0.2f
            // Kick, snare and hats
            kickAge += dt; snareAge += dt; hatAge += dt
            if (kickAge < 0.25) {
                kickPh += (45.0 + 95.0 * exp(-kickAge * 30.0)) * dt
                out += sn(kickPh) * exp(-kickAge * 14.0).toFloat() * 0.24f
            }
            val nz = rnd() * 2f - 1f
            if (snareAge < 0.2) { snareLp += (nz - snareLp) * 0.5f; out += snareLp * exp(-snareAge * 22.0).toFloat() * 0.07f }
            if (hatAge < 0.06) { hatHp = 0.6f * (hatHp + nz - hatLast); hatLast = nz; out += hatHp * exp(-hatAge * 70.0).toFloat() * 0.035f }
        }

        // The plucked voices, into the echo
        var wet = 0f
        for (v in 0 until BELLS) {
            if (bAge[v] > 4.0) continue
            bAge[v] += dt
            bPh[v] += bHz[v] * dt
            val a = bAge[v]
            val atk = minOf(1.0, a * 300.0).toFloat()
            val x = if (bKind[v] == 0) {
                // a bell: a pure tone and a fast-fading clang a little out of tune with it
                (sn(bPh[v]) * exp(-a * 1.6).toFloat() + 0.35f * sn(bPh[v] * 2.76) * exp(-a * 5.0).toFloat()) * atk
            } else {
                // the fight's pluck: brighter, quick
                (sn(bPh[v]) + 0.4f * sn(bPh[v] * 2) + 0.2f * sn(bPh[v] * 3)) * exp(-a * 9.0).toFloat() * atk
            }
            wet += x * bAmp[v]
        }
        wet *= BELL_LEVEL[playing]
        val echo = delay[dPos]
        delay[dPos] = wet + echo * ECHO_FEEDBACK[m]
        dPos = (dPos + 1) % delay.size
        out += wet + echo * 0.6f

        return out * gain * lvl * 0.6f
    }

    private fun bell(f: Double, kind: Int, amp: Float) {
        var slot = 0
        for (v in 1 until BELLS) if (bAge[v] > bAge[slot]) slot = v
        bHz[slot] = f; bPh[slot] = 0.0; bAge[slot] = 0.0; bAmp[slot] = amp; bKind[slot] = kind
    }

    companion object {
        private const val TABLE = 4096
        private const val BELLS = 6
        private const val BPM = 116.0
        /** Each mood's chords (MIDI notes): a world (D major, warm), space (E minor, low and open), a fight (A minor). */
        private val CHORDS = arrayOf(
            arrayOf(intArrayOf(50, 54, 57, 64), intArrayOf(47, 50, 54, 57), intArrayOf(43, 47, 50, 54), intArrayOf(45, 47, 52, 57)),
            arrayOf(intArrayOf(40, 47, 50, 54), intArrayOf(36, 43, 47, 52), intArrayOf(45, 48, 52, 55), intArrayOf(35, 42, 47, 52)),
            arrayOf(intArrayOf(45, 48, 52), intArrayOf(41, 45, 48), intArrayOf(48, 52, 55), intArrayOf(43, 47, 50)))
        private val CHORD_SECONDS = doubleArrayOf(9.0, 12.0, 60.0 / BPM * 8)
        private val BELL_SCALES = arrayOf(intArrayOf(74, 76, 78, 81, 83, 86), intArrayOf(76, 79, 81, 83, 86, 88), intArrayOf(69))
        private val BELL_GAP = doubleArrayOf(2.2, 3.4, 1.0)
        private val PAD_CUT = floatArrayOf(0.05f, 0.035f, 0.08f)
        private val PAD_LEVEL = floatArrayOf(0.034f, 0.036f, 0.016f)
        private val BASS_LEVEL = floatArrayOf(0.06f, 0.08f, 0.0f)
        private val BELL_LEVEL = floatArrayOf(0.11f, 0.09f, 0.04f)
        private val ECHO_FEEDBACK = floatArrayOf(0.42f, 0.55f, 0.3f)
    }
}
