package com.jarvis.quest

/**
 * Transforme le texte reconnu par Vosk en commande. Tout ce qui n'est pas une
 * commande musicale est envoyé à Claude.
 */
object CommandParser {

    sealed class Command {
        object PlayMusic : Command()
        object Pause : Command()
        object Next : Command()
        object Previous : Command()
        data class Search(val query: String) : Command()
        data class Ask(val question: String) : Command()
    }

    private val PLAY_MUSIC = setOf(
        "joue de la musique", "joue la musique", "jouer de la musique",
        "mets de la musique", "mets la musique", "lance de la musique", "lance la musique",
        "lance spotify", "ouvre spotify", "reprends", "reprends la musique", "reprendre", "lecture", "joue"
    )
    private val PAUSE = setOf(
        "pause", "mets en pause", "met en pause", "pause la musique", "mets la musique en pause",
        "arrête la musique", "stop la musique", "coupe la musique", "stop"
    )
    private val NEXT = setOf(
        "suivant", "suivante", "piste suivante", "chanson suivante", "morceau suivant", "titre suivant", "musique suivante"
    )
    private val PREVIOUS = setOf(
        "précédent", "précédente", "piste précédente", "chanson précédente", "morceau précédent",
        "titre précédent", "musique précédente"
    )

    /** "joue X" (avec "sur spotify" facultatif à la fin). */
    private val SEARCH_JOUE = Regex("^(?:joue|jouer)\\s+(.+?)(?:\\s+sur\\s+spotify)?$")

    /** "mets X sur spotify", "lance X sur spotify" : ici "sur spotify" est obligatoire. */
    private val SEARCH_ON_SPOTIFY = Regex("^(?:mets|met|lance)\\s+(.+?)\\s+sur\\s+spotify$")

    fun parse(rawText: String): Command {
        val text = normalize(rawText)
        if (text in PLAY_MUSIC) return Command.PlayMusic
        if (text in PAUSE) return Command.Pause
        if (text in NEXT) return Command.Next
        if (text in PREVIOUS) return Command.Previous

        (SEARCH_JOUE.find(text) ?: SEARCH_ON_SPOTIFY.find(text))?.let { match ->
            var query = match.groupValues[1].trim()
            // "joue la chanson X", "mets l'album X"... : on retire l'article de tête.
            query = query.replace(Regex("^(?:la chanson|le morceau|le titre|l'album|l' album|la musique de|du|de la|des)\\s+"), "")
            if (query.isNotBlank()) return Command.Search(query)
        }
        return Command.Ask(rawText.trim())
    }

    private fun normalize(raw: String): String =
        raw.lowercase()
            .replace(Regex("^(?:jarvis|s'il te plaît|s'il te plait)\\s+"), "")
            .replace(Regex("\\s+(?:s'il te plaît|s'il te plait)$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
