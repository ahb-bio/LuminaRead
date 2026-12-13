package br.com.luminaread.data

import br.com.luminaread.domain.metadata
import kotlinx.coroutines.*
import okhttp3.*
import org.jsoup.Jsoup
import java.io.IOException

internal data class Listing(val folders:List<String>,val books:List<Book>)
private val folderUrl=Regex("https://drive[.]google[.]com/drive/folders/([A-Za-z0-9_-]+).*")
private val fileUrl=Regex("https://drive[.]google[.]com/file/d/([A-Za-z0-9_-]+)/.*")

internal fun listing(html:String):Listing {
    val page=Jsoup.parse(html)
    val folders=mutableListOf<String>()
    val books=mutableListOf<Book>()
    val entries=page.select("a[href] .flip-entry-title")
    if(entries.isEmpty() && !page.html().contains("flip-entries")) throw IOException("Catálogo público indisponível")
    for(title in entries) {
        val url=title.closest("a")?.attr("href") ?: continue
        folderUrl.matchEntire(url)?.let { folders.add(it.groupValues[1]) }
        val id=fileUrl.matchEntire(url)?.groupValues?.get(1) ?: continue
        val m=metadata(title.text()) ?: continue
        books+=Book(id,m.title,m.author,m.format,-1L,null,title.text())
    }
    return Listing(folders,books)
}

internal class PublicDrive {
    private val client=OkHttpClient.Builder().readTimeout(35,java.util.concurrent.TimeUnit.SECONDS).build()
    private fun body(url:String):ResponseBody {
        val r=client.newCall(Request.Builder().url(url).build()).execute()
        if(!r.isSuccessful || r.body==null) {
            r.close()
            throw IOException(when(r.code) {
                403,429 -> "Download indisponível no Drive por enquanto. Tente novamente mais tarde."
                404 -> "Download indisponível. Atualize a biblioteca para verificar se o livro ainda está disponível."
                else -> "Erro Google HTTP ${r.code}"
            })
        }
        return r.body!!
    }
    fun download(id:String):ResponseBody {
        require(id.matches(Regex("[A-Za-z0-9_-]+")))
        val stream=body("https://drive.usercontent.google.com/download?id=$id&export=download")
        if(stream.contentType()?.subtype=="html" || stream.contentType()?.subtype=="json") {
            stream.close()
            throw IOException("Download não liberado pelo Drive. Confira se o livro permite acesso público.")
        }
        return stream
    }
    suspend fun catalog(onBatch:suspend (List<Book>)->Unit):List<Book> = coroutineScope {
        val result=linkedMapOf<String,Book>()
        val queue=ArrayDeque(listOf(ROOT))
        val seen=hashSetOf<String>()
        var failed=false
        while(queue.isNotEmpty()) {
            ensureActive()
            val ids=mutableListOf<String>()
            while(ids.size<3 && queue.isNotEmpty()) {
                val id=queue.removeFirst()
                if(seen.add(id)) ids+=id
            }
            val pages=ids.map { id -> async(Dispatchers.IO) {
                try {
                    val html=body("https://drive.google.com/embeddedfolderview?id=$id").use { it.string() }
                    listing(html)
                } catch(e:IOException) { null }
            } }.awaitAll()
            val batch=mutableListOf<Book>()
            pages.forEach { page ->
                if(page==null) failed=true
                else {
                    queue.addAll(page.folders)
                    for(book in page.books) if(result.put(book.id,book)==null) batch+=book
                }
            }
            if(batch.isNotEmpty()) onBatch(batch)
        }
        if(failed || result.isEmpty()) throw IOException("Consulta pública incompleta. Tente atualizar novamente.")
        result.values.toList()
    }
}
