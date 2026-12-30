package dev.lhpalma.notificarias.data

/** Recognizes the placeholder some apps put where a deleted message used to be. */
object DeletionNotice {
    private val phrases = setOf(
        "mensagem apagada", "esta mensagem foi apagada", "essa mensagem foi apagada",
        "mensagem excluída", "esta mensagem foi excluída",
        "message deleted", "this message was deleted", "this message has been deleted",
    )

    /** Compares the whole text, so a chat about deleted messages is not mistaken for a notice. */
    fun matches(text: String) = text.lowercase().trim { !it.isLetter() } in phrases
}
