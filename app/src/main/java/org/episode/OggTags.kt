package org.episode

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** Replaces OpusTags, repaginates its packet, and updates audio page sequence numbers/CRCs.
 * Audio packets, granule positions, serial number, pre-skip and EOS are unchanged.
 * Independent of Android so the container logic can be tested on a host JVM.
 */
object OggTags {
    data class Picture(val jpeg:ByteArray,val width:Int,val height:Int)
    private fun leInt(out:OutputStream,value:Int) {repeat(4){out.write(value ushr (8*it) and 255)}}
    private fun intAt(b:ByteArray,offset:Int):Int = (b[offset].toInt() and 255) or ((b[offset+1].toInt() and 255) shl 8) or ((b[offset+2].toInt() and 255) shl 16) or ((b[offset+3].toInt() and 255) shl 24)
    private fun putInt(b:ByteArray,offset:Int,value:Int) {repeat(4){b[offset+it]=(value ushr (8*it)).toByte()}}
    private val crcTable=IntArray(256){i->var r=i shl 24;repeat(8){r=if(r<0)(r shl 1) xor 0x04c11db7 else r shl 1};r}
    private fun crc(b:ByteArray):Int {var r=0;for(v in b)r=(r shl 8) xor crcTable[((r ushr 24) xor (v.toInt() and 255)) and 255];return r}
    private fun picture(p:Picture):String {
        val bytes=ByteArrayOutputStream()
        DataOutputStream(bytes).use {out->
            out.writeInt(3) // FLAC picture type: front cover.
            val mime="image/jpeg".toByteArray(Charsets.US_ASCII);out.writeInt(mime.size);out.write(mime)
            out.writeInt(0) // Empty UTF-8 description.
            out.writeInt(p.width);out.writeInt(p.height);out.writeInt(24);out.writeInt(0)
            out.writeInt(p.jpeg.size);out.write(p.jpeg)
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray())
    }
    private fun tags(title:String,author:String,cover:Picture?):ByteArray {
        val comments=mutableListOf<String>()
        if(title.isNotEmpty())comments.add("TITLE=$title")
        if(author.isNotEmpty())comments.add("ARTIST=$author")
        if(cover!=null)comments.add("METADATA_BLOCK_PICTURE=${picture(cover)}")
        val bytes=ByteArrayOutputStream();bytes.write("OpusTags".toByteArray(Charsets.US_ASCII))
        val vendor="Episode".toByteArray(Charsets.UTF_8);leInt(bytes,vendor.size);bytes.write(vendor);leInt(bytes,comments.size)
        for(c in comments){val b=c.toByteArray(Charsets.UTF_8);leInt(bytes,b.size);bytes.write(b)}
        return bytes.toByteArray()
    }
    private data class Page(val header:ByteArray,val laces:ByteArray,val payload:ByteArray)
    private fun read(input:InputStream):Page? {
        val first=input.read();if(first<0)return null
        val stream=DataInputStream(input)
        val header=ByteArray(27);header[0]=first.toByte();stream.readFully(header,1,26)
        require(String(header,0,4,Charsets.US_ASCII)=="OggS" && header[4].toInt()==0){"Invalid Ogg page"}
        val laces=ByteArray(header[26].toInt() and 255);stream.readFully(laces)
        val payload=ByteArray(laces.sumOf{it.toInt() and 255});stream.readFully(payload)
        val all=header+laces+payload;val expected=intAt(header,22);putInt(all,22,0)
        require(crc(all)==expected){"Ogg checksum mismatch"}
        return Page(header,laces,payload)
    }
    private fun write(out:OutputStream,page:Page,sequence:Int) {
        val bytes=page.header+page.laces+page.payload
        bytes[26]=page.laces.size.toByte();putInt(bytes,18,sequence);putInt(bytes,22,0);putInt(bytes,22,crc(bytes));out.write(bytes)
    }
    fun rewrite(input:File,output:File,title:String,author:String,cover:Picture?) {
        input.inputStream().buffered().use{src->output.outputStream().buffered().use{out->
            val head=read(src)?:error("Empty Ogg file")
            require(head.header[5].toInt() and 2!=0 && head.payload.size>=8 && String(head.payload,0,8,Charsets.US_ASCII)=="OpusHead" && head.laces.count{(it.toInt() and 255)<255}==1 && (head.laces.last().toInt() and 255)<255){"Unsupported Opus identification page"}
            val serial=intAt(head.header,14);var sequence=0
            write(out,head,sequence++)
            // Consume the original comment packet, including multi-page comments.
            val original=ByteArrayOutputStream();var remainder:Page?=null
            var first=true
            while(true) {
                val p=read(src)?:error("Missing OpusTags")
                require(intAt(p.header,14)==serial){"Multiplexed Ogg is not supported"}
                require((p.header[5].toInt() and 1)== (if(first)0 else 1)){"Invalid comment continuation"}
                var offset=0;var end=-1
                for(i in p.laces.indices){val n=p.laces[i].toInt() and 255;original.write(p.payload,offset,n);offset+=n;if(n<255){end=i;break}}
                require(original.size()<=16*1024*1024){"Original comment packet is too large"}
                if(end>=0) {
                    if(end+1<p.laces.size)remainder=Page(p.header.clone().apply{this[5]=(this[5].toInt() and 1.inv()).toByte()},p.laces.copyOfRange(end+1,p.laces.size),p.payload.copyOfRange(offset,p.payload.size))
                    break
                }
                first=false
            }
            val old=original.toByteArray()
            require(old.size>=8 && String(old,0,8,Charsets.US_ASCII)=="OpusTags"){"Missing OpusTags packet"}
            val packet=tags(title,author,cover)
            // Zero terminator is mandatory for packets whose length is a multiple of 255.
            val laces=ByteArray(packet.size/255+1){i->if(i<packet.size/255)255.toByte()else(packet.size%255).toByte()}
            var li=0;var offset=0
            while(li<laces.size) {
                val last=(li+255).coerceAtMost(laces.size);val part=laces.copyOfRange(li,last)
                val size=part.sumOf{it.toInt() and 255}
                val h=ByteArray(27);"OggS".toByteArray(Charsets.US_ASCII).copyInto(h);h[5]=if(li==0)0 else 1
                ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN).putLong(6,if(last==laces.size)0L else -1L)
                putInt(h,14,serial);h[26]=part.size.toByte()
                write(out,Page(h,part,packet.copyOfRange(offset,offset+size)),sequence++)
                li=last;offset+=size
            }
            remainder?.let{write(out,it,sequence++)}
            while(true) {
                val p=read(src)?:break
                require(intAt(p.header,14)==serial){"Chained/multiplexed Ogg is not supported"}
                write(out,p,sequence++)
            }
        }}
    }
}
