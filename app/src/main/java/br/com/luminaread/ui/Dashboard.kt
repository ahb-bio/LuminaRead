package br.com.luminaread.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import br.com.luminaread.data.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class Stats(val week:List<Long>,val streak:Int,val month:Int,val year:Int)

internal fun stats(rows:List<Daily>,today:LocalDate):Stats {
    val now=today.toEpochDay()
    val totals=rows.groupBy { it.day }.mapValues { entry -> entry.value.sumOf { it.seconds } }
    val days=(6 downTo 0).map { totals[now-it] ?: 0L }
    var cursor=if(days.last()>0) now else now-1
    var streak=0
    while((totals[cursor] ?: 0)>0) { streak++; cursor-- }
    fun finished(since:LocalDate)=rows.filter { it.completed && it.day in since.toEpochDay()..now }
        .map { it.bookId }.distinct().size
    return Stats(days,streak,finished(today.withDayOfMonth(1)),finished(today.withDayOfYear(1)))
}

private fun duration(seconds:Long)=when {
    seconds<60 -> "$seconds s"
    seconds<3600 -> "${seconds/60} min"
    else -> "${seconds/3600} h ${seconds%3600/60} min"
}

@Composable
private fun Metric(label:String,value:String,modifier:Modifier) {
    Card(modifier,colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text(value,style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.primary)
            Text(label,style=MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun Dashboard(progress:List<Progress>,rows:List<Daily>,books:List<Book>) {
    val today=LocalDate.now()
    val summary=remember(rows,today) { stats(rows,today) }
    val total=progress.sumOf { it.seconds }
    val byId=progress.associateBy { it.bookId }
    val counts=books.groupingBy { byId[it.id]?.status ?: "Não lido" }.eachCount()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,
            color=MaterialTheme.colorScheme.secondaryContainer) {
            Column(Modifier.padding(20.dp)) {
                Text("Sequência de leitura",style=MaterialTheme.typography.labelLarge)
                Text(if(summary.streak==1) "1 dia" else "${summary.streak} dias",style=MaterialTheme.typography.headlineLarge)
                Text(if(summary.week.last()>0) "Hoje você leu por ${duration(summary.week.last())}."
                    else "Leia hoje para manter a sequência.")
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Metric("Concluídos no mês",summary.month.toString(),Modifier.weight(1f))
            Metric("Concluídos no ano",summary.year.toString(),Modifier.weight(1f))
        }
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Metric("Tempo total",duration(total),Modifier.weight(1f))
            Metric("Média diária · 7 dias",duration(summary.week.sum()/7),Modifier.weight(1f))
        }
        Text("Últimos 7 dias",style=MaterialTheme.typography.titleLarge)
        val accent=MaterialTheme.colorScheme.primary
        val quiet=MaterialTheme.colorScheme.surfaceVariant
        val fmt=DateTimeFormatter.ofPattern("EEE",Locale.forLanguageTag("pt-BR"))
        val labels=(6 downTo 0).map { today.minusDays(it.toLong()).format(fmt).trimEnd('.') }
        val spoken=labels.indices.joinToString { labels[it]+" "+duration(summary.week[it]) }
        val peak=summary.week.max().coerceAtLeast(1L)
        Row { summary.week.forEach { sec ->
            Text(if(sec==0L) "–" else if(sec<60) "${sec}s" else "${sec/60}m",Modifier.weight(1f),
                textAlign=androidx.compose.ui.text.style.TextAlign.Center,style=MaterialTheme.typography.labelSmall)
        } }
        Canvas(Modifier.fillMaxWidth().height(132.dp).semantics { contentDescription=spoken }) {
            val cell=size.width/7
            repeat(7) { i ->
                val h=size.height*summary.week[i]/peak
                val x=cell*(i+.22f)
                drawRoundRect(quiet,Offset(x,0f),Size(cell*.56f,size.height),CornerRadius(6.dp.toPx()))
                if(h>0f) drawRoundRect(accent,Offset(x,size.height-h),Size(cell*.56f,h),CornerRadius(6.dp.toPx()))
            }
        }
        Row { labels.forEach { Text(it,Modifier.weight(1f),textAlign=androidx.compose.ui.text.style.TextAlign.Center,
            style=MaterialTheme.typography.labelMedium) } }
        HorizontalDivider()
        Text("Situação da biblioteca",style=MaterialTheme.typography.titleLarge)
        val colors=listOf(accent,Color(0xffce9040),Color(0xff778bc0),Color(0xff9aa39f))
        val groups=listOf("Concluído","Lendo","Quero Ler","Não lido")
        Row(verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(112.dp),contentAlignment=Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(9.dp)) {
                    val stroke=Stroke(15.dp.toPx())
                    if(books.isEmpty()) drawCircle(quiet,style=stroke)
                    var angle=-90f
                    groups.forEachIndexed { i,key ->
                        val sweep=360f*(counts[key] ?: 0)/books.size.coerceAtLeast(1)
                        if(sweep>0) drawArc(colors[i],angle,sweep,false,style=stroke)
                        angle+=sweep
                    }
                }
                Text(books.size.toString(),style=MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.padding(start=18.dp)) {
                groups.forEachIndexed { i,key ->
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Canvas(Modifier.size(10.dp)) { drawCircle(colors[i]) }
                        Text("$key · ${counts[key] ?: 0}",Modifier.padding(6.dp),style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Text("Tempo total inclui o progresso sincronizado. Dias, sequência e conclusões usam registros desta conta neste aparelho a partir da versão 0.3.",
            style=MaterialTheme.typography.bodySmall)
    }
}
