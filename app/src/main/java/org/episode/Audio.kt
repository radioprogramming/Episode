package org.episode

import android.media.*
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Streaming PCM processing: bounded memory regardless of job length. */
object Audio {
    fun peaks(file: File): IntArray {
        val count=(file.length()/2).coerceAtLeast(1)
        val bins=IntArray(min(160L,count).toInt())
        DataInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
            var pos=0L
            while(pos<count) {val v=java.lang.Short.reverseBytes(input.readShort()).toInt();val b=(pos*bins.size/count).toInt().coerceAtMost(bins.lastIndex);bins[b]=max(bins[b],abs(v));pos++}
        }
        return bins
    }
    fun wav(pcm: File, target: File) {
        val n=pcm.length().toInt()
        val h=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(n+36).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE*2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n)
        target.outputStream().buffered().use{out->out.write(h.array());pcm.inputStream().use{it.copyTo(out)}}
    }

    // 10 ms look-ahead peak windows. Fast gain reduction prevents clipping; recovery
    // ranges from 2 seconds to 50 ms. Gain is limited to +24 dB (not a noise gate).
    private fun normalize(input: File, output: File, strength: Int, progress: (Long)->Unit) {
        val total=input.length()/2
        val window=480
        val targets=FloatArray(((total+window-1)/window).toInt())
        if(strength>0) DataInputStream(BufferedInputStream(input.inputStream())).use {src->
            for(w in targets.indices) {
                var peak=0
                repeat(min(window.toLong(),total-w.toLong()*window).toInt()){peak=max(peak,abs(java.lang.Short.reverseBytes(src.readShort()).toInt()))}
                targets[w]=min(15.85f,31128f/max(1,peak))
            }
        }
        val recovery=2.0*(0.025).pow((strength-1).coerceAtLeast(0)/9.0)
        val alpha=1-exp(-1.0/(RATE*recovery))
        var gain=1.0; var pos=0L
        DataInputStream(BufferedInputStream(input.inputStream())).use {src->
            DataOutputStream(BufferedOutputStream(output.outputStream())).use {dst->
                while(pos<total) {
                    val v=java.lang.Short.reverseBytes(src.readShort()).toInt()
                    if(strength>0) {
                        val w=(pos/window).toInt()
                        val target=min(targets[w],targets[min(w+1,targets.lastIndex)]).toDouble()
                        gain=if(target<gain) target else gain+(target-gain)*alpha
                    }
                    val sample=(v*gain).roundToInt().coerceIn(-32767,32767).toShort()
                    dst.writeShort(java.lang.Short.reverseBytes(sample).toInt());pos++
                    if(pos%48000L==0L) progress(pos)
                }
            }
        }
        progress(total)
    }
    fun render(job: Job, cancelled: ()->Boolean, progress: (Int)->Unit): Pair<Long,IntArray> {
        val work=File(Store.root,"work-${job.id}");work.mkdirs()
        val mix=File(work,"mix.pcm")
        val lengths=job.clips.map{Store.pcm(it.id).length()/2}
        require(lengths.all{it>0}) {"An episode is empty"}
        val total=lengths.sum().coerceAtLeast(1)
        val maxOverlap=job.options.overlap*RATE/1000
        // Each side is at most half an episode: even very short middle clips cannot
        // have overlapping head and tail transitions.
        val joins=IntArray(max(0,lengths.size-1)){min(maxOverlap.toLong(),min(lengths[it]/2,lengths[it+1]/2)).toInt()}
        var processed=0L
        try {
            var tail=ShortArray(0)
            DataOutputStream(BufferedOutputStream(mix.outputStream())).use {out->
                fun write(v: Int) {out.writeShort(java.lang.Short.reverseBytes(v.coerceIn(-32767,32767).toShort()).toInt())}
                job.clips.forEachIndexed {index,clip->
                    check(!cancelled()) {"Processing stopped"}
                    val normalized=File(work,"normalized.pcm")
                    normalize(Store.pcm(clip.id),normalized,job.options.normalization){n->
                        check(!cancelled()) {"Processing stopped"}
                        progress(((processed+n)*55/total).toInt())
                    }
                    val left=if(index>0) joins[index-1] else 0
                    val right=if(index<joins.size) joins[index] else 0
                    val len=lengths[index]
                    DataInputStream(BufferedInputStream(normalized.inputStream())).use {src->
                        for(i in 0 until left) {
                            val v=java.lang.Short.reverseBytes(src.readShort()).toInt()
                            val t=(i+1).toDouble()/(left+1)
                            write((tail[i]*(1-t)+v*t).roundToInt())
                        }
                        var p=left.toLong()
                        while(p<len-right) {
                            val v=java.lang.Short.reverseBytes(src.readShort()).toInt()
                            // Fade outside edges as well as all internal crossfades.
                            val fade=min(maxOverlap.toLong(),len/2).toInt()
                            val start=if(index==0 && fade>0) min(1.0,p.toDouble()/fade) else 1.0
                            val end=if(index==job.clips.lastIndex && fade>0) min(1.0,(len-1-p).toDouble()/fade) else 1.0
                            write((v*min(start,end)).roundToInt());p++
                        }
                        tail=ShortArray(right){java.lang.Short.reverseBytes(src.readShort())}
                    }
                    processed+=len;normalized.delete()
                }
            }
            val samples=mix.length()/2
            val bars=peaks(mix)
            val part=File(Store.root,"recordings/${job.id}.part")
            encode(mix,part,job.options.bitrate,cancelled){progress(55+it*44/100)}
            val picture = if(job.project.cover.isNotEmpty()) {
                val image = File(Store.root,"covers/${job.project.cover}")
                require(image.isFile) {"Project cover is missing"}
                val bounds = android.graphics.BitmapFactory.Options().apply {inJustDecodeBounds=true}
                android.graphics.BitmapFactory.decodeFile(image.path,bounds)
                OggTags.Picture(image.readBytes(),bounds.outWidth,bounds.outHeight)
            } else null
            val tagged = File(work,"tagged.ogg")
            OggTags.rewrite(part,tagged,job.project.title,job.project.author,picture)
            check(tagged.renameTo(Store.ogg(job.id))) {"Cannot commit output"}
            part.delete()
            return samples to bars
        } finally { work.deleteRecursively() }
    }
    private fun encode(pcm: File, output: File, kbps: Int, cancelled: ()->Boolean, progress: (Int)->Unit) {
        val format=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS,RATE,1)
        format.setInteger(MediaFormat.KEY_BIT_RATE,kbps*1000)
        format.setInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
        val codec=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        var mux: MediaMuxer?=null
        var started=false
        try {
            codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);codec.start()
            val m=MediaMuxer(output.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG);mux=m
            var track=-1;var sent=0L;var inputDone=false;var outputDone=false
            var lastOutput=System.nanoTime()
            val info=MediaCodec.BufferInfo()
            pcm.inputStream().buffered().use {src->
                val block=ByteArray(1920)
                while(!outputDone) {
                    check(!cancelled()) {"Processing stopped"}
                    if(!inputDone) {
                        val ix=codec.dequeueInputBuffer(10000)
                        if(ix>=0) {
                            val b=codec.getInputBuffer(ix)!!;b.clear()
                            val n=src.read(block,0,min(block.size,b.remaining()))
                            if(n<0) {codec.queueInputBuffer(ix,0,0,sent/2*1000000/RATE,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true}
                            else {b.put(block,0,n);codec.queueInputBuffer(ix,0,n,sent/2*1000000/RATE,0);sent+=n}
                        }
                    }
                    val ix=codec.dequeueOutputBuffer(info,10000)
                    if(ix==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {check(!started);track=m.addTrack(codec.outputFormat);m.start();started=true;lastOutput=System.nanoTime()}
                    else if(ix>=0) {
                        lastOutput=System.nanoTime()
                        val b=codec.getOutputBuffer(ix)!!
                        if(info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0) {
                            check(started); b.position(info.offset);b.limit(info.offset+info.size);m.writeSampleData(track,b,info)
                        }
                        outputDone=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                        codec.releaseOutputBuffer(ix,false)
                    }
                    check(System.nanoTime()-lastOutput<30_000_000_000L) {"OPUS encoder timed out"}
                    progress((sent*100/pcm.length().coerceAtLeast(1)).toInt().coerceIn(0,100))
                }
            }
            check(started) {"OPUS encoder produced no stream"}
            m.stop();started=false
        } finally {
            try{codec.stop()}catch(_:Exception){};codec.release()
            if(started) try{mux?.stop()}catch(_:Exception){}
            mux?.release()
        }
    }
}
