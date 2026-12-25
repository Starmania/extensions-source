package eu.kanade.tachiyomi.extension.fr.lesporoiniens

import eu.kanade.tachiyomi.source.model.Filter

abstract class SelectFilter(
    name: String,
    private val options: List<Pair<String, String?>>,
) : Filter.Select<String>(name, options.map { it.first }.toTypedArray()) {
    val selected get() = options[state].second
}

class SortFilter :
    SelectFilter(
        "Trier par",
        listOf(
            "Populaires" to "popular",
            "Dernières sorties" to "latest",
            "Cette semaine" to "weekly",
            "Mieux notées" to "rating",
            "Titre" to "title",
        ),
    )

class CategoryFilter :
    SelectFilter(
        "Catégorie",
        listOf(
            "Toutes" to null,
            "Shonen" to "shonen",
            "Seinen" to "seinen",
            "Shojo" to "shojo",
            "Josei" to "josei",
        ),
    )

class StatusFilter :
    SelectFilter(
        "Statut",
        listOf(
            "Tous les statuts" to null,
            "En cours" to "en_cours",
            "Terminé" to "termine",
            "Abandonné" to "abandonne",
            "En pause" to "en_pause",
            "À venir" to "a_venir",
        ),
    )

class TagFilter(tags: List<String>) : Filter.Group<TagCheckBox>("Tags", tags.map(::TagCheckBox)) {
    val selected get() = state.filter { it.state }.joinToString(",") { it.name }.ifEmpty { null }
}

class TagCheckBox(name: String) : Filter.CheckBox(name)
