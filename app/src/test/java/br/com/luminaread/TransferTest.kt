package br.com.luminaread

import br.com.luminaread.ui.pageDirection
import br.com.luminaread.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.*

class TransferTest {
    private val b=Book("id","Livro","Autor","mobi",200,null,"")
    private fun sample(magic:String):File {
        val data=ByteArray(200)
        magic.toByteArray().copyInto(data,60)
        return File.createTempFile("lumina-test",".mobi").apply { deleteOnExit();writeBytes(data) }
    }
    @Test fun volume() {
        assertEquals(1,pageDirection(25))
        assertEquals(-1,pageDirection(24))
        assertEquals(0,pageDirection(4))
    }
    @Test fun mobi() { validateDownload(sample("BOOKMOBI"),b) }
    @Test(expected=IOException::class) fun wrongFormat() { validateDownload(sample("bad"),b) }
    @Test(expected=IOException::class) fun incomplete() { validateDownload(sample("BOOKMOBI"),b.copy(bytes=300)) }
}
