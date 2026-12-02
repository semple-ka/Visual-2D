package com.example.export

import com.example.audio.ProcessedPcmAudio
import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.GetAudio
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.LameGlobalFlags
import de.sciss.jump3r.mp3.MPEGMode
import de.sciss.jump3r.mp3.Parse
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.VbrMode
import de.sciss.jump3r.mp3.Version
import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

object Mp3LameEncoder {

    val supportedBitratesKbps = listOf(64, 96, 128, 160, 192, 224, 256, 320)

    private fun createWiredLame(): Pair<Lame, ID3Tag> {
        val lame = Lame()
        val ga = GainAnalysis()
        val bs = BitStream()
        val p = Presets()
        val qupvt = QuantizePVT()
        val qu = Quantize()
        val vbr = VBRTag()
        val ver = Version()
        val id3 = ID3Tag()
        val rv = Reservoir()
        val tak = Takehiro()
        val parse = Parse()
        val gaud = GetAudio()
        val mpg = MPGLib()
        val intf = Interface()
        val common = Common()

        lame.setModules(ga, bs, p, qupvt, qu, vbr, ver, id3, mpg)
        bs.setModules(ga, mpg, ver, vbr)
        id3.setModules(bs, ver)
        p.setModules(lame)
        qu.setModules(bs, rv, qupvt, tak)
        qupvt.setModules(tak, rv, lame.enc.psy)
        rv.setModules(bs)
        tak.setModules(qupvt)
        vbr.setModules(lame, bs, ver)
        gaud.setModules(parse, mpg)
        parse.setModules(ver, id3, p)
        mpg.setModules(intf, common)
        intf.setModules(vbr, common)
        return lame to id3
    }

    fun encodeToMp3(
        pcm: ProcessedPcmAudio,
        outputFile: File,
        bitrateKbps: Int = 320,
        vbrMode: Boolean = false,
        onProgress: (Float) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ) {
        val validBitrate = if (bitrateKbps in supportedBitratesKbps) bitrateKbps else 320
        val channels = pcm.channels.coerceIn(1, 2)
        val sampleRate = pcm.sampleRate.coerceIn(8000, 48000)

        val (lame, id3) = createWiredLame()
        val gf: LameGlobalFlags = lame.lame_init()
        id3.id3tag_init(gf)
        gf.write_id3tag_automatic = false
        gf.in_samplerate = sampleRate
        gf.out_samplerate = sampleRate
        gf.num_channels = channels
        gf.mode = if (channels == 1) MPEGMode.MONO else MPEGMode.JOINT_STEREO
        gf.quality = 2 // High quality LAME preset

        if (vbrMode) {
            gf.VBR = VbrMode.vbr_default
            gf.VBR_q = when {
                validBitrate >= 256 -> 0
                validBitrate >= 192 -> 2
                validBitrate >= 128 -> 4
                else -> 6
            }
            gf.VBR_mean_bitrate_kbps = validBitrate
        } else {
            gf.VBR = VbrMode.vbr_off
            gf.brate = validBitrate
        }

        val initResult = lame.lame_init_params(gf)
        if (initResult < 0) {
            lame.lame_close(gf)
            error("LAME MP3 initialization failed (code $initResult)")
        }

        try {
            val totalFrames = pcm.frameCount
            val chunkSize = 4096
            val leftInts = IntArray(chunkSize)
            val rightInts = IntArray(chunkSize)
            val mp3Buf = ByteArray((1.25 * chunkSize + 7200).toInt())

            BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { out ->
                var offset = 0
                while (offset < totalFrames) {
                    if (isCancelled()) error("Export cancelled")
                    val count = minOf(chunkSize, totalFrames - offset)
                    for (i in 0 until count) {
                        val l = (pcm.left[offset + i].coerceIn(-1f, 1f) * Int.MAX_VALUE.toFloat()).toInt()
                        val r = if (channels == 1) l else (pcm.right[offset + i].coerceIn(-1f, 1f) * Int.MAX_VALUE.toFloat()).toInt()
                        leftInts[i] = l
                        rightInts[i] = r
                    }
                    val encodedBytes = lame.lame_encode_buffer_int(
                        gf,
                        leftInts,
                        rightInts,
                        count,
                        mp3Buf,
                        0,
                        mp3Buf.size
                    )
                    if (encodedBytes < 0) {
                        error("LAME MP3 encode error (code $encodedBytes)")
                    }
                    if (encodedBytes > 0) {
                        out.write(mp3Buf, 0, encodedBytes)
                    }
                    offset += count
                    onProgress((offset.toFloat() / totalFrames.coerceAtLeast(1)) * 0.96f)
                }

                val flushed = lame.lame_encode_flush(gf, mp3Buf, 0, mp3Buf.size)
                if (flushed > 0) {
                    out.write(mp3Buf, 0, flushed)
                }
                out.flush()
                onProgress(1f)
            }
        } finally {
            runCatching {
                lame.lame_close(gf)
            }
        }
    }
}
