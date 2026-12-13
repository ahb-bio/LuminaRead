package br.com.luminaread.data

import android.content.Context
import android.content.pm.PackageManager
import br.com.luminaread.BuildConfig
import br.com.luminaread.domain.metadata
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.*
import java.security.MessageDigest
import java.nio.file.*

const val ROOT="1_hOJCK5g08T98cSPbQDyM4e6w9d_S-q2"
private const val FILES="https://www.googleapis.com/drive/v3/files"

class Google(private val context:Context) {
    private val client=OkHttpClient()
    @Suppress("DEPRECATION")
    private val fingerprint by lazy {
        val cert=context.packageManager.getPackageInfo(context.packageName,
            PackageManager.GET_SIGNATURES).signatures!!.first()
        MessageDigest.getInstance("SHA-1").digest(cert.toByteArray()).joinToString("") { "%02X".format(it) }
    }
    private val config=context.getSharedPreferences("cloud",0)
    val key get()=config.getString("driveKey",null) ?: BuildConfig.API_KEY
    fun request(url:HttpUrl):ResponseBody {
        check(key.isNotBlank() || url.encodedPath.startsWith("/books/")) { "Configure LUMINA_API_KEY em local.properties." }
        require(url.host=="www.googleapis.com" && url.isHttps)
        val response=client.newCall(Request.Builder().url(url)
            .apply { if(key.isNotBlank()) header("X-Goog-Api-Key",key) }
            .header("X-Android-Package",context.packageName)
            .header("X-Android-Cert",fingerprint).build()).execute()
        if(!response.isSuccessful) {
            response.close()
            throw IOException("Erro Google HTTP ${response.code}")
        }
        return response.body ?: throw IOException("Resposta vazia")
    }
    @Volatile private var retryAfter=0L
    val canFetchImages get()=android.os.SystemClock.elapsedRealtime()>=retryAfter
    fun range(id:String,start:Long,size:Int):ByteArray {
        if(!canFetchImages) throw IOException("Pausa nas capas")
        require(start>=0 && size in 1..2097152 && key.isNotBlank())
        val last=start+size-1
        val url=FILES.toHttpUrl().newBuilder().addPathSegment(id).addQueryParameter("alt","media").build()
        val req=Request.Builder().url(url).header("X-Goog-Api-Key",key)
            .header("X-Android-Package",context.packageName).header("X-Android-Cert",fingerprint)
            .header("Range","bytes=$start-$last").header("Accept-Encoding","identity").build()
        client.newCall(req).execute().use { response ->
            if(response.code==403 || response.code==429) retryAfter=android.os.SystemClock.elapsedRealtime()+300000L
            if(response.code!=206 || response.header("Content-Range")?.startsWith("bytes $start-$last/")!=true)
                throw IOException("Imagem indisponível")
            val input=response.body?.byteStream() ?: throw IOException()
            return ByteArray(size).also { DataInputStream(input).readFully(it) }
        }
    }
    fun json(url:HttpUrl)=request(url).use { JSONObject(it.string()) }
}

internal fun validateDownload(file:File,book:Book) {
    if(file.length()==0L || (book.bytes>0 && file.length()!=book.bytes))
        throw IOException("Download incompleto. Atualize a biblioteca e tente novamente.")
    val prefix=ByteArray(96)
    val n=file.inputStream().use { it.read(prefix) }
    val text=String(prefix,0,n,Charsets.ISO_8859_1)
    val valid=when(book.format) {
        "mobi","azw3" -> text.startsWith("BOOKMOBI",60) || text.startsWith("TEXtREAd",60) || text.startsWith("MOBI",82)
        "epub" -> text.startsWith("PK")
        "pdf" -> text.contains("%PDF-")
        else -> !text.trimStart().startsWith("<!DOCTYPE html",true)
    }
    if(!valid) throw IOException("Download inválido. O arquivo recebido não corresponde ao formato do livro.")
}

class Drive(context:Context,private val api:Google,private val dao:Library) {
    private val dir=File(context.filesDir,"books").apply { mkdirs() }
    private val lock=Mutex()
    fun file(b:Book):File {
        require(b.id.matches(Regex("[A-Za-z0-9_-]+")) && metadata("x."+b.format)!=null)
        return File(dir,b.id+"."+b.format)
    }
    private val catalogLock=Mutex()
    private val public=PublicDrive()
    suspend fun refresh()=withContext(Dispatchers.IO) {
        catalogLock.withLock {
            if(api.key.isBlank()) {
                val initial=dao.catalogSize()==0
                val all=public.catalog { batch -> if(initial) dao.addNew(batch) }
                dao.replace(all)
                return@withLock
            }
            val folders=ArrayDeque(listOf(ROOT))
            val visited=mutableSetOf<String>()
            val rows=mutableListOf<Book>()
            while(folders.isNotEmpty()) {
                val folder=folders.removeFirst()
                if(!visited.add(folder)) continue
                var token=""
                do {
                    ensureActive()
                    val url=FILES.toHttpUrl().newBuilder()
                        .addQueryParameter("q","'$folder' in parents and trashed = false")
                        .addQueryParameter("pageSize","1000")
                        .addQueryParameter("fields","nextPageToken,incompleteSearch,files(id,name,size,mimeType,thumbnailLink,modifiedTime)")
                    if(token.isNotEmpty()) url.addQueryParameter("pageToken",token)
                    val page=api.json(url.build())
                    if(page.optBoolean("incompleteSearch")) throw IOException("Consulta incompleta")
                    val files=page.getJSONArray("files")
                    for(i in 0 until files.length()) {
                        val f=files.getJSONObject(i)
                        val id=f.getString("id")
                        if(f.getString("mimeType")=="application/vnd.google-apps.folder") {
                            folders.add(id)
                            continue
                        }
                        val m=metadata(f.getString("name")) ?: continue
                        rows+=Book(id,m.title,m.author,m.format,f.optLong("size",-1),
                            f.optString("thumbnailLink").takeIf { it.startsWith("https://") },
                            f.getString("modifiedTime"))
                    }
                    token=page.optString("nextPageToken")
                } while(token.isNotEmpty())
            }
            dao.replace(rows)
        }
    }
    suspend fun download(b:Book,progress:(Float)->Unit)=withContext(Dispatchers.IO) {
        lock.withLock {
            val target=file(b)
            val tmp=File.createTempFile("book",".part",dir)
            try {
                val stream=public.download(b.id)
                stream.use { body ->
                    val total=body.contentLength().takeIf { it>0 } ?: b.bytes
                    tmp.outputStream().use { out ->
                        val input=body.byteStream()
                        val buf=ByteArray(65536)
                        var count=0L
                        while(true) {
                            ensureActive()
                            val n=input.read(buf)
                            if(n<0) break
                            out.write(buf,0,n)
                            count+=n
                            if(total>0) progress((count.toFloat()/total).coerceAtMost(.99f))
                        }
                        if(count==0L || (total>0 && count!=total)) throw IOException("Download incompleto")
                    }
                }
                validateDownload(tmp,b)
                Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING)
                dao.mark(b.id,true)
                progress(1f)
            } finally { tmp.delete() }
        }
    }
    suspend fun remove(b:Book)=withContext(Dispatchers.IO) {
        lock.withLock {
            Files.deleteIfExists(file(b).toPath())
            dao.mark(b.id,false)
        }
    }
}
