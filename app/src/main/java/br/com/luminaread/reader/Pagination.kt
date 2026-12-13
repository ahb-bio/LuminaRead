package br.com.luminaread.reader

import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import br.com.luminaread.R
import coil3.compose.AsyncImage
import kotlinx.coroutines.*

internal data class Slice(val block:Int,val from:Int,val until:Int,val top:Int,val char:Int)
internal data class Leaf(val parts:List<Slice>) {
    val start get()=parts.first().let { Bookmark(it.block,it.char) }
}
internal fun List<Leaf>.locate(mark:Bookmark):Int {
    val i=binarySearch { leaf ->
        val p=leaf.start
        if(p.index!=mark.index) p.index.compareTo(mark.index) else p.offset.compareTo(mark.offset)
    }
    return if(i>=0) i else (-i-2).coerceAtLeast(0)
}

internal class PageControl(initial:Bookmark,val legacy:Boolean) {
    var mark by mutableStateOf(initial)
    var leaves by mutableStateOf<List<Leaf>>(emptyList())
    var number by mutableIntStateOf(0)
    var turn:(Int)->Unit={}
    fun select(i:Int) {
        val part=leaves.getOrNull(i) ?: return
        mark=part.start
        number=i
    }
}

private data class Typeset(val width:Int,val height:Int,val face:Typeface,val size:Float,
    val leading:Float,val justified:Boolean) {
    fun layout(b:Block,ink:Int):StaticLayout {
        val paint=TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize=size*if(b.heading) 1.32f else 1f
            color=ink
            typeface=when {
                b.heading -> Typeface.create(face,Typeface.BOLD)
                b.italic -> Typeface.create(face,Typeface.ITALIC)
                else -> face
            }
        }
        return StaticLayout.Builder.obtain(b.text,0,b.text.length,paint,width)
            .setIncludePad(false).setLineSpacing(0f,leading)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setJustificationMode(if(justified && !b.heading) Layout.JUSTIFICATION_MODE_INTER_WORD else Layout.JUSTIFICATION_MODE_NONE)
            .build()
    }
    suspend fun paginate(pub:Publication):List<Leaf> {
        val pages=mutableListOf<Leaf>()
        var parts=mutableListOf<Slice>()
        var y=0
        fun flush() {
            if(parts.isNotEmpty()) pages+=Leaf(parts)
            parts=mutableListOf()
            y=0
        }
        val chapters=pub.chapters.map { it.start }.toHashSet()
        pub.blocks.forEachIndexed { i,b ->
            currentCoroutineContext().ensureActive()
            if(i in chapters || b.image!=null) flush()
            if(b.image!=null) {
                parts+=Slice(i,0,0,0,0)
                flush()
            } else {
                val text=layout(b,0)
                var first=0
                while(first<text.lineCount) {
                    val top=text.getLineTop(first)
                    var end=first
                    while(end<text.lineCount && y+text.getLineBottom(end)-top<=height) end++
                    if(end==first && y>0) { flush();continue }
                    if(end==first) end++
                    parts+=Slice(i,first,end,y,text.getLineStart(first))
                    y+=text.getLineBottom(end-1)-top+(size*.6f).toInt()
                    first=end
                    if(first<text.lineCount) flush()
                }
            }
        }
        flush()
        return pages
    }
}

@Composable
internal fun TextPages(pub:Publication,control:PageControl,style:Appearance,action:(Float)->Unit) {
    val context=LocalContext.current
    val density=LocalDensity.current
    val face=remember(style.font) {
        if(style.font==0) Typeface.DEFAULT else context.resources.getFont(
            listOf(R.font.merriweather,R.font.inter,R.font.jetbrainsmono)[style.font-1])
    }
    val tap by rememberUpdatedState(action)
    val ink=style.paper.ink
    BoxWithConstraints(Modifier.fillMaxSize().padding(vertical=16.dp),contentAlignment=Alignment.Center) {
        val margin=style.margin.dp.coerceAtMost(maxWidth/4)
        val spec=with(density) { Typeset((constraints.maxWidth-2*margin.roundToPx()).coerceAtLeast(1),
            constraints.maxHeight.coerceAtLeast(1),face,style.size.sp.toPx(),style.spacing,style.justify) }
        var ready by remember(spec) { mutableStateOf(false) }
        LaunchedEffect(spec) {
            delay(100)
            val leaves=withContext(Dispatchers.Default) { spec.paginate(pub) }
            var pos=control.mark
            if(control.legacy && control.leaves.isEmpty() && pos.offset>0) {
                val text=spec.layout(pub.blocks[pos.index],0)
                pos=pos.copy(offset=text.getLineStart(text.getLineForVertical(pos.offset)))
            }
            control.leaves=leaves
            control.select(leaves.locate(pos))
            ready=true
        }
        if(!ready) Text("Preparando páginas…",color=ink)
        else key(spec) {
            val leaves=control.leaves
            val pager=rememberPagerState(initialPage=control.number,pageCount={ leaves.size })
            val scope=rememberCoroutineScope()
            DisposableEffect(pager) {
                control.turn={ target -> scope.launch { pager.animateScrollToPage(target.coerceIn(0,leaves.lastIndex)) } }
                onDispose { control.turn={} }
            }
            LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { control.select(it) } }
            HorizontalPager(pager,Modifier.fillMaxSize()) { index ->
                val leaf=leaves[index]
                val image=pub.blocks[leaf.parts.first().block].image
                Box(Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures { tap(it.x/size.width) }
                }.padding(horizontal=margin),contentAlignment=Alignment.Center) {
                    if(image!=null) {
                        val bytes by produceState<ByteArray?>(null,image) {
                            value=withContext(Dispatchers.IO) { runCatching { pub.image(image) }.getOrNull() }
                        }
                        AsyncImage(bytes,"Ilustração",Modifier.fillMaxSize())
                    } else {
                        val layouts=remember(leaf,spec,ink) {
                            leaf.parts.map { spec.layout(pub.blocks[it.block],ink.toArgb()) }
                        }
                        Canvas(Modifier.fillMaxSize()) {
                            val c=drawContext.canvas.nativeCanvas
                            leaf.parts.forEachIndexed { n,part ->
                                val t=layouts[n]
                                val first=t.getLineTop(part.from)
                                c.save()
                                c.translate(0f,(part.top-first).toFloat())
                                c.clipRect(0,first,t.width,t.getLineBottom(part.until-1))
                                t.draw(c)
                                c.restore()
                            }
                        }
                    }
                }
            }
        }
    }
}
