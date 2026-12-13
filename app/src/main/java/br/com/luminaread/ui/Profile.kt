package br.com.luminaread.ui

import android.text.format.Formatter
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.*
import br.com.luminaread.data.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.luminaread.di.Lumina
import coil3.compose.AsyncImage
import kotlinx.coroutines.*

private val modes=listOf("Sistema","Claro","Escuro")

@Composable
internal fun Confirm(title:String,body:String,dismiss:()->Unit,remove:()->Unit) {
    AlertDialog(onDismissRequest=dismiss,title={ Text(title) },text={ Text(body) },
        confirmButton={ TextButton(onClick=remove) { Text("Remover",color=MaterialTheme.colorScheme.error) } },
        dismissButton={ TextButton(onClick=dismiss) { Text("Cancelar") } })
}

@Composable
internal fun Profile(app:Lumina,owner:String,books:List<Book>,theme:Int,setTheme:(Int)->Unit,
    busy:Boolean,refresh:()->Unit,importFile:()->Unit,login:()->Unit,logout:()->Unit,sync:()->Unit,clear:()->Unit) {
    var confirm by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    var enabled by remember { mutableStateOf(app.accounts.enabled) }
    var pending by remember { mutableStateOf<CloudConfig?>(null) }
    var issue by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var hasKey by remember { mutableStateOf(app.api.key.isNotBlank()) }
    val filePicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            issue=""
            try { pending=withContext(Dispatchers.IO) { readConfig(app,uri) } }
            catch(e:Exception) { issue=e.message?.takeIf { it.startsWith("Pacote") || it.startsWith("Ative") }
                ?: "Selecione o google-services.json do aplicativo Android." }
        }
    }
    val user=app.accounts.profile?.takeIf { it.uid==owner }
    val name=user?.displayName ?: if(user==null) "Convidado local" else "Conta Google"
    val offline=remember(books) { books.filter { it.offline } }
    val sizes by produceState(0L to 0L,offline) {
        value=withContext(Dispatchers.IO) {
            val (imports,downloads)=offline.partition { it.id.startsWith("local_") }
            downloads.sumOf { app.drive.file(it).length() } to imports.sumOf { app.drive.file(it).length() }
        }
    }
    fun bytes(value:Long)=Formatter.formatShortFileSize(app,value)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement=Arrangement.spacedBy(18.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(58.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                        contentAlignment=Alignment.Center) {
                        Text(name.take(1).uppercase(),color=MaterialTheme.colorScheme.onPrimary,
                            style=MaterialTheme.typography.headlineMedium)
                        user?.photoUrl?.let { AsyncImage(it,null,Modifier.fillMaxSize()) }
                    }
                    Column(Modifier.padding(start=14.dp)) {
                        Text(name,style=MaterialTheme.typography.titleLarge)
                        Text(user?.email ?: "Progresso salvo neste aparelho",style=MaterialTheme.typography.bodySmall)
                    }
                }
                if(enabled) {
                    Button(enabled=!busy,onClick=login,modifier=Modifier.fillMaxWidth()) {
                        Text(if(user==null) "Entrar com Google" else "Trocar conta")
                    }
                    if(user!=null) {
                        OutlinedButton(enabled=!busy,onClick=sync) { Text("Sincronizar progresso") }
                        TextButton(enabled=!busy,onClick=logout) { Text("Sair e usar como convidado") }
                    }
                } else {
                    Text("Para habilitar o login Google e sincronizar, importe o arquivo do Firebase deste aplicativo.")
                    OutlinedButton(onClick={ filePicker.launch(arrayOf("*/*")) }) { Text("Importar google-services.json") }
                    if(issue.isNotEmpty()) Text(issue,color=MaterialTheme.colorScheme.error)
                }
            }
        }
        OutlinedButton(onClick=importFile,enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text("Abrir arquivo") }
        Text("Drive e capas",style=MaterialTheme.typography.titleMedium)
        Text(if(hasKey) "Drive API e Google Books com chave configurada." else
            "Pasta pública do Drive e busca de capas com cota compartilhada. Adicione uma chave para usar as APIs do projeto.")
        TextButton(onClick={ key="";editing=true }) { Text(if(hasKey) "Configurar chave" else "Adicionar chave de API") }
        Text("Tema do aplicativo",style=MaterialTheme.typography.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            modes.forEachIndexed { i,label -> FilterChip(i==theme,{ setTheme(i) },{ Text(label) }) }
        }
        HorizontalDivider()
        Text("Armazenamento offline",style=MaterialTheme.typography.titleLarge)
        Text(bytes(sizes.first+sizes.second),style=MaterialTheme.typography.headlineLarge)
        Text("Downloads do Drive · ${bytes(sizes.first)}\nArquivos importados · ${bytes(sizes.second)}")
        OutlinedButton(onClick={ confirm=true },enabled=!busy && sizes.first>0) { Text("Limpar cache de livros") }
        Text("As contas usam os mesmos arquivos neste aparelho. O progresso e as métricas ficam separados. Para remover um arquivo importado, toque na capa na Biblioteca.",
            style=MaterialTheme.typography.bodySmall)
    }
    pending?.let { c ->
        AlertDialog(onDismissRequest={ pending=null },title={ Text("Vincular Firebase?") },
            text={ Text("Projeto: ${c.project}. Ao entrar, sua identidade Google e seu progresso serão vinculados a esse projeto. Use apenas a configuração de confiança do Lumina Read. Para mudar de projeto depois, será preciso limpar os dados do aplicativo.") },
            confirmButton={ TextButton(onClick={
                runCatching { activate(app,c) }.onSuccess { enabled=true }
                    .onFailure { issue="Falha ao iniciar o Firebase." }
                pending=null
            }) { Text("Vincular") } },
            dismissButton={ TextButton(onClick={ pending=null }) { Text("Cancelar") } })
    }
    if(editing) AlertDialog(onDismissRequest={ editing=false;key="" },title={ Text("Chave do Google Cloud") },
        text={ Column {
            Text("Use uma chave restrita a este aplicativo, ao Drive e ao Books. Deixe em branco para voltar à configuração original.")
            OutlinedTextField(key,{ key=it.trim() },singleLine=true,visualTransformation=PasswordVisualTransformation())
        } },confirmButton={ TextButton(enabled=key.isEmpty() || key.matches(Regex("[A-Za-z0-9_-]{30,80}")),onClick={
            app.getSharedPreferences("cloud",0).edit().putString("driveKey",key.ifEmpty { null }).apply()
            key=""; editing=false; hasKey=app.api.key.isNotBlank(); refresh()
        }) { Text("Salvar") } },dismissButton={ TextButton(onClick={ editing=false;key="" }) { Text("Cancelar") } })
    if(confirm) Confirm("Liberar ${bytes(sizes.first)}?",
        "As cópias baixadas do Drive serão removidas para todas as contas deste aparelho. Os arquivos importados e o progresso serão mantidos.",
        { confirm=false },{ confirm=false; clear() })
}
