package br.com.luminaread.reader

import java.io.File
import java.nio.ByteBuffer
import java.util.zip.*
import org.junit.Assert.*
import org.junit.Test

class ReaderTest {
    @Test fun bookmarkRoundTrip() {
        val mark=Bookmark(82,320)
        assertEquals(mark,Bookmark.restore(mark.encode(false),200))
        assertEquals(Bookmark(82),Bookmark.restore(mark.encode(true),200))
        assertEquals(Bookmark(3),Bookmark.restore("texto:82:-2",3))
        assertEquals(Bookmark(0),Bookmark.restore(null,99))
    }
    @Test fun headingsWithBreaks() {
        val flow=FlowText()
        flow.append(org.jsoup.Jsoup.parse("<h2>Capítulo I<br>O porto</h2><p>Mar</p><pagebreak></pagebreak><p>O farol</p>").body()) { null }
        assertEquals(listOf("Capítulo I O porto","O farol"),flow.finish().chapters.map { it.title })
    }
    private fun temp()=File.createTempFile("lumina","book").apply { deleteOnExit() }
    @Test fun spineImagesAndChapters() {
        val f=temp()
        ZipOutputStream(f.outputStream()).use { zip ->
            fun entry(name:String,s:String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(s.toByteArray())
                zip.closeEntry()
            }
            entry("META-INF/container.xml","<container><rootfiles><rootfile full-path='O/book.opf'/></rootfiles></container>")
            entry("O/book.opf","<opf:package><opf:manifest><opf:item id='b' href='fim.xhtml'/><opf:item id='a' href='t/in%20icio.xhtml'/></opf:manifest><opf:spine><opf:itemref idref='a'/><opf:itemref idref='b'/></opf:spine></opf:package>")
            entry("O/fim.xhtml","<h1>Fim</h1><p>Boa noite</p>")
            entry("O/t/in icio.xhtml","<body><h1>Início</h1><script>invisível</script><p>Um <b>livro</b>.</p><img src='../art.jpg'></body>")
            entry("O/art.jpg","bytes")
        }
        val pub=openPublication(f,"epub")
        assertEquals(listOf("Início","Fim"),pub.chapters.map { it.title })
        assertEquals("Um livro.",pub.blocks[1].text)
        assertEquals("bytes",String(pub.image(pub.blocks[2].image!!)!!))
        assertEquals("Boa noite",pub.blocks.last().text)
    }
    @Test fun repeatedBackreferenceAndSpace() {
        assertEquals("abcabcabc A",String(palmDoc(byteArrayOf(97,98,99,-128,27,-63))))
    }
    @Test(expected=IllegalArgumentException::class) fun invalidDistance() {
        palmDoc(byteArrayOf(-128,8))
    }
    private fun sample(drm:Int=0,compression:Int=2):File {
        val text="<h1>Sol</h1><p>Dia</p><img recindex='1'><mbp:pagebreak/><h2>Lua</h2><p>Noite</p>".toByteArray()
        val offset=78+3*8+2
        val h=ByteBuffer.allocate(248)
        h.putShort(0,compression.toShort()).putInt(4,text.size).putShort(8,1).putShort(12,drm.toShort())
        h.position(16)
        h.put("MOBI".toByteArray()).putInt(232).putInt(2).putInt(65001)
        h.putInt(108,2)
        val pdb=ByteBuffer.allocate(offset+248+text.size+3)
        pdb.putShort(76,3).putInt(78,offset).putInt(86,offset+248).putInt(94,offset+248+text.size)
        pdb.position(offset)
        pdb.put(h.array()).put(text).put(byteArrayOf(1,2,3))
        return temp().apply { writeBytes(pdb.array()) }
    }
    @Test fun mobiImagesAndBreaks() {
        for(codec in 1..2) {
            val book=openPublication(sample(compression=codec),"mobi")
            assertEquals(listOf("Sol","Lua"),book.chapters.map { it.title })
            assertArrayEquals(byteArrayOf(1,2,3),book.image(book.blocks[2].image!!))
            assertEquals("Noite",book.blocks.last().text)
        }
    }
    @Test(expected=IllegalArgumentException::class) fun protectedBook() { openPublication(sample(1),"mobi") }
    @Test fun fb2AndTxt() {
        val f=temp()
        f.writeText("<FictionBook><body><section><title><p>Mar</p></title><p>Onda</p><image l:href='#i'/></section></body><binary id='i'>YWJj</binary></FictionBook>")
        val pub=openPublication(f,"fb2")
        assertEquals("Mar",pub.chapters.first().title)
        assertEquals("abc",String(pub.image(pub.blocks.last().image!!)!!))
        f.writeText("Capítulo I\nAção\nCapítulo II\nFim",charset("windows-1252"))
        val plain=openPublication(f,"txt")
        assertEquals(2,plain.chapters.size)
        assertEquals("Ação",plain.blocks[1].text)
    }
}

