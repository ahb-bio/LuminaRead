package br.com.luminaread.data

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.zip.ZipFile

class Covers(context:Context,private val api:Google,private val drive:Drive) {
    private val mobi=MobiCovers(context,api,drive)
    suspend fun embedded(b:Book):File?=try { mobi.find(b) }
        catch(e:CancellationException) { throw e } catch(_:Exception) { null }
    private val recent=android.util.LruCache<String,Any>(256)
    private fun cacheId(b:Book)=b.id+"|"+b.modified
    fun recall(b:Book):Any?=recent.get(cacheId(b))
    fun rememberCover(b:Book,model:Any?) {
        if(model is File || model is String) recent.put(cacheId(b),model)
        else if(model==null) recent.remove(cacheId(b))
    }
    private val cache=context.getSharedPreferences("covers",0)
    suspend fun local(b:Book)=withContext(Dispatchers.IO) {
        if(!b.offline) return@withContext null
        val f=drive.file(b)
        runCatching {
            when(b.format) {
                "pdf" -> ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { pdf ->
                        pdf.openPage(0).use { p ->
                            val h=(480L*p.height/p.width).coerceIn(1,1200).toInt()
                            Bitmap.createBitmap(480,h,Bitmap.Config.ARGB_8888).apply {
                                eraseColor(Color.WHITE)
                                p.render(this,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                    }
                }
                "epub" -> ZipFile(f).use { z ->
                    val entry=z.entries().asSequence().firstOrNull {
                        it.size in 1..8_000_000 && Regex("(?i).*cover[^/]*\\.(png|jpe?g|webp)").matches(it.name)
                    } ?: return@use null
                    val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true; inSampleSize=1 }
                    z.getInputStream(entry).use { BitmapFactory.decodeStream(it,null,opts) }
                    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>1000) opts.inSampleSize*=2
                    opts.inJustDecodeBounds=false
                    z.getInputStream(entry).use { BitmapFactory.decodeStream(it,null,opts) }
                }
                else -> null
            }
        }.getOrNull()
    }

    private val openClient=OkHttpClient()
    private val gate=Mutex()
    private var nextOpen=0L
    private var nextBooks=0L
    private fun google(b:Book):String? {
        val title=b.title.trimStart('#').replace(Regex("(?<=[a-z])(?=[A-Z])")," ")
        val query="intitle:\"$title\"" + if(b.author.isBlank()) "" else " inauthor:\"${b.author}\""
        val page=api.json("https://www.googleapis.com/books/v1/volumes".toHttpUrl().newBuilder()
            .addQueryParameter("q",query).addQueryParameter("maxResults","5")
            .addQueryParameter("fields","items(volumeInfo/imageLinks)").build())
        val items=page.optJSONArray("items") ?: return null
        return (0 until items.length()).firstNotNullOfOrNull { i ->
            val links=items.optJSONObject(i)?.optJSONObject("volumeInfo")?.optJSONObject("imageLinks")
            listOf("extraLarge","large","medium","small","thumbnail","smallThumbnail")
                .firstNotNullOfOrNull { field -> links?.optString(field)?.replaceFirst("http://","https://")
                    ?.takeIf { it.startsWith("https://") } }
        }
    }
    private suspend fun openLibrary(b:Book):String? {
        delay((nextOpen-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        nextOpen=android.os.SystemClock.elapsedRealtime()+1100
        val url="https://openlibrary.org/search.json".toHttpUrl().newBuilder()
            .addQueryParameter("title",b.title).addQueryParameter("fields","cover_i")
            .addQueryParameter("limit","5")
        if(b.author.isNotBlank()) url.addQueryParameter("author",b.author)
        val req=Request.Builder().url(url.build()).header("User-Agent","LuminaRead/0.6 (Android)").build()
        return openClient.newCall(req).execute().use { reply ->
            if(!reply.isSuccessful) throw java.io.IOException()
            val docs=JSONObject(reply.body!!.string()).getJSONArray("docs")
            (0 until docs.length()).firstNotNullOfOrNull { i ->
                val id=docs.getJSONObject(i).optLong("cover_i")
                if(id>0) "https://covers.openlibrary.org/b/id/$id-L.jpg?default=false" else null
            }
        }
    }
    suspend fun online(b:Book,alternate:Boolean=false):String?=withContext(Dispatchers.IO) {
        val key="v6"+b.id+b.modified
        if(!alternate && System.currentTimeMillis()-cache.getLong("t$key",0)<(if(cache.contains(key)) 604800000L else 21600000L))
            return@withContext cache.getString(key,null)
        delay(140)
        gate.withLock {
            ensureActive()
            var link:String?=null
            if(!alternate && System.currentTimeMillis()>=nextBooks) {
                try { link=google(b) }
                catch(e:Exception) {
                    nextBooks=System.currentTimeMillis()+if(e.message?.endsWith("429")==true) 900000L else 30000L
                }
            }
            if(link==null) link=openLibrary(b)
            cache.edit().putLong("t$key",System.currentTimeMillis()).putString(key,link).apply()
            link
        }
    }
}

