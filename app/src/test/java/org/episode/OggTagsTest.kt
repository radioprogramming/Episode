package org.episode

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.Base64

class OggTagsTest {
    data class Page(val flags:Int,val granule:Long,val seq:Int,val serial:Int,val laces:ByteArray,val data:ByteArray)
    private fun crc(bytes:ByteArray):Int {
        var r=0
        for(b in bytes){r=r xor ((b.toInt() and 255) shl 24);repeat(8){r=if(r<0)(r shl 1) xor 0x04c11db7 else r shl 1}}
        return r
    }
    private fun page(packet:ByteArray,seq:Int,flags:Int=0,granule:Long=0):ByteArray {
        val laces=ByteArray(packet.size/255+1){i->if(i<packet.size/255)255.toByte()else(packet.size%255).toByte()}
        val h=ByteArray(27);"OggS".toByteArray().copyInto(h);h[5]=flags.toByte();h[26]=laces.size.toByte()
        ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN).apply{putLong(6,granule);putInt(14,12345);putInt(18,seq)}
        val all=h+laces+packet;ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN).putInt(22,crc(all));return all
    }
    private fun pages(file:File):List<Page> {
        val result=mutableListOf<Page>()
        DataInputStream(file.inputStream()).use{input->
            while(input.available()>0){
                val h=ByteArray(27);input.readFully(h)
                assertEquals("OggS",String(h,0,4))
                val l=ByteArray(h[26].toInt() and 255);input.readFully(l)
                val data=ByteArray(l.sumOf{it.toInt() and 255});input.readFully(data)
                val b=ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);val checksum=b.getInt(22);b.putInt(22,0)
                assertEquals(checksum,crc(h+l+data))
                result.add(Page(h[5].toInt(),b.getLong(6),b.getInt(18),b.getInt(14),l,data))
            }
        };return result
    }
    private fun comments(bytes:ByteArray):Map<String,String> {
        val b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic=ByteArray(8);b.get(magic);assertEquals("OpusTags",String(magic))
        val vendor=b.int;b.position(b.position()+vendor)
        val count=b.int;val result=linkedMapOf<String,String>()
        repeat(count){val text=ByteArray(b.int);b.get(text);val s=String(text,Charsets.UTF_8);result[s.substringBefore('=')]=s.substringAfter('=')};return result
    }
    @Test fun largeCoverUnicodeAndAudioArePreserved() {
        val dir=Files.createTempDirectory("ogg-tags").toFile()
        try {
            val input=File(dir,"in.ogg");val output=File(dir,"out.ogg")
            val audio=ByteArray(173){it.toByte()}
            input.writeBytes(page("OpusHead".toByteArray()+ByteArray(11),0,2)+page("OpusTags".toByteArray()+ByteArray(8),1)+page(audio,2,4,96000))
            val jpeg=ByteArray(150000){(it*17).toByte()}
            OggTags.rewrite(input,output,"Заголовок 🎙","Author = A",OggTags.Picture(jpeg,800,600))
            val pages=pages(output)
            pages.forEachIndexed{i,p->assertEquals(i,p.seq);assertEquals(12345,p.serial)}
            assertEquals(2,pages.first().flags)
            assertEquals(4,pages.last().flags);assertEquals(96000L,pages.last().granule);assertArrayEquals(audio,pages.last().data)
            assertTrue(pages.size>4)
            val packet=pages.subList(1,pages.lastIndex).flatMap{it.data.asIterable()}.toByteArray()
            val c=comments(packet);assertEquals("Заголовок 🎙",c["TITLE"]);assertEquals("Author = A",c["ARTIST"])
            val picture=DataInputStream(ByteArrayInputStream(Base64.getDecoder().decode(c.getValue("METADATA_BLOCK_PICTURE"))))
            assertEquals(3,picture.readInt());val mime=ByteArray(picture.readInt());picture.readFully(mime);assertEquals("image/jpeg",String(mime))
            picture.skipBytes(picture.readInt());assertEquals(800,picture.readInt());assertEquals(600,picture.readInt());assertEquals(24,picture.readInt());assertEquals(0,picture.readInt());val decoded=ByteArray(picture.readInt());picture.readFully(decoded);assertArrayEquals(jpeg,decoded)
            // Rewriting a previously expanded, multi-page comment must drop its old cover.
            val second=File(dir,"second.ogg")
            OggTags.rewrite(output,second,"New title","",null)
            val again=pages(second)
            assertEquals(mapOf("TITLE" to "New title"),comments(again[1].data))
            assertArrayEquals(audio,again.last().data)
            assertEquals(96000L,again.last().granule)
        }finally{dir.deleteRecursively()}
    }
    @Test fun emptyFieldsAndExactLacingBoundary() {
        val dir=Files.createTempDirectory("ogg-boundary").toFile()
        try {
            val input=File(dir,"in.ogg");input.writeBytes(page("OpusHead".toByteArray()+ByteArray(11),0,2)+page("OpusTags".toByteArray()+ByteArray(8),1)+page(byteArrayOf(1,2,3),2,4,960))
            val output=File(dir,"out.ogg")
            OggTags.rewrite(input,output,"","",null);assertTrue(comments(pages(output)[1].data).isEmpty())
            // Packet fixed overhead: 8+4+7+4 + 4+6 = 33; title makes exactly 255.
            OggTags.rewrite(input,output,"x".repeat(222),"",null)
            val p=pages(output)[1];assertEquals(255,p.data.size);assertArrayEquals(byteArrayOf(255.toByte(),0),p.laces)
        }finally{dir.deleteRecursively()}
    }
    @Test fun preservesAudioSharingOriginalCommentPage() {
        val dir=Files.createTempDirectory("ogg-shared").toFile()
        try {
            val tags="OpusTags".toByteArray()+ByteArray(8)
            val audio=byteArrayOf(7,8,9)
            val h=ByteArray(27);"OggS".toByteArray().copyInto(h);h[5]=4;h[26]=2
            ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN).apply{putLong(6,1920);putInt(14,12345);putInt(18,1)}
            val shared=h+byteArrayOf(tags.size.toByte(),audio.size.toByte())+tags+audio
            ByteBuffer.wrap(shared).order(ByteOrder.LITTLE_ENDIAN).putInt(22,crc(shared))
            val input=File(dir,"in.ogg");input.writeBytes(page("OpusHead".toByteArray()+ByteArray(11),0,2)+shared)
            val output=File(dir,"out.ogg");OggTags.rewrite(input,output,"Title","Artist",null)
            val pages=pages(output);assertEquals(3,pages.size)
            assertEquals(4,pages.last().flags);assertEquals(1920L,pages.last().granule);assertArrayEquals(audio,pages.last().data)
        }finally{dir.deleteRecursively()}
    }
    @Test fun realOpusFixtureWithJpegCover() {
        val folder=File("build/test-audio").apply{mkdirs()}
        val input=File(folder,"input.ogg");javaClass.getResourceAsStream("/tone.ogg")!!.use{input.writeBytes(it.readBytes())}
        val jpeg=javaClass.getResourceAsStream("/cover.jpg")!!.use{it.readBytes()}
        val output=File(folder,"tagged.ogg")
        OggTags.rewrite(input,output,"Project title","Project author",OggTags.Picture(jpeg,800,600))
        val original=pages(input);val tagged=pages(output)
        assertEquals(original.last().granule,tagged.last().granule)
        assertEquals("Project title",comments(tagged[1].data)["TITLE"])
        val audioBefore=original.drop(2).flatMap{it.data.asIterable()}.toByteArray()
        val audioAfter=tagged.drop(2).flatMap{it.data.asIterable()}.toByteArray()
        assertArrayEquals(audioBefore,audioAfter)
    }
    @Test fun rejectsDamagedChecksum() {
        val dir=Files.createTempDirectory("ogg-corrupt").toFile()
        try {
            val input=File(dir,"bad.ogg");val bad=page("OpusHead".toByteArray()+ByteArray(11),0,2);bad[30]=(bad[30].toInt() xor 1).toByte();input.writeBytes(bad)
            try{OggTags.rewrite(input,File(dir,"out.ogg"),"","",null);fail("Expected checksum rejection")}catch(_:IllegalArgumentException){}
        }finally{dir.deleteRecursively()}
    }
}
