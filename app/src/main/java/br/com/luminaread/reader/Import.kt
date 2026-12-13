package br.com.luminaread.reader

import android.net.Uri
import android.provider.OpenableColumns
import br.com.luminaread.data.Book
import br.com.luminaread.di.Lumina
import br.com.luminaread.domain.metadata
import kotlinx.coroutines.*
import java.io.File
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption

suspend fun importBook(app:Lumina,uri:Uri):Book=withContext(Dispatchers.IO) {
    val resolver=app.contentResolver
    val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
        if(it.moveToFirst()) it.getString(0) else null
    }
    val m=requireNotNull(metadata(name.orEmpty())) { "Selecione EPUB, MOBI, AZW3, FB2, TXT ou PDF." }
    val tmp=File.createTempFile("book",".tmp",app.cacheDir)
    try {
        val hash=MessageDigest.getInstance("SHA-256")
        requireNotNull(resolver.openInputStream(uri)).use { input ->
            tmp.outputStream().use { out ->
                val buffer=ByteArray(65536)
                while(true) {
                    ensureActive()
                    val n=input.read(buffer)
                    if(n<0) break
                    hash.update(buffer,0,n)
                    out.write(buffer,0,n)
                }
            }
        }
        val id="local_"+hash.digest().joinToString("") { "%02x".format(it) }
        val b=Book(id,m.title,m.author,m.format,tmp.length(),null,"local",offline=true,present=false)
        Files.move(tmp.toPath(),app.drive.file(b).toPath(),StandardCopyOption.REPLACE_EXISTING)
        app.dao.put(listOf(b))
        b
    } finally { tmp.delete() }
}
