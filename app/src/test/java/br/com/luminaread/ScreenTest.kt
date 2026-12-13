package br.com.luminaread.ui

import br.com.luminaread.data.*
import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.*

class ScreenTest {
    private val now=LocalDate.of(2026,1,2)
    private val day=now.toEpochDay()
    @Test fun crossingYear() {
        val rows=listOf(Daily("guest",day-2,"a",10,true),Daily("guest",day-1,"a",20,true),
            Daily("guest",day,"a",30,true),Daily("guest",day,"b",15,true))
        val value=stats(rows,now)
        assertEquals(3,value.streak)
        assertEquals(2,value.month)
        assertEquals(2,value.year)
        assertEquals(listOf(0L,0L,0L,0L,10L,20L,45L),value.week)
    }
    @Test fun missedTodayAndGap() {
        assertEquals(Stats(List(7){0L},0,0,0),stats(emptyList(),now))
        val rows=listOf(Daily("guest",day-3,"a",30,true),Daily("guest",day-1,"a",50,false))
        assertEquals(1,stats(rows,now).streak)
        assertEquals(0,stats(rows,now).year)
    }
    @Test fun searchAndStatus() {
        val a=Book("a","Memórias","José","epub",1,null,"",true)
        val b=Book("b","Mar","Lia","mobi",1,null,"")
        val p=mapOf("a" to Progress("guest","a",40.0,"","Lendo",100,0))
        val books=listOf(a,b)
        assertEquals(listOf(a),filtered(books,p,"JOSE","Lendo"))
        assertEquals(listOf(a),filtered(books,p,"memo","Baixados"))
        assertEquals(listOf(b),filtered(books,p,"","Não lidos"))
        assertEquals(listOf(b),filtered(books,p,"MOBI","Todos"))
        assertTrue(filtered(books,p,"Mar","EPUB").isEmpty())
    }
}
