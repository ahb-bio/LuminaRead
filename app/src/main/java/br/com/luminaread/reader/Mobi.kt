package br.com.luminaread.reader

import java.io.*
import org.jsoup.Jsoup

private fun ByteArray.u(i:Int)=this[i].toInt() and 255
private fun ByteArray.short(i:Int)=u(i)*256+u(i+1)
private fun ByteArray.int(i:Int)=(short(i) shl 16) or short(i+2)
private fun ByteArray.magic(offset:Int,s:String)=size>=offset+s.length &&
    String(this,offset,s.length,Charsets.US_ASCII)==s

internal fun palmDoc(src:ByteArray,limit:Int=65536):ByteArray {
    val out=ByteArray(limit)
    var i=0
    var n=0
    while(i<src.size) {
        val b=src.u(i++)
        when(b) {
            in 1..8 -> repeat(b) { out[n++]=src[i++] }
            in 0..127 -> out[n++]=b.toByte()
            in 128..191 -> {
                val pair=((b and 63) shl 8) or src.u(i++)
                val distance=pair ushr 3
                require(distance in 1..n)
                repeat((pair and 7)+3) { out[n]=out[n-distance]; n++ }
            }
            else -> { out[n++]=32; out[n++]=(b xor 128).toByte() }
        }
    }
    return out.copyOf(n)
}

private class Huff(first:ByteArray) {
    private val prefix=IntArray(256) { first.int(first.int(8)+it*4) }
    private val min=LongArray(33)
    private val max=LongArray(33)
    private val phrases=ArrayList<Pair<Boolean,ByteArray>>()
    private var stored=0
    init {
        require(first.magic(0,"HUFF"))
        for(len in 1..32) {
            val pos=first.int(12)+(len-1)*8
            min[len]=first.int(pos).toLong() and 0xffffffffL
            max[len]=first.int(pos+4).toLong() and 0xffffffffL
        }
    }
    fun add(data:ByteArray) {
        require(data.magic(0,"CDIC"))
        val count=minOf(data.int(8)-phrases.size,1 shl data.int(12))
        require(count in 0..65536 && count+phrases.size<=200000)
        repeat(count) {
            val p=16+data.short(16+it*2)
            val flags=data.short(p)
            val size=flags and 32767
            stored+=size
            require(stored<=MAX_TEXT)
            phrases+=((flags and 32768 != 0) to data.copyOfRange(p+2,p+2+size))
        }
    }
    fun decode(src:ByteArray):ByteArray {
        val out=ByteArrayOutputStream()
        var budget=200000
        fun expand(input:ByteArray,depth:Int) {
            require(depth<32)
            var bit=0
            while(bit<input.size*8) {
                require(--budget>0)
                var window=0L
                for(j in (bit/8)..(bit/8+4))
                    window=(window shl 8) or (if(j<input.size) input.u(j).toLong() else 0L)
                val code=(window ushr (8-bit%8)) and 0xffffffffL
                val entry=prefix[(code ushr 24).toInt()]
                var len=entry and 31
                require(len>0)
                var high=(entry ushr 8).toLong()
                if(entry and 128==0) {
                    while(len<32 && (code ushr (32-len))<min[len]) len++
                    high=max[len]
                }
                bit+=len
                if(bit>input.size*8) break
                val (literal,bytes)=phrases[(high-(code ushr (32-len))).toInt()]
                if(literal) out.write(bytes) else expand(bytes,depth+1)
                require(out.size()<=65536)
            }
        }
        expand(src,0)
        return out.toByteArray()
    }
}

private fun strip(data:ByteArray,flags:Int):ByteArray {
    var end=data.size
    repeat(Integer.bitCount(flags ushr 1)) {
        var size=0
        for(i in maxOf(0,end-4) until end) {
            val b=data.u(i)
            if(b and 128!=0) size=0
            size=(size shl 7) or (b and 127)
        }
        require(size in 1..end)
        end-=size
    }
    if(flags and 1!=0) end-=1+(data.u(end-1) and 3)
    return data.copyOf(end)
}

internal fun mobi(file:File):Publication=RandomAccessFile(file,"r").use { input ->
    input.seek(76)
    val count=input.readUnsignedShort()
    val offsets=LongArray(count+1) {
        if(it==count) input.length() else (input.readInt().toLong() and 0xffffffffL).also { input.skipBytes(4) }
    }
    fun read(src:RandomAccessFile,index:Int,limit:Int):ByteArray {
        require(index in 0 until count)
        val size=offsets[index+1]-offsets[index]
        require(size in 0..limit.toLong())
        src.seek(offsets[index])
        return ByteArray(size.toInt()).also { src.readFully(it) }
    }
    val h=read(input,0,1024*1024)
    require(h.short(12)==0) { "Livro protegido por DRM. Use um exemplar sem proteção." }
    val mobi=h.magic(16,"MOBI")
    val header=if(mobi) h.int(20) else 0
    val encoding=if(mobi && h.int(28)==65001) Charsets.UTF_8 else charset("windows-1252")
    val images=if(header>=96) h.int(108) else -1
    val flags=if(header>=228 && h.size>=244) h.short(242) else 0
    val length=h.int(4)
    val records=h.short(8)
    require(length in 1..MAX_TEXT && records in 1 until count)
    val compression=h.short(0)
    val huff=if(compression==17480) {
        val start=h.int(112)
        val total=h.int(116)
        require(total in 2..minOf(256,count-start))
        Huff(read(input,start,1048576)).apply {
            for(i in 1 until total) add(read(input,start+i,1048576))
        }
    } else null
    val output=ByteArrayOutputStream()
    for(i in 1..records) {
        val data=strip(read(input,i,131072),flags)
        val decoded=when(compression) {
            1 -> data
            2 -> palmDoc(data)
            17480 -> huff!!.decode(data)
            else -> error("Compressão MOBI incompatível.")
        }
        output.write(decoded)
        require(output.size()<=MAX_TEXT+65536)
    }
    require(output.size()>=length)
    val html=String(output.toByteArray(),0,length,encoding)
    val flow=FlowText()
    if(!mobi) html.lineSequence().forEach { flow.paragraph(it) }
    else {
        val doc=Jsoup.parse(html.replace(Regex("(?i)<mbp:pagebreak[^>]*>"),"<pagebreak></pagebreak>"))
        doc.select("title,link,meta").remove()
        flow.append(doc.body()) { img ->
            val ref=img.attr("recindex").toIntOrNull()
                ?: img.attr("src").substringAfter("kindle:embed:","").substringBefore('?').toIntOrNull(32)
            if(images>0 && ref!=null && ref in 1..(count-images)) (images+ref-1).toString() else null
        }
    }
    flow.finish { id -> RandomAccessFile(file,"r").use { read(it,id.toInt(),MAX_IMAGE) } }
}

