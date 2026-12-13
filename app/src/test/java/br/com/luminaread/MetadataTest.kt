package br.com.luminaread

import br.com.luminaread.domain.*
import org.junit.Assert.*
import org.junit.Test

class MetadataTest {
    @Test fun formats() {
        for(ext in listOf("epub","mobi","azw3","fb2","txt","pdf"))
            assertEquals(Metadata("Dom Casmurro","Machado de Assis",ext),
                metadata("Dom_Casmurro – Machado de Assis."+ext.uppercase()))
    }
    @Test fun missingAuthor() {
        assertEquals(Metadata("A.B","","pdf"),metadata("A.B.pdf"))
        assertNull(metadata("arquivo.zip"))
        assertNull(metadata("pdf"))
    }
}
