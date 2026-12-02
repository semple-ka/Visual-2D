package com.example.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import com.example.audio.AudioAnalysisFrame
import com.example.audio.AudioDspProcessor
import com.example.audio.FftAnalyzer
import com.example.audio.ProcessedPcmAudio
import com.example.model.ExportConfig
import com.example.model.ExportTarget
import com.example.model.ProjectDocument
import com.example.model.VideoContainer
import com.example.renderer.AudioReactiveEvaluator
import com.example.renderer.CompositionRenderer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

class VideoExporter(
    private val dspProcessor: AudioDspProcessor = AudioDspProcessor(),
    private val context: Context? = null
) {
    fun exportVideo(
        project: ProjectDocument,
        sourcePcm: ProcessedPcmAudio?,
        beatTimestampsMs: List<Long>,
        exportConfig: ExportConfig,
        outputFile: File,
        onStageAndProgress: (stage: String, progress: Float) -> Unit,
        isCancelled: () -> Boolean
    ) {
        val (rawW, rawH) = exportConfig.resolvedVideoDimensions()
        val width = (rawW / 2) * 2
        val height = (rawH / 2) * 2
        val fps = exportConfig.fps.coerceIn(15, 60)
        val durationMs = project.durationMs.coerceAtLeast(1000L)
        val totalFrames = ((durationMs * fps) / 1000L).toInt().coerceAtLeast(1)

        // Check OOM headroom before enabling 2x supersampling (Ultra tier)
        val rt = Runtime.getRuntime()
        val freeHeap = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())
        val req2xBytes = (width.toLong() * 2L) * (height.toLong() * 2L) * 4L
        val ssFactor = if (exportConfig.supersampleFactor() > 1 && freeHeap > req2xBytes * 3L) 2 else 1
        val renderW = width * ssFactor
        val renderH = height * ssFactor

        val processedAudio = if (exportConfig.target == ExportTarget.VIDEO_WITH_AUDIO && sourcePcm != null && sourcePcm.frameCount > 0) {
            onStageAndProgress("Menyiapkan audio...", 0.05f)
            val audioCfg = if (exportConfig.includeProcessedAudio) {
                project.audioProcessing.copy(
                    fadeOutMs = maxOf(project.audioProcessing.fadeOutMs, exportConfig.endingFadeMs)
                )
            } else {
                com.example.model.AudioProcessingConfig(
                    trimStartMs = project.audioProcessing.trimStartMs,
                    trimEndMs = project.audioProcessing.trimEndMs,
                    fadeOutMs = exportConfig.endingFadeMs
                )
            }
            dspProcessor.applyProcessing(
                source = sourcePcm,
                config = audioCfg,
                targetSampleRate = sourcePcm.sampleRate.coerceIn(22050, 48000),
                targetChannels = sourcePcm.channels.coerceIn(1, 2)
            ).takeIf { it.frameCount > 0 }
        } else null

        val videoMime = exportConfig.videoCodec.mimeType
        val videoFormat = MediaFormat.createVideoFormat(videoMime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, exportConfig.targetVideoBitrateBps())
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                setInteger(MediaFormat.KEY_PRIORITY, 0)
            }
        }

        val muxerFormat = if (exportConfig.container == VideoContainer.WEBM) {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
        } else {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
        }

        val videoEncoder = createPreferredVideoEncoder(videoMime, exportConfig.preferSoftwareEncoder)
        var audioEncoder: MediaCodec? = null
        val muxer = MediaMuxer(outputFile.absolutePath, muxerFormat)
        var inputSurface: Surface? = null
        var eglFeeder: EglBitmapSurfaceFeeder? = null
        var frameBitmap: Bitmap? = null
        var muxerStarted = false
        var videoTrackIndex = -1
        var audioTrackIndex = -1

        val renderer = CompositionRenderer(AudioReactiveEvaluator(), context)
        val fftAnalyzer = FftAnalyzer()
        val analysisPcm = processedAudio ?: sourcePcm
        val pendingVideoSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
        val pendingAudioSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()

        try {
            videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = videoEncoder.createInputSurface()
            videoEncoder.start()

            eglFeeder = EglBitmapSurfaceFeeder(inputSurface, width, height, renderW, renderH)
            val neededBytes = renderW.toLong() * renderH.toLong() * 4L
            val curFreeHeap = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())
            if (curFreeHeap < neededBytes * 2L) {
                System.gc()
            }
            frameBitmap = try {
                Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
            } catch (oom: OutOfMemoryError) {
                throw IllegalStateException(
                    "Memori tidak cukup untuk buffer ${renderW}x${renderH}. Turunkan resolusi ke 720p atau 1080p.",
                    oom
                )
            }
            val bitmapCanvas = Canvas(frameBitmap)

            if (processedAudio != null) {
                val audioMime = if (exportConfig.container == VideoContainer.WEBM) "audio/opus" else MediaFormat.MIMETYPE_AUDIO_AAC
                val aFmt = MediaFormat.createAudioFormat(audioMime, processedAudio.sampleRate, processedAudio.channels).apply {
                    setInteger(MediaFormat.KEY_BIT_RATE, exportConfig.aacBitrateKbps * 1000)
                    if (audioMime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    }
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                audioEncoder = MediaCodec.createEncoderByType(audioMime).apply {
                    configure(aFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }
            }

            val videoInfo = MediaCodec.BufferInfo()
            val audioInfo = MediaCodec.BufferInfo()
            var videoEos = false
            var audioEos = (audioEncoder == null)
            var lastVideoPtsUs = -1L
            var lastAudioPtsUs = -1L

            var audioFrameCursor = 0
            var audioSamplesFed = 0L
            var audioInputDone = (audioEncoder == null)
            val audioChunkFrames = 1024
            val audioChunkShorts = ShortArray(audioChunkFrames * (processedAudio?.channels ?: 2).coerceIn(1, 2))

            var prevAnalysisFrame: AudioAnalysisFrame? = null
            val frameDurationMs = 1000f / fps.toFloat()

            fun feedAudioInputs(maxChunks: Int) {
                val aEnc = audioEncoder ?: return
                val pAudio = processedAudio ?: return
                var fedCount = 0
                while (!audioInputDone && fedCount < maxChunks) {
                    val inIdx = aEnc.dequeueInputBuffer(0)
                    if (inIdx < 0) break
                    fedCount++
                    val inBuf = aEnc.getInputBuffer(inIdx) ?: break
                    inBuf.clear()
                    inBuf.order(ByteOrder.LITTLE_ENDIAN)
                    val sr = pAudio.sampleRate
                    val ch = pAudio.channels.coerceIn(1, 2)
                    if (audioFrameCursor >= pAudio.frameCount) {
                        aEnc.queueInputBuffer(inIdx, 0, 0, (audioSamplesFed * 1_000_000L) / sr, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        audioInputDone = true
                    } else {
                        val framesToCopy = minOf(audioChunkFrames, pAudio.frameCount - audioFrameCursor, (inBuf.remaining() / 2) / ch)
                        val count = pAudio.writeInterleavedShortsChunk(audioFrameCursor, framesToCopy, ch, audioChunkShorts)
                        for (i in 0 until count) inBuf.putShort(audioChunkShorts[i])
                        aEnc.queueInputBuffer(inIdx, 0, count * 2, (audioSamplesFed * 1_000_000L) / sr, 0)
                        audioFrameCursor += framesToCopy
                        audioSamplesFed += framesToCopy
                    }
                }
            }

            fun drainEncoders(endOfStream: Boolean) {
                var loop = true
                var iter = 0
                while (loop && iter++ < 200) {
                    loop = false

                    if (!videoEos) {
                        val vIdx = videoEncoder.dequeueOutputBuffer(videoInfo, if (endOfStream) 10_000 else 0)
                        when {
                            vIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                videoTrackIndex = muxer.addTrack(videoEncoder.outputFormat)
                                if ((audioEncoder == null || audioTrackIndex >= 0) && !muxerStarted) {
                                    muxer.start()
                                    muxerStarted = true
                                    flushPending(muxer, videoTrackIndex, pendingVideoSamples)
                                    flushPending(muxer, audioTrackIndex, pendingAudioSamples)
                                }
                                loop = true
                            }
                            vIdx >= 0 -> {
                                val buf = videoEncoder.getOutputBuffer(vIdx)
                                if (buf != null && (videoInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && videoInfo.size > 0) {
                                    if (videoInfo.presentationTimeUs <= lastVideoPtsUs) {
                                        videoInfo.presentationTimeUs = lastVideoPtsUs + 1L
                                    }
                                    lastVideoPtsUs = videoInfo.presentationTimeUs
                                    buf.position(videoInfo.offset)
                                    buf.limit(videoInfo.offset + videoInfo.size)
                                    if (muxerStarted) {
                                        muxer.writeSampleData(videoTrackIndex, buf, videoInfo)
                                    } else if (pendingVideoSamples.size < 240) {
                                        val copy = ByteArray(videoInfo.size)
                                        buf.get(copy)
                                        val ci = MediaCodec.BufferInfo().apply {
                                            set(0, copy.size, videoInfo.presentationTimeUs, videoInfo.flags)
                                        }
                                        pendingVideoSamples.add(copy to ci)
                                    }
                                }
                                videoEncoder.releaseOutputBuffer(vIdx, false)
                                if ((videoInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    videoEos = true
                                }
                                loop = true
                            }
                        }
                    }

                    val aEnc = audioEncoder
                    if (aEnc != null && !audioEos) {
                        feedAudioInputs(if (!muxerStarted) 8 else 4)
                        val aIdx = aEnc.dequeueOutputBuffer(audioInfo, if (endOfStream || (!muxerStarted && audioTrackIndex < 0)) 4_000 else 0)
                        when {
                            aIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                audioTrackIndex = muxer.addTrack(aEnc.outputFormat)
                                if (videoTrackIndex >= 0 && !muxerStarted) {
                                    muxer.start()
                                    muxerStarted = true
                                    flushPending(muxer, videoTrackIndex, pendingVideoSamples)
                                    flushPending(muxer, audioTrackIndex, pendingAudioSamples)
                                }
                                loop = true
                            }
                            aIdx >= 0 -> {
                                val buf = aEnc.getOutputBuffer(aIdx)
                                if (buf != null && (audioInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && audioInfo.size > 0) {
                                    if (audioInfo.presentationTimeUs <= lastAudioPtsUs) {
                                        audioInfo.presentationTimeUs = lastAudioPtsUs + 1L
                                    }
                                    lastAudioPtsUs = audioInfo.presentationTimeUs
                                    buf.position(audioInfo.offset)
                                    buf.limit(audioInfo.offset + audioInfo.size)
                                    if (muxerStarted) {
                                        muxer.writeSampleData(audioTrackIndex, buf, audioInfo)
                                    } else if (pendingAudioSamples.size < 240) {
                                        val copy = ByteArray(audioInfo.size)
                                        buf.get(copy)
                                        val ci = MediaCodec.BufferInfo().apply {
                                            set(0, copy.size, audioInfo.presentationTimeUs, audioInfo.flags)
                                        }
                                        pendingAudioSamples.add(copy to ci)
                                    }
                                }
                                aEnc.releaseOutputBuffer(aIdx, false)
                                if ((audioInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    audioEos = true
                                }
                                loop = true
                            }
                        }
                    }
                }
            }

            if (audioEncoder != null) {
                feedAudioInputs(8)
                drainEncoders(endOfStream = false)
            }
            var lastProgressBucket = -1

            for (frameIdx in 0 until totalFrames) {
                if (isCancelled()) error("Export cancelled")

                val timeMs = (frameIdx * 1000L) / fps
                val analysisFrame = fftAnalyzer.analyzeFrameAtTimeMs(
                    pcm = analysisPcm,
                    timeMs = timeMs,
                    settings = project.analysisSettings,
                    bpm = project.bpmConfig.activeBpm,
                    beatTimestampsMs = beatTimestampsMs,
                    previousFrame = prevAnalysisFrame,
                    deltaTimeMs = frameDurationMs
                )
                prevAnalysisFrame = analysisFrame

                renderer.renderComposition(
                    canvas = bitmapCanvas,
                    width = renderW,
                    height = renderH,
                    project = project,
                    frame = analysisFrame,
                    timeMs = timeMs,
                    selectedLayerId = null,
                    showSelectionOverlay = false,
                    isExportMode = true,
                    deltaMs = frameDurationMs,
                    beatTimestampsMs = beatTimestampsMs
                )

                val ptsNs = (frameIdx.toLong() * 1_000_000_000L) / fps
                eglFeeder.submitBitmapFrame(frameBitmap, ptsNs)

                drainEncoders(endOfStream = false)
                val progressBucket = ((frameIdx + 1) * 100) / totalFrames
                if (progressBucket != lastProgressBucket) {
                    lastProgressBucket = progressBucket
                    onStageAndProgress("Merender frame...", 0.08f + (frameIdx + 1).toFloat() / totalFrames * 0.84f)
                }
            }

            onStageAndProgress("Muxing", 0.94f)
            videoEncoder.signalEndOfInputStream()
            var safety = 0
            while ((!videoEos || !audioEos) && safety++ < 2500) {
                if (isCancelled()) error("Export cancelled")
                drainEncoders(endOfStream = true)
            }
            onStageAndProgress("Muxing", 0.98f)
        } finally {
            pendingVideoSamples.clear()
            pendingAudioSamples.clear()
            renderer.release()
            runCatching { frameBitmap?.recycle() }
            runCatching { eglFeeder?.release() }
            runCatching { inputSurface?.release() }
            runCatching { videoEncoder.stop() }
            runCatching { videoEncoder.release() }
            runCatching { audioEncoder?.stop() }
            runCatching { audioEncoder?.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun flushPending(
        muxer: MediaMuxer,
        trackIndex: Int,
        list: MutableList<Pair<ByteArray, MediaCodec.BufferInfo>>
    ) {
        if (trackIndex < 0) return
        for ((bytes, info) in list) {
            muxer.writeSampleData(trackIndex, ByteBuffer.wrap(bytes), info)
        }
        list.clear()
    }

    private fun createPreferredVideoEncoder(mime: String, preferSoftware: Boolean): MediaCodec {
        if (preferSoftware) {
            val infos = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
            val sw = infos.firstOrNull { info ->
                info.isEncoder &&
                    info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) !info.isHardwareAccelerated
                    else info.name.startsWith("c2.android.", true) || info.name.startsWith("OMX.google.", true))
            }
            if (sw != null) {
                runCatching { return MediaCodec.createByCodecName(sw.name) }
            }
        }
        return MediaCodec.createEncoderByType(mime)
    }
}

/**
 * Feeds Bitmap frames onto MediaCodec's input Surface with exact deterministic
 * presentation timestamps via EGL14 + EGLExt.eglPresentationTimeANDROID and optional 4-tap GPU downscale.
 */
private class EglBitmapSurfaceFeeder(
    surface: Surface,
    private val width: Int,
    private val height: Int,
    private val sourceWidth: Int = width,
    private val sourceHeight: Int = height
) {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var textureId = 0
    private var textureInitialized = false
    private var posAttr = 0
    private var uvAttr = 0
    private var texUniform = 0

    private var texelUniform = 0
    private val isSupersampled = sourceWidth > width && sourceHeight > height

    private val quadVertices: FloatBuffer = ByteBuffer.allocateDirect(16 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            // x, y, u, v (triangle strip, upright mapping for Android Bitmap)
            put(
                floatArrayOf(
                    -1f, -1f, 0f, 1f,
                    1f, -1f, 1f, 1f,
                    -1f, 1f, 0f, 0f,
                    1f, 1f, 1f, 0f
                )
            )
            position(0)
        }

    init {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "Unable to get EGL14 display" }

        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "Unable to initialize EGL14" }

        val attribList = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        val foundRecordable = EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0) && numConfigs[0] > 0
        if (!foundRecordable) {
            val fallbackAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )
            check(EGL14.eglChooseConfig(eglDisplay, fallbackAttribs, 0, configs, 0, 1, numConfigs, 0) && numConfigs[0] > 0) {
                "No EGLConfig found for MediaCodec Surface"
            }
        }

        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "Failed to create EGLContext" }

        val surfAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, surfAttribs, 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "Failed to create EGLSurface" }

        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "eglMakeCurrent failed" }
        setupGlPipeline()
    }

    private fun setupGlPipeline() {
        val vs = compileShader(
            GLES20.GL_VERTEX_SHADER,
            """
            attribute vec2 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() {
                vUv = aUv;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
            """.trimIndent()
        )
        val fragSrc = if (isSupersampled) {
            """
            precision mediump float;
            varying vec2 vUv;
            uniform sampler2D uTex;
            uniform vec2 uTexel;
            void main() {
                vec4 c0 = texture2D(uTex, vUv + vec2(-0.5, -0.5) * uTexel);
                vec4 c1 = texture2D(uTex, vUv + vec2( 0.5, -0.5) * uTexel);
                vec4 c2 = texture2D(uTex, vUv + vec2(-0.5,  0.5) * uTexel);
                vec4 c3 = texture2D(uTex, vUv + vec2( 0.5,  0.5) * uTexel);
                gl_FragColor = (c0 + c1 + c2 + c3) * 0.25;
            }
            """.trimIndent()
        } else {
            """
            precision mediump float;
            varying vec2 vUv;
            uniform sampler2D uTex;
            void main() {
                gl_FragColor = texture2D(uTex, vUv);
            }
            """.trimIndent()
        }
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linkStatus[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            program = 0
            error("EGL program link failed: $log")
        }

        posAttr = GLES20.glGetAttribLocation(program, "aPos")
        uvAttr = GLES20.glGetAttribLocation(program, "aUv")
        texUniform = GLES20.glGetUniformLocation(program, "uTex")
        if (isSupersampled) {
            texelUniform = GLES20.glGetUniformLocation(program, "uTexel")
        }

        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        textureId = tex[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    fun submitBitmapFrame(bitmap: Bitmap, presentationTimeNs: Long) {
        EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
        GLES20.glViewport(0, 0, width, height)
        GLES20.glUseProgram(program)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        if (!textureInitialized) {
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
            textureInitialized = true
        } else {
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap)
        }
        GLES20.glUniform1i(texUniform, 0)
        if (isSupersampled && texelUniform >= 0) {
            GLES20.glUniform2f(texelUniform, 1f / sourceWidth.toFloat(), 1f / sourceHeight.toFloat())
        }

        quadVertices.position(0)
        GLES20.glEnableVertexAttribArray(posAttr)
        GLES20.glVertexAttribPointer(posAttr, 2, GLES20.GL_FLOAT, false, 16, quadVertices)

        quadVertices.position(2)
        GLES20.glEnableVertexAttribArray(uvAttr)
        GLES20.glVertexAttribPointer(uvAttr, 2, GLES20.GL_FLOAT, false, 16, quadVertices)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, presentationTimeNs)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    fun release() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (textureId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(textureId), 0)
                textureId = 0
            }
            if (program != 0) {
                GLES20.glDeleteProgram(program)
                program = 0
            }
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            error("EGL shader compile failed ($type): $log")
        }
        return shader
    }

    companion object {
        private const val EGL_RECORDABLE_ANDROID = 0x3142
    }
}
