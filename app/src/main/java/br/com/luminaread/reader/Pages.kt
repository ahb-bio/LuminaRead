package br.com.luminaread.reader

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.compose.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import java.io.File

internal fun <T> pdfFile(file:File,action:(PdfRenderer)->T):T =
    ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use(action) }

@Composable
internal fun PdfPage(file:File,page:Int,style:Appearance,action:(Float)->Unit) {
    var zoom by remember(page) { mutableFloatStateOf(1f) }
    var offset by remember(page) { mutableStateOf(Offset.Zero) }
    var bitmap by remember(page) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(page) { mutableStateOf(false) }
    LaunchedEffect(page) {
        try {
            bitmap=withContext(Dispatchers.IO) {
                pdfFile(file) { pdf -> pdf.openPage(page).use { p ->
                    val scale=2400f/maxOf(p.width,p.height)
                    Bitmap.createBitmap((p.width*scale).toInt().coerceAtLeast(1),
                        (p.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888).apply {
                        eraseColor(android.graphics.Color.WHITE)
                        p.render(this,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }.asImageBitmap()
                } }
            }
        } catch(e:CancellationException) { throw e } catch(_:Exception) { failed=true }
    }
    val filter=when(style.theme) {
        2,3 -> ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
            -1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f, 0f,0f,-1f,0f,255f, 0f,0f,0f,1f,0f)))
        1 -> ColorFilter.tint(style.paper.bg,BlendMode.Modulate)
        else -> null
    }
    Box(Modifier.fillMaxSize().pointerInput(page) {
        detectTapGestures(onDoubleTap={ zoom=if(zoom>1f) 1f else 2f; offset=Offset.Zero },
            onTap={ action(it.x/size.width) })
    }.pointerInput(page) {
        detectTransformGestures { center,pan,factor,_ ->
            val next=(zoom*factor).coerceIn(1f,5f)
            val pivot=center-Offset(size.width/2f,size.height/2f)
            val move=pivot+(offset-pivot)*(next/zoom)+pan
            val x=size.width*(next-1)/2
            val y=size.height*(next-1)/2
            offset=Offset(move.x.coerceIn(-x,x),move.y.coerceIn(-y,y))
            zoom=next
        }
    },contentAlignment=Alignment.Center) {
        bitmap?.let {
            Image(it,"Página ${page+1}",Modifier.fillMaxSize().graphicsLayer {
                scaleX=zoom; scaleY=zoom; translationX=offset.x; translationY=offset.y
            },colorFilter=filter)
        } ?: Text(if(failed) "Erro ao abrir a página" else "Preparando página…",color=style.paper.ink)
    }
}


