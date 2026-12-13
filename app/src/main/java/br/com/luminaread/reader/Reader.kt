package br.com.luminaread.reader

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.view.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import br.com.luminaread.data.*
import br.com.luminaread.di.Lumina
import kotlinx.coroutines.*
import kotlin.math.roundToInt

private data class Opened(val pub:Publication?,val count:Int,val old:Progress?)
private val saves=CoroutineScope(SupervisorJob()+Dispatchers.IO)

@Composable
fun Reader(activity:ComponentActivity,app:Lumina,b:Book,exit:()->Unit) {
    val owner=remember { app.accounts.uid }
    var opened by remember { mutableStateOf<Opened?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    BackHandler { exit() }
    LaunchedEffect(b.id) {
        try {
            opened=withContext(Dispatchers.IO) {
                val file=app.drive.file(b)
                val pub=if(b.format=="pdf") null else openPublication(file,b.format)
                Opened(pub,pub?.blocks?.size ?: pdfFile(file) { it.pageCount },app.dao.get(owner,b.id))
            }
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) {
            error=e.message?.takeIf { it.startsWith("Livro protegido") || it.startsWith("Conteúdo maior") }
                ?: "Não foi possível ler este arquivo. Confira o formato e baixe novamente uma cópia sem DRM."
        }
    }
    val book=opened
    if(book==null) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(28.dp),verticalArrangement=Arrangement.Center) {
                Text(error ?: "Abrindo o livro…")
                TextButton(onClick=exit) { Text("Voltar à biblioteca") }
            }
        }
    } else key(b.id) { Reading(activity,app,b,owner,book,exit) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Reading(activity:ComponentActivity,app:Lumina,b:Book,owner:String,book:Opened,exit:()->Unit) {
    val prefs=remember { Appearance(app.getSharedPreferences("reading",0)) }
    val pdf=book.pub==null
    val old=book.old

    val last=book.count-1
    val bookmark=Bookmark.restore(old?.position,last)
    val start=bookmark.index
    val pages=remember { PageControl(bookmark,old?.position?.startsWith("texto:")==true) }
    var page by rememberSaveable { mutableIntStateOf(start) }
    var controls by rememberSaveable { mutableStateOf(false) }
    var sheet by remember { mutableIntStateOf(0) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val index=if(pdf) page else pages.mark.index
    val current=if(pdf) page else pages.number
    val lastPage=if(pdf) last else pages.leaves.lastIndex
    val end=current==lastPage
    val fraction=if(end) 1f else current.toFloat()/lastPage.coerceAtLeast(1)
    val chapter=if(pdf) "Página ${page+1} de ${book.count}" else
        "${current+1}/${lastPage+1} · "+book.pub?.chapters?.lastOrNull { it.start<=index }?.title.orEmpty()
    fun go(i:Int) {
        if(pdf) page=i.coerceIn(0,last) else pages.turn(i)
    }
    fun tap(x:Float) {
        if(x in .24f.. .76f) controls=!controls
        else go(current+if(x<.5f) -1 else 1)
    }
    val turn by rememberUpdatedState<(Int)->Unit> { direction -> go(current+direction) }
    val host=activity as? br.com.luminaread.ui.MainActivity
    LifecycleResumeEffect(host,sheet) {
        if(sheet==0) host?.volumeTurn={ turn(it) }
        onPauseOrDispose { host?.volumeTurn=null }
    }
    var hint by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(3500); hint=false }
    val win=activity.window
    DisposableEffect(controls,sheet) {
        val bars=WindowCompat.getInsetsController(win,win.decorView)
        val types=WindowInsetsCompat.Type.systemBars()
        bars.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if(controls || sheet!=0) bars.show(types) else bars.hide(types)
        onDispose { bars.show(types) }
    }
    var elapsed by remember { mutableLongStateOf((old?.seconds ?: 0L)*1000) }
    var since by remember { mutableLongStateOf(0L) }
    val save by rememberUpdatedState<(Boolean)->Unit> { cloud ->
        val now=SystemClock.elapsedRealtime()
        val time=elapsed+if(since==0L) 0 else now-since
        val pos=if(pdf) Bookmark(index).encode(true) else "folha:$index:${pages.mark.offset}"
        val p=Progress(owner,b.id,fraction.toDouble()*100,pos,
            if(end) "Concluído" else "Lendo",time/1000,System.currentTimeMillis())
        if(pdf || pages.leaves.isNotEmpty()) saves.launch {
            runCatching {
                app.accounts.record(p)
                if(cloud) app.accounts.sync()
            }
        }
    }
    LifecycleResumeEffect(owner,b.id) {
        since=SystemClock.elapsedRealtime()
        onPauseOrDispose {
            elapsed+=SystemClock.elapsedRealtime()-since
            since=0L
            save(true)
            prefs.save()
        }
    }
    LaunchedEffect(since) {
        if(since!=0L) while(isActive) { delay(30000); save(false) }
    }
    val paper=prefs.paper
    Surface(Modifier.fillMaxSize(),color=paper.bg,contentColor=paper.ink) {
        Box(Modifier.fillMaxSize().displayCutoutPadding()) {
            if(book.pub==null) PdfPage(app.drive.file(b),page,prefs,::tap)
            else TextPages(book.pub,pages,prefs,::tap)
            if(hint && !controls) Surface(Modifier.align(Alignment.BottomCenter).padding(20.dp),
                shape=MaterialTheme.shapes.medium,color=paper.ink,contentColor=paper.bg) {
                Text("Centro para controles · Volume − avança, + volta",Modifier.padding(14.dp))
            }
            if(controls) {
                Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth(),color=paper.bg,contentColor=paper.ink,
                    shadowElevation=3.dp) {
                    Row(Modifier.statusBarsPadding().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
                        TextButton(onClick=exit) { Text("Voltar",color=paper.ink) }
                        Text(b.title,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                        TextButton(onClick={ sheet=1 }) { Text("Aa",fontSize=21.sp,color=paper.ink) }
                    }
                }
                Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth(),color=paper.bg,contentColor=paper.ink,
                    shadowElevation=4.dp) {
                    Column(Modifier.navigationBarsPadding().padding(horizontal=16.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text(chapter,Modifier.weight(1f).clickable(enabled=!pdf) { sheet=2 }.padding(vertical=12.dp),
                                maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text("${((drag ?: fraction)*100).roundToInt()}%")
                        }
                        Slider(drag ?: fraction,{ drag=it },enabled=lastPage>0,onValueChangeFinished={
                            go(((drag ?: fraction)*lastPage).roundToInt()); drag=null
                        })
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                            TextButton(onClick={ tap(0f) }) { Text("Anterior",color=paper.ink) }
                            if(!pdf) TextButton(onClick={ sheet=2 }) { Text("Capítulos",color=paper.ink) }
                            TextButton(onClick={ tap(1f) }) { Text("Próxima",color=paper.ink) }
                        }
                    }
                }
            }
        }
    }
    if(sheet!=0) ModalBottomSheet(onDismissRequest={ prefs.save(); sheet=0 },
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        if(sheet==1) Options(prefs,pdf)
        else LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
            item { Text("Capítulos",Modifier.padding(20.dp),style=MaterialTheme.typography.titleLarge) }
            items(book.pub!!.chapters) { part ->
                Text(part.title,Modifier.fillMaxWidth().clickable { go(pages.leaves.locate(Bookmark(part.start))); sheet=0 }.padding(20.dp))
            }
        }
    }
}
