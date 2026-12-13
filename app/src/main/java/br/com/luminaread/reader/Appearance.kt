package br.com.luminaread.reader

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import br.com.luminaread.R

internal data class Paper(val name:String,val bg:Color,val ink:Color)
internal val papers=listOf(
    Paper("Branco",Color.White,Color(0xff222321)),
    Paper("Sépia",Color(0xfff6ecd6),Color(0xff44372a)),
    Paper("Cinza",Color(0xff26292d),Color(0xffe2e3e1)),
    Paper("AMOLED",Color.Black,Color(0xffe1dfda))
)
private val families=listOf("Sistema","Merriweather","Inter","JetBrains Mono")
private val fonts=listOf(FontFamily.Default,FontFamily(Font(R.font.merriweather)),
    FontFamily(Font(R.font.inter)),FontFamily(Font(R.font.jetbrainsmono)))

internal class Appearance(private val prefs:SharedPreferences) {
    var justify by mutableStateOf(prefs.getBoolean("justify",false))
    var font by mutableIntStateOf(prefs.getInt("font",1))
    var theme by mutableIntStateOf(prefs.getInt("theme",1))
    var size by mutableFloatStateOf(prefs.getFloat("size",19f))
    var spacing by mutableFloatStateOf(prefs.getFloat("spacing",1.55f))
    var margin by mutableFloatStateOf(prefs.getFloat("margin",24f))
    val paper get()=papers[theme]
    val family get()=fonts[font]
    fun save() {
        prefs.edit().putBoolean("justify",justify).putInt("font",font).putInt("theme",theme).putFloat("size",size)
            .putFloat("spacing",spacing).putFloat("margin",margin).apply()
    }
}

@Composable
internal fun Options(style:Appearance,pdf:Boolean) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
        .navigationBarsPadding().padding(horizontal=20.dp,vertical=12.dp)) {
        Text("Aparência",style=MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth().padding(vertical=16.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
            papers.forEachIndexed { index,p ->
                Column(Modifier.clickable { style.theme=index },horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.size(44.dp).background(p.bg,CircleShape).border(
                        if(index==style.theme) 3.dp else 1.dp,
                        if(index==style.theme) MaterialTheme.colorScheme.primary else Color.Gray,CircleShape),
                        contentAlignment=Alignment.Center) { Text("Aa",color=p.ink) }
                    Text(p.name,style=MaterialTheme.typography.labelMedium)
                }
            }
        }
        if(pdf) {
            Text("Use dois dedos para ampliar e arraste para mover a página. Os temas escuros invertem as cores.")
            return@Column
        }
        Text("A tarde se abriu sobre o mar.",Modifier.fillMaxWidth().background(style.paper.bg,
            RoundedCornerShape(12.dp)).padding(horizontal=style.margin.dp,vertical=12.dp),
            fontFamily=style.family,fontSize=style.size.sp,lineHeight=(style.size*style.spacing).sp,
            color=style.paper.ink)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            families.forEachIndexed { i,name ->
                FilterChip(style.font==i,{ style.font=i },{ Text(name,fontFamily=fonts[i]) })
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("Justificar texto",Modifier.weight(1f))
            Switch(checked=style.justify,onCheckedChange={ style.justify=it })
        }
        Text("Tamanho da letra · ${style.size.toInt()} sp")
        Slider(style.size,{ style.size=it },valueRange=12f..32f,steps=19)
        Text("Entrelinhas · %.2f×".format(style.spacing))
        Slider(style.spacing,{ style.spacing=it },valueRange=1.2f..2f,steps=15)
        Text("Margens · ${style.margin.toInt()} dp")
        Slider(style.margin,{ style.margin=it },valueRange=8f..52f,steps=21)
    }
}
