package br.com.luminaread.reader

internal data class Bookmark(val index:Int,val offset:Int=0) {
    fun encode(pdf:Boolean)=if(pdf) "pdf:$index" else "texto:$index:$offset"
    companion object {
        fun restore(position:String?,last:Int):Bookmark {
            val parts=position.orEmpty().split(':')
            val page=(parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0,last)
            val shift=(parts.getOrNull(2)?.toIntOrNull() ?: 0).coerceIn(0,100000)
            return Bookmark(page,shift)
        }
    }
}
