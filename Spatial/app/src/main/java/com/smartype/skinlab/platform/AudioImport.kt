package com.smartype.skinlab.platform

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import com.smartype.skinlab.domain.model.KeyClip
import com.smartype.skinlab.domain.usecase.KeyWav
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Decode local files once, on IO. Imported skins never invoke the compressed-audio decoder. */
internal object AudioImport {
    private const val INPUT_MAX = 4 * 1024 * 1024
    val extensions = setOf("wav","mp3","m4a","ogg","oga","flac","aac","opus")
    private val mimeTypes = setOf("audio/mpeg","audio/mp4a-latm","audio/vorbis","audio/opus",
        "audio/flac","audio/raw")

    fun read(source: InputStream): KeyClip {
        val data = source.use {
            val bytes = it.readNBytes(INPUT_MAX+1)
            require(bytes.size in 1..INPUT_MAX) { "请选择不超过 4 MiB 的短音效" }
            bytes
        }
        if (data.size>=36 && data.decodeToString(0,4)=="RIFF" &&
            data.decodeToString(8,12)=="WAVE" && data.decodeToString(12,16)=="fmt " &&
            data[20].toInt()==1 && data[21].toInt()==0 && data[34].toInt()==16) return KeyWav.read(data)
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(object : MediaDataSource() {
                override fun getSize() = data.size.toLong()
                override fun close() = Unit
                override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                    if (size==0) return 0
                    if (position<0 || position>=data.size) return -1
                    val n = minOf(size,data.size-position.toInt())
                    data.copyInto(buffer,offset,position.toInt(),position.toInt()+n)
                    return n
                }
            })
            require(extractor.trackCount==1) { "请选单条音频文件" }
            val input = extractor.getTrackFormat(0)
            val mime = input.getString(MediaFormat.KEY_MIME)
            require(mime!=null && mime in mimeTypes) { "请选择 WAV、MP3、M4A、OGG 或 FLAC 短音效" }
            require(input.getInteger(MediaFormat.KEY_CHANNEL_COUNT) in 1..2 &&
                input.getInteger(MediaFormat.KEY_SAMPLE_RATE) in 8000..48000) { "需要 8–48 kHz 的单声道或双声道音效" }
            if (input.containsKey(MediaFormat.KEY_DURATION))
                require(input.getLong(MediaFormat.KEY_DURATION) <= 3_100_000) { "每段键音最长 3 秒" }
            extractor.selectTrack(0)
            input.setInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(input,null,null,0)
                codec.start()
                return decode(extractor,codec)
            } finally { codec.release() }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (_: Exception) {
            throw IllegalArgumentException("无法解码音效，请换用 PCM 16 位 WAV")
        } finally { extractor.release() }
    }

    private fun decode(source: MediaExtractor, codec: MediaCodec): KeyClip {
        val info=MediaCodec.BufferInfo()
        val pcm=ByteArrayOutputStream()
        val deadline=SystemClock.elapsedRealtime()+5000L
        var ended=false
        var rate=0
        var channels=0
        while (SystemClock.elapsedRealtime()<deadline) {
            if (!ended) {
                val id=codec.dequeueInputBuffer(2000)
                if(id>=0) {
                    val buf=requireNotNull(codec.getInputBuffer(id))
                    buf.clear()
                    require(source.sampleSize<=buf.capacity()) { "音频帧过大" }
                    val size=source.readSampleData(buf,0)
                    ended=size<0
                    codec.queueInputBuffer(id,0,size.coerceAtLeast(0),source.sampleTime.coerceAtLeast(0),
                        if(ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if(!ended) source.advance()
                }
            }
            val id=codec.dequeueOutputBuffer(info,2000)
            if (id<0) continue
            try {
                if (info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0) {
                    val format=codec.getOutputFormat(id)
                    val hz=format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val ch=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    require(hz in 8000..48000 && ch in 1..2 &&
                        (rate==0 || (rate==hz && channels==ch)) &&
                        format.getInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)==AudioFormat.ENCODING_PCM_16BIT
                    ) { "请转换为 16 位、单或双声道 WAV 后重试" }
                    rate=hz
                    channels=ch
                    require(info.size<=KeyWav.SECONDS*rate*channels*2-pcm.size()) { "每段按键音效最长 3 秒" }
                    val output=requireNotNull(codec.getOutputBuffer(id))
                    output.position(info.offset)
                    pcm.write(ByteArray(info.size).also { output.get(it) })
                }
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)
                    return KeyWav.pcm(pcm.toByteArray(),rate,channels)
            } finally { codec.releaseOutputBuffer(id,false) }
        }
        throw IllegalArgumentException("音频解码超时，请换用短 WAV")
    }
}
