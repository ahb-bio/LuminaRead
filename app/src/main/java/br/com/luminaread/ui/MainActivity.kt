package br.com.luminaread.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.luminaread.BuildConfig
import br.com.luminaread.data.*
import br.com.luminaread.di.Lumina
import br.com.luminaread.reader.*
import kotlinx.coroutines.*

private val light=lightColorScheme(primary=Color(0xff226454),onPrimary=Color.White,
    secondaryContainer=Color(0xffcceadd),onSecondaryContainer=Color(0xff133e34),
    background=Color(0xfffaf9f4),surface=Color(0xfffaf9f4),surfaceContainer=Color(0xffeef1eb),
    surfaceContainerLow=Color(0xfff1f3ee),surfaceVariant=Color(0xffe1e9e3))
private val dark=darkColorScheme(primary=Color(0xff9ddac2),onPrimary=Color(0xff073c30),
    secondaryContainer=Color(0xff254d42),onSecondaryContainer=Color(0xffcceadd),
    background=Color(0xff101815),surface=Color(0xff101815),surfaceContainer=Color(0xff192521),
    surfaceContainerLow=Color(0xff192521),surfaceVariant=Color(0xff293a33))

class MainActivity:ComponentActivity() {
    var volumeTurn:((Int)->Unit)?=null
    override fun dispatchKeyEvent(event:android.view.KeyEvent):Boolean {
        val turn=volumeTurn
        val direction=pageDirection(event.keyCode)
        if(turn==null || direction==0) return super.dispatchKeyEvent(event)
        if(event.action==android.view.KeyEvent.ACTION_DOWN && event.repeatCount==0) turn(direction)
        return true
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val app=application as Lumina
        val settings=getSharedPreferences("interface",0)
        setContent {
            var theme by remember { mutableIntStateOf(settings.getInt("theme",0)) }
            val night=theme==2 || (theme==0 && isSystemInDarkTheme())
            MaterialTheme(colorScheme=if(night) dark else light) {
                Home(this,app,theme) { theme=it; settings.edit().putInt("theme",it).apply() }
            }
        }
    }
}

@Composable
private fun Home(activity:ComponentActivity,app:Lumina,theme:Int,setTheme:(Int)->Unit) {
    val accounts=app.accounts
    val scope=rememberCoroutineScope()
    val books by remember { app.dao.books() }.collectAsStateWithLifecycle(emptyList())
    var owner by remember { mutableStateOf(accounts.uid) }
    val rows by remember(owner) { accounts.observe() }.collectAsStateWithLifecycle(emptyList())
    val days by remember(owner) { app.dao.history(owner) }.collectAsStateWithLifecycle(emptyList())
    val progress=remember(rows,owner) { rows.filter { it.uid==owner }.associateBy { it.bookId } }
    var reading by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("Todos") }
    val grid=rememberLazyGridState()
    var busy by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf("") }
    var fraction by remember { mutableFloatStateOf(0f) }
    val notices=remember { SnackbarHostState() }
    fun tell(text:String) { scope.launch { notices.currentSnackbarData?.dismiss(); notices.showSnackbar(text) } }
    fun task(action:suspend ()->Unit) {
        if(busy) return
        busy=true
        scope.launch {
            try { action() }
            catch(e:CancellationException) { throw e }
            catch(_:androidx.credentials.exceptions.GetCredentialCancellationException) { }
            catch(e:Exception) {
                tell(e.message?.takeIf { it.startsWith("Download") || it.startsWith("Selecione") || it.startsWith("Erro Google") ||
                    it.startsWith("Configure") || it.startsWith("Atualize") }
                    ?: "Não foi possível concluir. Confira a conexão e tente novamente.")
            } finally { busy=false; active=""; owner=accounts.uid }
        }
    }
    var refreshing by remember { mutableStateOf(false) }
    fun refresh() {
        if(refreshing) return
        refreshing=true
        scope.launch {
            try { app.drive.refresh() }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) { tell("Não foi possível atualizar todo o Drive. Os livros salvos continuam disponíveis.") }
            finally { refreshing=false }
        }
    }
    DisposableEffect(owner) {
        val sub=if(owner=="guest") null else accounts.listen(owner,scope) {
            tell("Sincronização interrompida. Confira o acesso ao Firestore.")
        }
        onDispose { sub?.remove() }
    }
    LaunchedEffect(owner) {
        if(owner!="guest") runCatching { accounts.sync() }.onFailure {
            if(isActive) tell("Progresso local preservado. A sincronização será repetida.")
        }
    }
    fun open(b:Book,read:Boolean)=task {
        if(!b.offline || withContext(Dispatchers.IO) { !app.drive.file(b).isFile }) {
            if(b.id.startsWith("local_")) error("Selecione novamente o arquivo local no Perfil.")
            active=b.id
            fraction=0f
            app.drive.download(b) { fraction=it }
        }
        if(read) reading=b.id else tell("Livro disponível offline")
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) task { reading=importBook(app,uri).id }
    }
    LaunchedEffect(Unit) { if(reading==null) refresh() }
    val selected=remember(books,reading) { reading?.let { id -> books.find { it.id==id } } }
    if(selected!=null) {
        Reader(activity,app,selected) { reading=null }
        return
    }
    BackHandler(tab!=0) { tab=0 }
    val labels=listOf("Biblioteca","Métricas","Perfil")
    Scaffold(snackbarHost={ SnackbarHost(notices) },bottomBar={
        NavigationBar {
            labels.forEachIndexed { i,label ->
                NavigationBarItem(selected=tab==i,onClick={
                    tab=i
                    if(i==0) scope.launch { grid.scrollToItem(0) }
                },
                    icon={ NavMark(i) },label={ Text(label) })
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=6.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Text(if(tab==0) "Lumina Read" else labels[tab],
                    style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.primary,
                    fontFamily=androidx.compose.ui.text.font.FontFamily.Serif)
            }
            if(busy || refreshing) {
                if(active.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress={ fraction },modifier=Modifier.fillMaxWidth())
            }
            when(tab) {
                0 -> LibraryScreen(app,owner,books,progress,grid,query,{ query=it; scope.launch { grid.scrollToItem(0) } },
                    filter,{ filter=it; scope.launch { grid.scrollToItem(0) } },busy,refreshing,active,fraction,::refresh,
                    ::open,{ b -> task { app.drive.remove(b); tell("Cópia removida do aparelho") } },
                    { b,status -> task {
                        val p=progress[b.id] ?: Progress(owner,b.id,0.0,"",status,0,0)
                        accounts.record(p.copy(status=status,accessed=System.currentTimeMillis(),
                            percent=when(status) { "Concluído"->100.0; "Quero Ler"->0.0; else->if(p.percent==100.0) 0.0 else p.percent },
                            position=if(status=="Quero Ler" || (status=="Lendo" && p.percent==100.0)) "" else p.position))
                        if(owner!="guest") scope.launch { runCatching { accounts.sync() } }
                    } })
                1 -> Dashboard(progress.values.toList(),days.filter { it.uid==owner },books)
                2 -> Profile(app,owner,books,theme,setTheme,busy,refresh=::refresh,importFile={ picker.launch(arrayOf("*/*")) },
                    login={ task { accounts.login(activity); owner=accounts.uid } },
                    logout={ task { accounts.logout() } },
                    sync={ task { accounts.sync(); tell("Progresso sincronizado") } },
                    clear={ task {
                        books.filter { it.offline && !it.id.startsWith("local_") }.forEach { app.drive.remove(it) }
                        tell("Downloads do Drive removidos")
                    } })
            }
        }
    }
}

@Composable
private fun NavMark(i:Int) {
    val ink=LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val u=size.width/24
        fun bar(x:Int,y:Int,w:Int,h:Int)=drawRoundRect(ink,Offset(x*u,y*u),Size(w*u,h*u),CornerRadius(u),style=Stroke(1.6f*u))
        when(i) {
            0 -> { bar(3,4,4,16); bar(10,4,4,16); drawLine(ink,Offset(17*u,5*u),Offset(21*u,20*u),2*u) }
            1 -> { bar(3,13,4,7); bar(10,4,4,16); bar(17,9,4,11) }
            else -> { drawCircle(ink,4*u,Offset(12*u,7*u),style=Stroke(1.7f*u))
                drawArc(ink,180f,180f,false,Offset(4*u,14*u),Size(16*u,13*u),style=Stroke(1.7f*u)) }
        }
    }
}

internal fun pageDirection(code:Int)=when(code) {
    android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> 1
    android.view.KeyEvent.KEYCODE_VOLUME_UP -> -1
    else -> 0
}
