package eu.kanade.tachiyomi.extension.pt.fleurblanche

import eu.kanade.tachiyomi.source.model.Filter

open class SelectFilter(name: String, private val options: List<Pair<String, String>>) : Filter.Select<String>(name, options.map { it.first }.toTypedArray()) {
    val selected get() = options[state].second
}

class OrderFilter :
    SelectFilter(
        "Ordenar por",
        listOf(
            "Mais lidos" to "populares",
            "Atualizados recentemente" to "recentes",
            "Melhor avaliados" to "avaliacao",
            "Título (A–Z)" to "titulo",
        ),
    )

class TypeFilter :
    SelectFilter(
        "Tipo",
        listOf(
            "Todos" to "",
            "Manhwa" to "manhwa",
            "Mangá" to "manga",
            "Manhua" to "manhua",
            "Novel" to "novel",
            "Animação" to "animacao",
        ),
    )

class StatusFilter :
    SelectFilter(
        "Status",
        listOf(
            "Todos" to "",
            "Em andamento" to "em-lancamento",
            "Completo" to "completo",
            "Hiato" to "hiato",
        ),
    )

class GenreCheckBox(name: String, val slug: String) : Filter.CheckBox(name)

class GenreFilter(genres: List<GenreDto>) : Filter.Group<GenreCheckBox>("Gêneros", genres.map { GenreCheckBox(it.name, it.slug) }) {
    val selected get() = state.filter { it.state }.joinToString(",") { it.slug }
}
