package com.dstresdf

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem

object Audio  {
    fun readWav(file: File): ShortArray {
        AudioSystem.getAudioInputStream(file).use { inputStream ->
            val format = inputStream.format
            require(format.sampleSizeInBits == 16) { "Only 16-bit WAV files are supported" }
            require(format.channels == 1) { "Only mono WAV files are supported" }
            require(format.sampleRate == 8000f) {
                "Only 8000 Hz audio is supported"
            }
            require(format.encoding == AudioFormat.Encoding.PCM_SIGNED) {
                "Only signed PCM is supported"
            }
            require(!format.isBigEndian) {
                "Only little-endian PCM is supported"
            }
            val bytes = inputStream.readAllBytes()
            val samples = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
                .get(samples)
            return samples
        }
    }
}