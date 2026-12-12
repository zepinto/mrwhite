package com.zepinto.mrwhite

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool

enum class Cue(val res: Int) {
    /** A card flipped for the first time. */
    FLIP(R.raw.sfx_flip),
    /** A card flipped again: somebody is peeking, and the whole table hears it. */
    WARN(R.raw.sfx_warn),
    TALK(R.raw.sfx_talk),
    OUT(R.raw.sfx_out),
    /** The player voted out was Mr White. */
    CAUGHT(R.raw.sfx_caught),
    GUESS_RIGHT(R.raw.sfx_guess_right),
    GUESS_WRONG(R.raw.sfx_guess_wrong),
    CIVILIANS_WIN(R.raw.sfx_civilians_win),
    IMPOSTORS_WIN(R.raw.sfx_impostors_win),
    /** A button press. */
    TAP(R.raw.sfx_tap),
    /** A player joined the list. */
    POP(R.raw.sfx_pop),
    REMOVE(R.raw.sfx_remove),
    ERROR(R.raw.sfx_error),
    /** The deck is shuffled and dealt. */
    DEAL(R.raw.sfx_deal),
    /** The phone is passed on: the next card slides in. */
    SLIDE(R.raw.sfx_slide),
    /** A card laid face down again. The same for every role, like the flip. */
    HIDE(R.raw.sfx_hide),
    SELECT(R.raw.sfx_select),
    /** One role revealed on the results screen. */
    TICK(R.raw.sfx_tick),
    VOTE(R.raw.sfx_vote),
    /** The suspense before the vote's result. */
    DRUMROLL(R.raw.sfx_drumroll),
}

private val gameAudio: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_GAME)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    .build()

/** The game's sound effects (made with ElevenLabs, see tools/audio.json), loaded once and played from memory. */
class Sfx(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(gameAudio).build()
    private val ids = Cue.entries.associateWith { pool.load(context, it.res, 1) }

    /** [rate] changes the pitch: 1 is as recorded, 2 an octave up, 0.5 an octave down. */
    fun play(cue: Cue, rate: Float = 1f) {
        // a sound that fails to load or play must never break the game
        ids[cue]?.let { pool.play(it, 1f, 1f, 1, 0, rate.coerceIn(0.5f, 2f)) }
    }

    fun release() = pool.release()
}

/** The background music: one looping track at a time, faded in and out when it changes. */
class Music(private val context: Context) {
    enum class Track(val res: Int) { LOBBY(R.raw.music_lobby), TALK(R.raw.music_talk), VOTE(R.raw.music_vote), PARTY(R.raw.music_party) }

    private var player: MediaPlayer? = null
    private var current: Track? = null
    private var wanted: Track? = null
    private var enabled = true
    private var paused = false

    /** The track for this moment of the game, or null for silence. */
    fun play(track: Track?) {
        wanted = track
        apply()
    }

    fun setEnabled(on: Boolean) {
        enabled = on
        apply()
    }

    /** The app went to the background. */
    fun pause() {
        paused = true
        player?.takeIf { it.isPlaying }?.pause()
    }

    fun resume() {
        paused = false
        val p = player
        if (p != null) p.start() else apply()
    }

    fun release() {
        player?.release()
        player = null
        current = null
    }

    private fun apply() {
        val target = wanted.takeIf { enabled }
        if (target == current && (player != null || target == null)) return
        player?.let { fadeOut(it) }
        player = null
        current = target
        if (target == null || paused) return
        player = try {
            MediaPlayer.create(context, target.res, gameAudio, 0)?.apply {
                isLooping = true
                setVolume(0f, 0f)
                start()
            }
        } catch (_: Exception) {
            null
        }
        player?.let { fadeIn(it) }
    }

    private fun fade(p: MediaPlayer, from: Float, to: Float, ms: Long, end: (() -> Unit)? = null) {
        ValueAnimator.ofFloat(from, to).apply {
            duration = ms
            addUpdateListener { v -> runCatching { (v.animatedValue as Float).let { p.setVolume(it, it) } } }
            if (end != null) addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = end()
            })
            start()
        }
    }

    private fun fadeIn(p: MediaPlayer) = fade(p, 0f, VOLUME, 900)

    private fun fadeOut(p: MediaPlayer) = fade(p, VOLUME, 0f, 500) { runCatching { p.release() } }

    private companion object {
        const val VOLUME = 0.55f
    }
}
