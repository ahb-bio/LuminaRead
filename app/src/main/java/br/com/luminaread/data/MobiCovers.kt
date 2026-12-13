package br.com.luminaread.data

import android.content.Context
import android.graphics.BitmapFactory
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

private const val MAX_BYTES=2*1024*1024
internal fun coverRecords(length:Long,read:(Long,Int)->ByteArray):List<LongRange> {
    if(length<4097) return emptyList()
    val head=read(0,4096)
    fun bytes(pos:Long,n:Int):ByteArray {
        require(pos>=0 && n in 1..65536 && pos+n<=length)
        return if(pos+n<=head.size) head.copyOfRange(pos.toInt(),pos.toInt()+n) else read(pos,n)
    }
    fun ByteArray.uint(i:Int)=((this[i].toInt() and 255) shl 24) or
        ((this[i+1].toInt() and 255) shl 16) or ((this[i+2].toInt() and 255) shl 8) or
        (this[i+3].toInt() and 255)
    val count=(head.uint(74) and 65535)
    val start=head.uint(78).toLong()
    val end=head.uint(86).toLong()
    require(start>=78L+8L*count && end>start)
    val available=head.size-start
    val h=bytes(start,minOf(end-start,if(available>=1536) available else 4096L).toInt())
    if(h.uint(16)!=0x4d4f4249 || h.uint(12) ushr 16!=0) return emptyList()
    val first=h.uint(108)
    if(first !in 1 until count) return emptyList()
    val ex=16+h.uint(20)
    var offset:Int?=null
    if(ex in 16..h.size-12 && h.uint(ex)==0x45585448) {
        var pos=ex+12
        for(n in 0 until h.uint(ex+8).coerceIn(0,256)) {
            if(pos>h.size-12) break
            val size=h.uint(pos+4)
            if(size !in 8..h.size-pos) break
            if(h.uint(pos)==201 && size>=12) { offset=h.uint(pos+8);break }
            pos+=size
        }
    }
    val ids=if(offset!=null && offset in 0 until count-first) listOf(first+offset) else listOf(first,first+1)
    return ids.filter { it<count }.mapNotNull { id ->
        val record=bytes(78L+8L*id,if(id+1<count) 12 else 4)
        val from=record.uint(0).toLong()
        val until=if(id+1==count) length else record.uint(8).toLong()
        if(from>=end && until<=length && until-from in 512..MAX_BYTES.toLong() && until-from<length/2)
            from until until else null
    }
}

internal class MobiCovers(context:Context,private val api:Google,private val drive:Drive) {
    private val dir=File(context.cacheDir,"mobi-covers").apply { mkdirs() }
    private val slots=Semaphore(2)
    private val writes=AtomicInteger()
    private val misses=context.getSharedPreferences("mobi-misses",0)

    suspend fun find(b:Book):File?=withContext(Dispatchers.IO) {
        if(b.format !in setOf("mobi","azw3") || !b.id.matches(Regex("[a-zA-Z0-9_-]+"))) return@withContext null
        val name=b.id+"_"+b.modified.hashCode()
        val image=File(dir,name)
        if(image.isFile) return@withContext image
        if(!b.offline) delay(230)
        if(!b.offline && (!api.canFetchImages || api.key.isBlank() || b.bytes<=4096 || System.currentTimeMillis()-misses.getLong(name,0)<86400000))
            return@withContext null
        slots.withPermit {
            if(image.isFile) return@withPermit image
            val file=if(b.offline) RandomAccessFile(drive.file(b),"r") else null
            file.use { local ->
                val length=local?.length() ?: b.bytes
                val reader={ start:Long, size:Int ->
                    ensureActive()
                    if(local==null) api.range(b.id,start,size) else {
                        local.seek(start)
                        ByteArray(size).also { local.readFully(it) }
                    }
                }
                val ranges=coverRecords(length,reader)
                for(range in ranges) {
                    val data=reader(range.first,(range.last-range.first+1).toInt())
                    val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    BitmapFactory.decodeByteArray(data,0,data.size,bounds)
                    if(bounds.outWidth<95 || bounds.outHeight<bounds.outWidth || bounds.outHeight>bounds.outWidth*2.6) continue
                    val tmp=File.createTempFile("cover",".part",dir)
                    try {
                        val sample=BitmapFactory.Options().apply { inSampleSize=1 }
                        while(bounds.outWidth/sample.inSampleSize>480) sample.inSampleSize*=2
                        val bitmap=BitmapFactory.decodeByteArray(data,0,data.size,sample) ?: continue
                        try {
                            tmp.outputStream().use { stream ->
                                if(!bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,82,stream))
                                    throw java.io.IOException()
                            }
                        } finally { bitmap.recycle() }
                        tmp.renameTo(image)
                    } finally { tmp.delete() }
                    if(writes.getAndIncrement()%48==0) prune()
                    return@withPermit image.takeIf { it.isFile }
                }
                misses.edit().putLong(name,System.currentTimeMillis()).apply()
                null
            }
        }
    }

    private fun prune() {
        var total=0L
        dir.listFiles()?.filterNot { it.name.endsWith(".part") }?.sortedByDescending { it.lastModified() }
            ?.forEach { total+=it.length();if(total>96L*1024*1024) it.delete() }
    }
}

