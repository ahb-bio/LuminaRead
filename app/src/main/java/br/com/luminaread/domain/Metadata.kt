package br.com.luminaread.domain

data class Metadata(val title: String, val author: String, val format: String)

fun metadata(name: String): Metadata? {
    val ext = name.substringAfterLast('.', "").lowercase()
    if (ext !in setOf("epub","mobi","azw3","fb2","txt","pdf")) return null
    val parts = name.substringBeforeLast('.').replace('_',' ')
        .replace(Regex("\\s+"), " ").trim().split(Regex(" [-–—] "), limit = 2)
    return Metadata(parts.first().trim().ifBlank { "Sem título" },
        parts.getOrNull(1)?.trim().orEmpty(), ext)
}
