package br.com.luminaread.ui

import android.text.format.Formatter
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import br.com.luminaread.BuildConfig
import br.com.luminaread.data.*
import br.com.luminaread.di.Lumina
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import java.text.Normalizer

private val combiningMarks=Regex("\\p{M}+")
internal fun String.searchKey()=Normalizer.normalize(lowercase(),Normalizer.Form.NFD)
    .replace(combiningMarks,"").trim()

internal fun filtered(books:List<Book>,progress:Map<String,Progress>,query:String,filter:String,
    letter:String="",author:String="",favorites:Set<String> = emptySet()):List<Book> {
    val key=query.searchKey()
    return books.filter { b ->
        val p=progress[b.id]
        (letter.isEmpty() || initial(b.title)==letter) &&
        (author.isEmpty() || b.author==author) &&
        (key.isEmpty() || "${b.title} ${b.author} ${b.format}".searchKey().contains(key)) &&
        when(filter) {
            "Todos" -> true
            "Para ler" -> b.id in favorites
            "Baixados" -> b.offline
            "Não lidos" -> p==null || p.status=="Quero Ler"
            "Lendo","Quero Ler","Concluído" -> p?.status==filter
            else -> b.format.equals(filter,true)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class,ExperimentalFoundationApi::class)
@Composable
internal fun LibraryScreen(app:Lumina,owner:String,books:List<Book>,progress:Map<String,Progress>,grid:LazyGridState,
    query:String,search:(String)->Unit,filter:String,select:(String)->Unit,busy:Boolean,refreshing:Boolean,active:String,
    fraction:Float,refresh:()->Unit,open:(Book,Boolean)->Unit,remove:(Book)->Unit,
    status:(Book,String)->Unit) {
    var letter by rememberSaveable { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf("") }
    var options by remember { mutableStateOf(false) }
    val prefs=remember { app.getSharedPreferences("reading_lists",0) }
    var favorites by remember(owner) { mutableStateOf(prefs.getStringSet(owner,emptySet()).orEmpty().toSet()) }
    var favorite by remember(owner) { mutableStateOf<Book?>(null) }
    fun toggle(book:Book) {
        favorites=if(book.id in favorites) favorites-book.id else favorites+book.id
        prefs.edit().putStringSet(owner,favorites).apply()
        favorite=null
    }
    favorite?.let { entry ->
        val label=if(entry.id in favorites) "Remover dos favoritos" else "Adicionar aos favoritos"
        AlertDialog(onDismissRequest={ favorite=null },title={ Text(entry.title,maxLines=3) },
            text={ Text("Lista Para ler") },confirmButton={ TextButton(onClick={ toggle(entry) }) { Text(label) } },
            dismissButton={ TextButton(onClick={ favorite=null }) { Text("Cancelar") } })
    }
    if(options) BookFilters(books,letter,author,{ options=false }) { l,a ->
        letter=l;author=a;options=false;select(filter)
    }
    val plain=query.isBlank() && filter=="Todos" && letter.isEmpty() && author.isEmpty()
    val results by produceState<List<Book>>(emptyList(),books,progress,query,filter,letter,author,favorites) {
        if(!plain) {
            if(query.isNotBlank()) delay(120)
            value=withContext(Dispatchers.Default) { filtered(books,progress,query,filter,letter,author,favorites) }
        }
    }
    val shown=if(plain) books else results
    val recent=remember(books,progress) { books.filter { progress[it.id]?.status=="Lendo" }
        .sortedByDescending { progress[it.id]?.accessed } }
    var details by remember { mutableStateOf<String?>(null) }
    val b=remember(books,details) { details?.let { id -> books.find { it.id==id } } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns=(maxWidth.value/102).toInt().coerceIn(4,9)
        PullToRefreshBox(refreshing,refresh,Modifier.fillMaxSize()) {
            LazyVerticalGrid(GridCells.Fixed(columns),state=grid,modifier=Modifier.fillMaxSize(),
                horizontalArrangement=Arrangement.spacedBy(9.dp),verticalArrangement=Arrangement.spacedBy(14.dp),
                contentPadding=PaddingValues(start=12.dp,end=12.dp,bottom=32.dp)) {
                item(span={ GridItemSpan(maxLineSpan) }) {
                    Column {
                        OutlinedTextField(query,search,Modifier.fillMaxWidth(),singleLine=true,
                            shape=RoundedCornerShape(18.dp),placeholder={ Text("Título, autor ou formato") },
                            trailingIcon={ TextButton(onClick={ options=true }) { Text("Filtros") } })
                        if(letter.isNotEmpty() || author.isNotEmpty()) Row(verticalAlignment=Alignment.CenterVertically) {
                            Text(listOf(letter,author).filter { it.isNotEmpty() }.joinToString(" · "),
                                Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                            TextButton(onClick={ letter="";author="";select(filter) }) { Text("Limpar filtros") }
                        }
                        LazyRow(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                            items(listOf("Todos","Lendo","Baixados","Não lidos","Para ler")) {
                                FilterChip(filter==it,{ select(it) },{ Text(it) })
                            }
                        }
                    }
                }
                if(recent.isNotEmpty() && query.isBlank() && filter=="Todos" && letter.isEmpty() && author.isEmpty()) item(span={ GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text("Continuar lendo",style=MaterialTheme.typography.titleLarge)
                        LazyRow(Modifier.padding(top=12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            items(recent,key={ it.id }) { entry ->
                                val pct=progress.getValue(entry.id).percent.toInt()
                                Card(onClick={ open(entry,true) },enabled=!busy,modifier=Modifier.width(282.dp),
                                    colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.secondaryContainer)) {
                                    Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Cover(app,entry,Modifier.width(60.dp))
                                        Column(Modifier.padding(start=14.dp)) {
                                            Text(entry.title,maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
                                            Text("$pct% lido",style=MaterialTheme.typography.labelMedium)
                                            LinearProgressIndicator(progress={ pct/100f },modifier=Modifier.fillMaxWidth().padding(top=10.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item(span={ GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(if(shown.size==1) "1 livro" else "${shown.size} livros",Modifier.weight(1f),
                            style=MaterialTheme.typography.titleMedium)
                        TextButton(enabled=!busy,onClick=refresh) { Text("Atualizar") }
                    }
                }
                if(shown.isEmpty() && !busy && !refreshing) item(span={ GridItemSpan(maxLineSpan) }) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(22.dp)) {
                            Text(if(books.isEmpty()) "Comece sua biblioteca" else "Nenhum resultado",
                                style=MaterialTheme.typography.titleLarge)
                            Text(when {
                                books.isNotEmpty() -> "Experimente outro título ou filtro."
                                BuildConfig.API_KEY.isBlank() -> "Abra um arquivo ou atualize a biblioteca para consultar a pasta pública do Drive."
                                else -> "Abra um arquivo ou arraste para baixo para atualizar o Drive."
                            },Modifier.padding(top=8.dp))
                            if(books.isNotEmpty()) TextButton(onClick={ letter="";author="";search("");select("Todos") }) { Text("Ver todos") }
                        }
                    }
                }
                items(shown,key={ it.id }) { book ->
                    Column(Modifier.combinedClickable(onClick={ details=book.id },
                        onLongClickLabel="Favoritos",onLongClick={ favorite=book })) {
                        Box {
                            Cover(app,book,Modifier.fillMaxWidth())
                            val mark=(if(book.id in favorites) "♥ " else "")+if(book.offline) "↓" else "☁"
                            Text(mark,Modifier.align(Alignment.BottomEnd).padding(3.dp)
                                .background(Color(0xda122724),RoundedCornerShape(7.dp)).padding(horizontal=5.dp),
                                color=Color.White,fontSize=11.sp,lineHeight=17.sp)
                        }
                        if(active==book.id) LinearProgressIndicator(progress={ fraction })
                        Text(book.title,Modifier.padding(top=6.dp),maxLines=2,overflow=TextOverflow.Ellipsis,
                            fontSize=12.sp,lineHeight=15.sp,fontWeight=FontWeight.Medium)
                        if(book.author.isNotBlank()) Text(book.author,maxLines=1,overflow=TextOverflow.Ellipsis,
                            fontSize=10.sp,lineHeight=14.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if(b!=null) ModalBottomSheet(onDismissRequest={ details=null },
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        var confirm by remember(b.id) { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(b.title,style=MaterialTheme.typography.headlineSmall)
            Text(listOf(b.author,b.format.uppercase(),if(b.bytes>=0) Formatter.formatShortFileSize(app,b.bytes) else "")
                .filter { it.isNotBlank() }.joinToString(" · "))
            TextButton(onClick={ toggle(b) }) {
                Text(if(b.id in favorites) "♥ Remover de Para ler" else "♡ Adicionar aos favoritos · Para ler")
            }
            val p=progress[b.id]
            Text(p?.let { "${it.status} · ${it.percent.toInt()}%" } ?: "Ainda não lido")
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                listOf("Lendo","Concluído").forEach { label ->
                    FilterChip(p?.status==label,{ status(b,label) },{ Text(label) },enabled=!busy)
                }
            }
            if(active==b.id) LinearProgressIndicator(progress={ fraction },modifier=Modifier.fillMaxWidth())
            Button(onClick={ details=null; open(b,true) },modifier=Modifier.fillMaxWidth(),enabled=!busy) { Text("Ler") }
            if(!b.offline) OutlinedButton(onClick={ details=null;open(b,false) },modifier=Modifier.fillMaxWidth(),enabled=!busy) { Text("Baixar") }
            else TextButton(onClick={ confirm=true },enabled=!busy) { Text("Remover do aparelho") }
        }
        if(confirm) Confirm("Remover esta cópia?",
            if(b.id.startsWith("local_")) "O original e seu progresso serão mantidos. Importe o arquivo novamente para ler."
            else "O livro continua no Drive e o progresso será mantido.",
            { confirm=false },{ details=null; remove(b) })
    }
}

@Composable
private fun Cover(app:Lumina,b:Book,modifier:Modifier) {
    var model by remember(b) { mutableStateOf(app.covers.recall(b)) }
    var stage by remember(b) { mutableIntStateOf(0) }
    LaunchedEffect(b,stage) {
        if(stage==0 && model!=null && !b.offline) return@LaunchedEffect
        val next=when {
            stage>=3 -> null
            stage==0 && b.id.startsWith("local_") -> app.covers.embedded(b) ?: app.covers.local(b)
            b.id.startsWith("local_") -> null
            stage==0 -> app.covers.local(b) ?: b.thumbnail ?: app.covers.embedded(b)
                ?: runCatching { app.covers.online(b) }.getOrNull()
            stage==1 -> app.covers.embedded(b) ?: runCatching { app.covers.online(b) }.getOrNull()
            else -> runCatching { app.covers.online(b,true) }.getOrNull()
        }
        ensureActive()
        model=next
        app.covers.rememberCover(b,next)
    }
    val palette=listOf(0xff27685f,0xff994d28,0xff304678,0xff82415e,0xff3f5540,0xff623f72,0xff245a7b)
    val base=Color(palette[(b.title.hashCode() and Int.MAX_VALUE)%palette.size])
    Box(modifier.aspectRatio(.69f).shadow(3.dp,RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp))
        .background(Brush.linearGradient(listOf(base,Color(0xff1c2228))))) {
        Canvas(Modifier.fillMaxSize()) {
            val w=size.width
            val h=size.height
            val gold=Color(0xffffdf9a)
            val cx=if(b.title.hashCode() and 1==0) w*.28f else w*.72f
            val cy=h*.9f
            val origin=androidx.compose.ui.geometry.Offset(cx,cy)
            drawCircle(gold.copy(alpha=.15f),w*.31f,origin)
            repeat(6) { n ->
                drawCircle(gold.copy(alpha=.44f),w*(.16f+.065f*n),origin,
                    style=androidx.compose.ui.graphics.drawscope.Stroke(w*.008f))
            }
            drawLine(gold.copy(alpha=.55f),androidx.compose.ui.geometry.Offset(w*.06f,h*.043f),
                androidx.compose.ui.geometry.Offset(w*.94f,h*.043f),w*.009f)
        }
        Column(Modifier.padding(horizontal=7.dp,vertical=9.dp)) {
            Text(b.title,color=Color.White,fontFamily=FontFamily.Serif,maxLines=4,
                overflow=TextOverflow.Ellipsis,fontSize=11.sp,lineHeight=13.sp)
            Text(b.author,Modifier.padding(top=8.dp),color=Color(0xffebdfbf),maxLines=2,fontSize=9.sp,lineHeight=11.sp)
        }
        if(model!=null) AsyncImage(model,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,
            onError={
                val next=when {
                    stage>=2 || model is java.io.File -> if(stage>=2) 3 else 2
                    model==b.thumbnail -> 1
                    else -> 2
                }
                model=null
                app.covers.rememberCover(b,null)
                stage=next
            })
    }
}

internal fun initial(title:String):String {
    val c=title.searchKey().firstOrNull { it.isLetterOrDigit() }
    return if(c!=null && c in 'a'..'z') c.uppercase() else "#"
}

@Composable
private fun BookFilters(books:List<Book>,letter:String,author:String,dismiss:()->Unit,apply:(String,String)->Unit) {
    var l by remember { mutableStateOf(letter) }
    var a by remember { mutableStateOf(author) }
    var term by remember { mutableStateOf("") }
    val names=remember(books) { books.map { it.author }.filter { it.isNotBlank() }.distinct()
        .map { it to it.searchKey() }.sortedBy { it.second } }
    val results=remember(names,term) { val q=term.searchKey(); names.filter { q in it.second } }
    AlertDialog(onDismissRequest=dismiss,title={ Text("Filtrar livros") },text={
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=430.dp)) {
            item {
                Text("Inicial do título")
                LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    items(listOf("","#")+('A'..'Z').map { it.toString() }) { c ->
                        FilterChip(l==c,{ l=if(l==c) "" else c },{ Text(c.ifBlank { "Todas" }) })
                    }
                }
                OutlinedTextField(term,{ term=it },label={ Text("Buscar autor") },singleLine=true)
                TextButton(onClick={ a="";term="" }) { Text(if(a.isBlank()) "Todos os autores" else "Limpar · $a") }
            }
            items(results) { (name,_) ->
                Text(if(name==a) "✓ $name" else name,Modifier.fillMaxWidth().clickable { a=name }
                    .padding(vertical=11.dp),color=if(name==a) MaterialTheme.colorScheme.primary else LocalContentColor.current)
            }
        }
    },confirmButton={ TextButton(onClick={ apply(l,a) }) { Text("Aplicar") } },
        dismissButton={ TextButton(onClick=dismiss) { Text("Cancelar") } })
}
