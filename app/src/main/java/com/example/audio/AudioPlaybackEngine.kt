package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class AudioPlaybackEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val trackLock = Any()
    private var playbackJob: Job? = null
    private val playbackSessionId = AtomicLong(0L)

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var currentPcm: ProcessedPcmAudio? = null
    private val frameCursor = AtomicInteger(0)
    private val isPlayingFlag = AtomicBoolean(false)
    private val loopEnabled = AtomicBoolean(true)
    private val mutedFlag = AtomicBoolean(false)
    private val playbackSpeed = AtomicLong(java.lang.Float.floatToRawIntBits(1.0f).toLong())
    private val volumeGain = AtomicLong(java.lang.Float.floatToRawIntBits(1.0f).toLong())

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(30_000L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    fun loadAudio(pcm: ProcessedPcmAudio) {
        stop()
        currentPcm = pcm
        _durationMs.value = pcm.durationMs.coerceAtLeast(1000L)
        frameCursor.set(0)
        _positionMs.value = 0L
    }

    fun clearAudio() {
        stop()
        currentPcm = null
        _durationMs.value = 30_000L
        _positionMs.value = 0L
    }

    fun setTimelineDurationFallback(durationMs: Long) {
        if (currentPcm == null) {
            _durationMs.value = durationMs.coerceAtLeast(1000L)
        }
    }

    fun setLoop(loop: Boolean) {
        loopEnabled.set(loop)
    }

    fun setMuted(muted: Boolean) {
        mutedFlag.set(muted)
        synchronized(trackLock) {
            runCatching { audioTrack?.setVolume(if (muted) 0f else getVolume()) }
        }
    }

    fun setVolume(volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        volumeGain.set(java.lang.Float.floatToRawIntBits(v).toLong())
        if (!mutedFlag.get()) {
            synchronized(trackLock) {
                runCatching { audioTrack?.setVolume(v) }
            }
        }
    }

    private fun getVolume(): Float = java.lang.Float.intBitsToFloat(volumeGain.get().toInt())

    fun setSpeed(speed: Float) {
        val s = speed.coerceIn(0.5f, 2.0f)
        playbackSpeed.set(java.lang.Float.floatToRawIntBits(s).toLong())
        val pcm = currentPcm ?: return
        synchronized(trackLock) {
            val track = audioTrack ?: return
            runCatching {
                track.playbackRate = (pcm.sampleRate * s).toInt().coerceIn(8000, 192000)
            }
        }
    }

    private fun getSpeed(): Float = java.lang.Float.intBitsToFloat(playbackSpeed.get().toInt())

    fun play() {
        if (isPlayingFlag.getAndSet(true)) return
        _isPlaying.value = true
        val pcm = currentPcm
        if (pcm == null || pcm.frameCount <= 0) {
            startSilentTimelineClock()
            return
        }
        startPcmAudioTrack(pcm)
    }

    fun pause() {
        playbackSessionId.incrementAndGet()
        isPlayingFlag.set(false)
        _isPlaying.value = false
        playbackJob?.cancel()
        playbackJob = null
        releaseTrack()
    }

    fun stop() {
        pause()
        frameCursor.set(0)
        _positionMs.value = 0L
    }

    fun seekToMs(targetMs: Long) {
        val dur = _durationMs.value.coerceAtLeast(1L)
        val clampedMs = targetMs.coerceIn(0L, dur)
        _positionMs.value = clampedMs
        val pcm = currentPcm
        if (pcm != null && pcm.frameCount > 0) {
            val targetFrame = ((clampedMs / 1000.0) * pcm.sampleRate).toInt().coerceIn(0, pcm.frameCount - 1)
            frameCursor.set(targetFrame)
            if (isPlayingFlag.get()) {
                playbackSessionId.incrementAndGet()
                playbackJob?.cancel()
                releaseTrack()
                startPcmAudioTrack(pcm)
            }
        }
    }

    private fun startSilentTimelineClock() {
        val sessionId = playbackSessionId.incrementAndGet()
        playbackJob?.cancel()
        playbackJob = scope.launch {
            var lastTick = System.nanoTime()
            while (isActive && isPlayingFlag.get() && playbackSessionId.get() == sessionId) {
                delay(16L)
                if (playbackSessionId.get() != sessionId) break
                val now = System.nanoTime()
                val dtMs = ((now - lastTick) / 1_000_000.0 * getSpeed()).toLong()
                lastTick = now
                var next = _positionMs.value + dtMs
                val dur = _durationMs.value.coerceAtLeast(1000L)
                if (next >= dur) {
                    if (loopEnabled.get()) {
                        next %= dur
                    } else {
                        _positionMs.value = dur
                        pause()
                        break
                    }
                }
                _positionMs.value = next
            }
        }
    }

    private fun startPcmAudioTrack(pcm: ProcessedPcmAudio) {
        val sessionId = playbackSessionId.incrementAndGet()
        playbackJob?.cancel()
        playbackJob = scope.launch(Dispatchers.IO) {
            val sr = pcm.sampleRate.coerceIn(8000, 192000)
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(8192)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sr)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull()

            if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
                runCatching { track?.release() }
                if (playbackSessionId.get() == sessionId && isPlayingFlag.get()) {
                    startSilentTimelineClock()
                }
                return@launch
            }

            synchronized(trackLock) {
                if (!isActive || !isPlayingFlag.get() || playbackSessionId.get() != sessionId) {
                    runCatching { track.release() }
                    return@launch
                }
                audioTrack = track
            }

            track.setVolume(if (mutedFlag.get()) 0f else getVolume())
            runCatching {
                track.playbackRate = (sr * getSpeed()).toInt().coerceIn(8000, 192000)
            }
            track.play()

            val startFrame = frameCursor.get().coerceIn(0, pcm.frameCount)
            val chunkFrames = 2048
            val chunkShorts = ShortArray(chunkFrames * 2)

            try {
                while (isActive && isPlayingFlag.get() && playbackSessionId.get() == sessionId) {
                    val curFrame = frameCursor.get()
                    if (curFrame >= pcm.frameCount) {
                        if (loopEnabled.get()) {
                            frameCursor.set(0)
                            continue
                        } else {
                            // Drain buffered tail audio cleanly until sink consumes final frames
                            val drainDeadlineMs = System.currentTimeMillis() + 650L
                            while (isActive && isPlayingFlag.get() && playbackSessionId.get() == sessionId &&
                                System.currentTimeMillis() < drainDeadlineMs
                            ) {
                                val headPos = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                                val playedFrame = startFrame + headPos
                                _positionMs.value = ((playedFrame.coerceAtMost(pcm.frameCount.toLong())) * 1000L) / sr
                                if (playedFrame >= pcm.frameCount.toLong()) break
                                delay(25L)
                            }
                            if (playbackSessionId.get() == sessionId) {
                                _positionMs.value = pcm.durationMs
                                pause()
                            }
                            break
                        }
                    }

                    val framesToWrite = minOf(chunkFrames, pcm.frameCount - curFrame)
                    val shortsToWrite = pcm.writeInterleavedShortsChunk(
                        startFrame = curFrame,
                        frameCountToCopy = framesToWrite,
                        targetChannels = 2,
                        dest = chunkShorts
                    )
                    val writtenShorts = track.write(chunkShorts, 0, shortsToWrite)
                    if (playbackSessionId.get() != sessionId) break
                    if (writtenShorts > 0) {
                        frameCursor.addAndGet(writtenShorts / 2)
                    } else if (writtenShorts < 0) {
                        break
                    }

                    val headPos = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                    val actualFrame = ((startFrame + headPos) % pcm.frameCount.coerceAtLeast(1))
                    _positionMs.value = (actualFrame * 1000L) / sr
                }
            } finally {
                releaseTrack(expected = track)
            }
        }
    }

    private fun releaseTrack(expected: AudioTrack? = null) {
        val t = synchronized(trackLock) {
            val current = audioTrack
            if (expected != null && current !== expected) return
            audioTrack = null
            current
        }
        if (t != null) {
            runCatching {
                if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.pause()
                t.flush()
                t.stop()
                t.release()
            }
        }
    }

    fun release() {
        stop()
        scope.cancel()
    }
}
