package com.example.renderer

import com.example.audio.AudioAnalysisFrame
import com.example.model.AudioMapping
import com.example.model.AudioSignalSource
import com.example.model.Camera25DConfig
import com.example.model.KeyframeEasing
import com.example.model.KeyframeProperty
import com.example.model.PropertyKeyframe
import com.example.model.ResponseCurveType
import com.example.model.SceneLayer
import com.example.model.VisualTargetProperty
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

data class EvaluatedLayerState(
    val opacity: Float,
    val xNorm: Float,
    val yNorm: Float,
    val zDepth: Float,
    val scaleX: Float,
    val scaleY: Float,
    val rotationDeg: Float,
    val glowIntensity: Float,
    val blurRadius: Float,
    val colorIntensity: Float,
    val particleEmission: Float,
    val particleSpeed: Float,
    val waveAmplitude: Float,
    val spectrumHeight: Float,
    val ringRadius: Float
)

data class EvaluatedCameraState(
    val zoom: Float,
    val tiltDeg: Float,
    val panX: Float,
    val panY: Float,
    val depthStrength: Float
)

class AudioReactiveEvaluator {

    private val smoothedMappingSignals = HashMap<String, Float>()

    fun reset() {
        smoothedMappingSignals.clear()
    }

    fun evaluateCamera(
        base: Camera25DConfig,
        mappings: List<AudioMapping>,
        frame: AudioAnalysisFrame,
        reducedMotion: Boolean,
        deltaMs: Float
    ): EvaluatedCameraState {
        var zoom = base.zoom
        var tilt = base.tiltDeg
        val motionScale = if (reducedMotion) 0.25f else 1f

        for (m in mappings) {
            if (!m.enabled) continue
            if (m.targetProperty != VisualTargetProperty.CAMERA_ZOOM &&
                m.targetProperty != VisualTargetProperty.CAMERA_TILT
            ) continue
            val valOut = computeMappingOutput(m, frame, deltaMs)
            when (m.targetProperty) {
                VisualTargetProperty.CAMERA_ZOOM -> zoom = 1f + (valOut - 1f) * motionScale
                VisualTargetProperty.CAMERA_TILT -> tilt += valOut * motionScale
            }
        }
        return EvaluatedCameraState(
            zoom = zoom.coerceIn(0.4f, 2.5f),
            tiltDeg = tilt.coerceIn(-45f, 45f),
            panX = base.panX,
            panY = base.panY,
            depthStrength = if (reducedMotion) base.depthStrength * 0.35f else base.depthStrength
        )
    }

    fun evaluateLayer(
        layer: SceneLayer,
        mappings: List<AudioMapping>,
        frame: AudioAnalysisFrame,
        timeMs: Long,
        reducedMotion: Boolean,
        deltaMs: Float
    ): EvaluatedLayerState {
        var opacity = interpolateKeyframes(layer.keyframes, KeyframeProperty.OPACITY, timeMs, layer.opacity)
        var xNorm = interpolateKeyframes(layer.keyframes, KeyframeProperty.POSITION_X, timeMs, layer.transform.x)
        var yNorm = interpolateKeyframes(layer.keyframes, KeyframeProperty.POSITION_Y, timeMs, layer.transform.y)
        var zDepth = interpolateKeyframes(layer.keyframes, KeyframeProperty.Z_DEPTH, timeMs, layer.zDepth)
        val kfScale = interpolateKeyframes(layer.keyframes, KeyframeProperty.SCALE, timeMs, 1f)
        var scaleX = layer.transform.scaleX * kfScale
        var scaleY = layer.transform.scaleY * kfScale
        var rotationDeg = interpolateKeyframes(layer.keyframes, KeyframeProperty.ROTATION, timeMs, layer.transform.rotationDeg)
        var glow = layer.style.glowIntensity
        var blur = layer.style.blurRadius
        var colorIntensity = 1f
        var particleEmission = 1f
        var particleSpeed = layer.style.speed
        var waveAmplitude = 1f
        var spectrumHeight = 1f
        var ringRadius = 1f

        if (layer.style.audioReactivityEnabled) {
            val motionFactor = if (reducedMotion) 0.3f else 1f
            val sens = layer.style.frequencySensitivity

            for (m in mappings) {
                if (!m.enabled || m.targetLayerId != layer.id) continue
                val out = computeMappingOutput(m, frame, deltaMs, sens)
                when (m.targetProperty) {
                    VisualTargetProperty.SCALE -> {
                        val delta = (out - 1f) * motionFactor
                        scaleX *= (1f + delta)
                        scaleY *= (1f + delta)
                    }
                    VisualTargetProperty.SCALE_X -> scaleX *= (1f + (out - 1f) * motionFactor)
                    VisualTargetProperty.SCALE_Y -> scaleY *= (1f + (out - 1f) * motionFactor)
                    VisualTargetProperty.POSITION_X -> xNorm += out * motionFactor
                    VisualTargetProperty.POSITION_Y -> yNorm += out * motionFactor
                    VisualTargetProperty.POSITION_Z -> zDepth += out * motionFactor
                    VisualTargetProperty.ROTATION -> rotationDeg += out * motionFactor
                    VisualTargetProperty.OPACITY -> opacity = out.coerceIn(0f, 1f)
                    VisualTargetProperty.GLOW -> glow = out.coerceIn(0f, 2f)
                    VisualTargetProperty.BLUR -> blur = out.coerceAtLeast(0f)
                    VisualTargetProperty.COLOR_INTENSITY -> colorIntensity = out.coerceIn(0.2f, 2f)
                    VisualTargetProperty.PARTICLE_EMISSION -> particleEmission = out.coerceIn(0.1f, 3f)
                    VisualTargetProperty.PARTICLE_SPEED -> particleSpeed = out.coerceIn(0.1f, 4f)
                    VisualTargetProperty.WAVE_AMPLITUDE -> waveAmplitude = out.coerceIn(0.1f, 3f)
                    VisualTargetProperty.SPECTRUM_HEIGHT -> spectrumHeight = out.coerceIn(0.1f, 3f)
                    VisualTargetProperty.RING_RADIUS -> ringRadius = out.coerceIn(0.2f, 2.5f)
                    else -> Unit
                }
            }
        }

        return EvaluatedLayerState(
            opacity = opacity.coerceIn(0f, 1f),
            xNorm = xNorm.coerceIn(-0.5f, 1.5f),
            yNorm = yNorm.coerceIn(-0.5f, 1.5f),
            zDepth = zDepth.coerceIn(-1.5f, 1.5f),
            scaleX = scaleX.coerceIn(0.05f, 5f),
            scaleY = scaleY.coerceIn(0.05f, 5f),
            rotationDeg = rotationDeg,
            glowIntensity = glow,
            blurRadius = blur,
            colorIntensity = colorIntensity,
            particleEmission = particleEmission,
            particleSpeed = particleSpeed,
            waveAmplitude = waveAmplitude,
            spectrumHeight = spectrumHeight,
            ringRadius = ringRadius
        )
    }

    private fun computeMappingOutput(
        m: AudioMapping,
        frame: AudioAnalysisFrame,
        deltaMs: Float,
        layerSensitivity: Float = 1f
    ): Float {
        var signal = extractSignal(m.source, frame) * m.sensitivity * layerSensitivity

        if (signal < m.deadZone) {
            signal = 0f
        } else if (m.threshold > 0f && signal < m.threshold) {
            signal *= 0.25f
        }
        signal = signal.coerceIn(0f, 1.4f)

        val prev = smoothedMappingSignals[m.id] ?: 0f
        val coeff = if (signal > prev) {
            exp(-deltaMs / m.attackMs.coerceAtLeast(1f))
        } else {
            exp(-deltaMs / m.releaseMs.coerceAtLeast(1f))
        }
        val smoothed = (prev * coeff + signal * (1f - coeff)).coerceIn(0f, 1.4f)
        smoothedMappingSignals[m.id] = smoothed

        var norm = smoothed.coerceIn(0f, 1f)
        if (m.inverted) norm = 1f - norm

        val curved = applyCurve(norm, m.curve)
        val mapped = m.minValue + (m.maxValue - m.minValue) * curved
        return if (m.clamped) {
            val lo = min(m.minValue, m.maxValue)
            val hi = max(m.minValue, m.maxValue)
            mapped.coerceIn(lo, hi)
        } else {
            mapped
        }
    }

    private fun extractSignal(source: AudioSignalSource, f: AudioAnalysisFrame): Float {
        return when (source) {
            AudioSignalSource.OVERALL_AMPLITUDE -> (f.rms * 0.7f + f.peak * 0.3f)
            AudioSignalSource.RMS -> f.rms
            AudioSignalSource.PEAK -> f.peak
            AudioSignalSource.SUB_BASS -> f.getBand("sub_bass")
            AudioSignalSource.BASS -> f.getBand("bass")
            AudioSignalSource.LOW_MID -> f.getBand("low_mid")
            AudioSignalSource.MID -> f.getBand("mid")
            AudioSignalSource.HIGH_MID -> f.getBand("high_mid")
            AudioSignalSource.PRESENCE -> f.getBand("presence")
            AudioSignalSource.TREBLE -> f.getBand("treble")
            AudioSignalSource.AIR -> f.getBand("air")
            AudioSignalSource.SPECTRAL_FLUX -> f.spectralFlux
            AudioSignalSource.BEAT_EVENT -> f.beatEvent
            AudioSignalSource.BEAT_STRENGTH -> f.beatStrength
            AudioSignalSource.BPM_PHASE -> 0.5f + 0.5f * sin(f.bpmPhase * Math.PI * 2.0).toFloat()
            AudioSignalSource.WAVEFORM_MAGNITUDE -> {
                if (f.waveformSamples.isEmpty()) 0f
                else f.waveformSamples.maxOf { kotlin.math.abs(it) }
            }
        }
    }

    private fun applyCurve(x: Float, curve: ResponseCurveType): Float {
        val t = x.coerceIn(0f, 1f)
        return when (curve) {
            ResponseCurveType.LINEAR -> t
            ResponseCurveType.EXPONENTIAL -> t.pow(2.1f)
            ResponseCurveType.LOGARITHMIC -> (ln(1f + t * 9f) / ln(10f))
            ResponseCurveType.S_CURVE -> t * t * (3f - 2f * t)
            ResponseCurveType.STEP -> if (t >= 0.45f) 1f else 0f
        }
    }

    fun interpolateKeyframes(
        keyframes: List<PropertyKeyframe>,
        property: KeyframeProperty,
        timeMs: Long,
        defaultValue: Float
    ): Float {
        if (keyframes.isEmpty()) return defaultValue

        var earliest: PropertyKeyframe? = null
        var latest: PropertyKeyframe? = null
        var before: PropertyKeyframe? = null
        var after: PropertyKeyframe? = null

        for (i in keyframes.indices) {
            val k = keyframes[i]
            if (k.property != property) continue
            if (earliest == null || k.timeMs < earliest.timeMs) earliest = k
            if (latest == null || k.timeMs > latest.timeMs) latest = k
            if (k.timeMs <= timeMs && (before == null || k.timeMs > before.timeMs)) {
                before = k
            }
            if (k.timeMs >= timeMs && (after == null || k.timeMs < after.timeMs)) {
                after = k
            }
        }

        if (earliest == null || latest == null) return defaultValue
        if (timeMs <= earliest.timeMs) return earliest.value
        if (timeMs >= latest.timeMs) return latest.value

        val k0 = before ?: earliest
        val k1 = after ?: latest
        if (k0.timeMs >= k1.timeMs) return k0.value

        val span = (k1.timeMs - k0.timeMs).coerceAtLeast(1L).toFloat()
        val rawT = ((timeMs - k0.timeMs).toFloat() / span).coerceIn(0f, 1f)
        val eased = when (k0.easing) {
            KeyframeEasing.LINEAR -> rawT
            KeyframeEasing.EASE_IN -> rawT * rawT
            KeyframeEasing.EASE_OUT -> 1f - (1f - rawT) * (1f - rawT)
            KeyframeEasing.EASE_IN_OUT -> rawT * rawT * (3f - 2f * rawT)
            KeyframeEasing.STEP -> 0f
        }
        return k0.value + (k1.value - k0.value) * eased
    }
}
