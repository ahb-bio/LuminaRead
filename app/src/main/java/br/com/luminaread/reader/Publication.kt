package br.com.luminaread.reader

import org.jsoup.Jsoup
import org.jsoup.nodes.*
import org.jsoup.parser.Parser
import java.io.*
import java.net.URLDecoder
import java.util.Base64
import java.util.zip.ZipFile

data class Block(val text:String, val heading:Boolean=false, val image:String?=null,
                 val italic:Boolean=false)
data class Chapter(val title:String,val start:Int)
data class Publication(val blocks:List<Block>,val chapters:List<Chapter>,
                       val image:(String)->ByteArray? = { null })

internal const val MAX_TEXT=24*1024*1024
internal const val MAX_IMAGE=12*1024*1024
internal fun InputStream.limited(limit:Int):ByteArray = use {
    val out=ByteArrayOutputStream()
    val buffer=ByteArray(16384)
    while(true) {
        val n=read(buffer)
        if(n<0) break
        require(out.size()+n<=limit) { "Conteúdo maior que o limite de leitura." }
        out.write(buffer,0,n)
    }
    out.toByteArray()
}

internal class FlowText {
    val blocks=mutableListOf<Block>()
    private val chapters=mutableListOf<Chapter>()
    fun chapter(name:String="") {
        if(chapters.lastOrNull()?.start==blocks.size) chapters.removeAt(chapters.lastIndex)
        chapters+=Chapter(name.trim().take(120).ifEmpty { "Capítulo "+(chapters.size+1) },blocks.size)
    }
    fun paragraph(text:String,heading:Boolean=false,italic:Boolean=false) {
        val clean=text.trim()
        if(clean.isEmpty()) return
        if(heading) chapter(clean)
        clean.chunked(2400).forEach { blocks+=Block(it,heading,italic=italic) }
    }
    fun append(root:Element, path:(Element)->String?) {
        val line=StringBuilder()
        var heading=false
        var quote=false
        fun flush() {
            paragraph(line.toString().replace(Regex("\\s+")," "),heading,quote)
            line.clear()
            require(blocks.size<200000)
        }
        fun walk(n:Node,depth:Int) {
            require(depth<160)
            if(n is TextNode) { line.append(n.wholeText); return }
            if(n !is Element) return
            val tag=n.normalName().substringAfterLast(':')
            if(tag in setOf("script","style","head","noscript","iframe","object","binary","metadata")) return
            val boundary=n.isBlock || tag in setOf("p","br","title","section","pagebreak","subtitle","v","empty-line","tr")
            if(heading && tag=="br") { line.append(" "); return }
            if(boundary) flush()
            if(tag=="pagebreak") chapter()
            if(tag=="img" || tag=="image") {
                flush()
                path(n)?.let { blocks+=Block(n.attr("alt"),image=it) }
                return
            }
            val oldHeading=heading
            val oldQuote=quote
            if(tag in setOf("h1","h2","title")) heading=true
            if(tag in setOf("blockquote","cite","poem")) quote=true
            if(tag=="li") line.append("• ")
            if(tag=="td") line.append("  ")
            n.childNodes().forEach { walk(it,depth+1) }
            if(boundary) flush()
            heading=oldHeading
            quote=oldQuote
        }
        walk(root,0)
        flush()
    }
    fun finish(loader:(String)->ByteArray?={null}):Publication {
        require(blocks.isNotEmpty()) { "Não foi possível extrair o conteúdo do livro." }
        if(chapters.firstOrNull()?.start!=0) chapters.add(0,Chapter("Início",0))
        val resolved=chapters.filter { it.start<blocks.size }.map { part ->
            val first=blocks[part.start].text
            if(part.title.startsWith("Capítulo ") && first.isNotBlank() && first.length<=100 &&
                part.title.removePrefix("Capítulo ").toIntOrNull()!=null) part.copy(title=first) else part
        }
        return Publication(blocks,resolved,loader)
    }
}

private fun resolve(base:String,href:String):String {
    val raw=URLDecoder.decode(href.substringBefore('#').substringBefore('?').replace("+","%2B"),"UTF-8")
    val path=mutableListOf<String>()
    val dir=if(raw.startsWith('/')) "" else base.substringBeforeLast('/',"")
    for(part in "$dir/$raw".split('/')) when(part) {
        "", "." -> Unit
        ".." -> if(path.isNotEmpty()) path.removeAt(path.lastIndex)
        else -> path+=part
    }
    return path.joinToString("/")
}

private fun epub(file:File):Publication=ZipFile(file).use { zip ->
    var remaining=MAX_TEXT
    fun document(path:String,xml:Boolean):Document {
        val entry=requireNotNull(zip.getEntry(path)) { "Arquivo ausente no EPUB." }
        val bytes=zip.getInputStream(entry).limited(minOf(remaining,8*1024*1024))
        remaining-=bytes.size
        return Jsoup.parse(bytes.inputStream(),null,"",if(xml) Parser.xmlParser() else Parser.htmlParser())
    }
    val container=document("META-INF/container.xml",true)
    val opf=container.selectFirst("*|rootfile")!!.attr("full-path")
    val pkg=document(opf,true)
    val items=pkg.select("*|manifest > *|item").associate { it.attr("id") to resolve(opf,it.attr("href")) }
    val flow=FlowText()
    for(ref in pkg.select("*|spine > *|itemref")) {
        val path=items[ref.attr("idref")] ?: continue
        val doc=document(path,false)
        flow.chapter(doc.title())
        flow.append(doc.body()) { img ->
            val href=listOf("src","href","xlink:href").map { img.attr(it) }.firstOrNull { it.isNotBlank() }
            href?.let { resolve(path,it) }?.takeIf { zip.getEntry(it)!=null }
        }
    }
    flow.finish { name ->
        ZipFile(file).use { archive ->
            archive.getEntry(name)?.let { archive.getInputStream(it).limited(MAX_IMAGE) }
        }
    }
}

fun openPublication(file:File,format:String):Publication {
    if(format=="epub") return epub(file)
    if(format=="mobi" || format=="azw3") return mobi(file)
    val bytes=file.inputStream().limited(MAX_TEXT)
    val flow=FlowText()
    if(format=="fb2") {
        val doc=Jsoup.parse(bytes.inputStream(),null,"",Parser.xmlParser())
        val images=doc.select("*|binary").associate { it.id() to it.text() }
        doc.select("*|body").forEach { body ->
            flow.append(body) { img ->
                img.attributes().firstOrNull { it.key.substringAfterLast(':')=="href" }?.value?.removePrefix("#")
            }
        }
        return flow.finish { id -> images[id]?.let { Base64.getMimeDecoder().decode(it) } }
    }
    val utf=bytes.toString(Charsets.UTF_8)
    val text=when {
        utf.startsWith("\uFFFD\uFFFD") -> bytes.toString(Charsets.UTF_16)
        '\uFFFD' in utf -> bytes.toString(charset("windows-1252"))
        else -> utf.removePrefix("\uFEFF")
    }
    val heading=Regex("(?i)^(cap[ií]tulo|parte|chapter|pr[oó]logo|ep[ií]logo)\\b.{0,95}$")
    text.lineSequence().forEach { flow.paragraph(it,heading.matches(it.trim())) }
    return flow.finish()
}

