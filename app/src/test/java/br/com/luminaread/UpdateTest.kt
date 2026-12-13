package br.com.luminaread

import br.com.luminaread.data.*
import br.com.luminaread.ui.*
import br.com.luminaread.reader.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class UpdateTest {
    @Test fun library() {
        val book=Book("b","#Água","Cláudia","mobi",4000,null,"")
        val list=listOf(book,book.copy(id="x",title="Rios"))
        assertEquals("A",initial(book.title))
        assertEquals("#",initial("20 Contos"))
        assertEquals(listOf(book),filtered(list,emptyMap(),"claudia","Para ler","A","Cláudia",setOf("b")))
        assertTrue(filtered(list,emptyMap(),"","Para ler").isEmpty())
        assertTrue(filtered(list,emptyMap(),"","Todos","","Outro").isEmpty())
    }
    @Test fun positionAfterReflow() {
        fun leaf(i:Int,c:Int)=Leaf(listOf(Slice(i,0,1,0,c)))
        val pages=listOf(leaf(0,0),leaf(0,340),leaf(2,11),leaf(4,0))
        assertEquals(0,pages.locate(Bookmark(0,339)))
        assertEquals(1,pages.locate(Bookmark(0,340)))
        assertEquals(1,pages.locate(Bookmark(1,65)))
        assertEquals(3,pages.locate(Bookmark(4)))
        assertEquals(Bookmark(2,11),Bookmark.restore("folha:2:11",99))
    }
    @Test fun exthSelectsSpecificCover() {
        val file=ByteBuffer.allocate(12000)
        file.putShort(76,5)
        listOf(128,1200,5000,7000,10000).forEachIndexed { i,n -> file.putInt(78+i*8,n) }
        file.putInt(144,0x4d4f4249).putInt(148,232).putInt(236,2)
        file.putInt(376,0x45585448).putInt(384,1).putInt(388,201).putInt(392,12).putInt(396,1)
        fun records()=coverRecords(12000) { offset,len ->
            file.array().copyOfRange(offset.toInt(),offset.toInt()+len)
        }
        assertEquals(listOf(7000L..9999L),records())
        file.putInt(388,202)
        assertEquals(listOf(5000L..6999L,7000L..9999L),records())
        file.putShort(140,1)
        assertTrue(records().isEmpty())
    }
}
