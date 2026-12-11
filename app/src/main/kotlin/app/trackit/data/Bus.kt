package app.trackit.data

import kotlinx.coroutines.flow.MutableStateFlow

/** Small app-wide hand-offs between screens. */
class Bus {
    /** A category or tag just created from inside a form (CT-6), for that form to select. */
    data class Created(val kind: String, val id: Long)
    val created = MutableStateFlow<Created?>(null)

    /** A short message with an optional undo action (TX-4). */
    data class Note(val text: String, val undo: (suspend () -> Unit)? = null, val id: Long = System.nanoTime())
    val note = MutableStateFlow<Note?>(null)

    fun say(text: String, undo: (suspend () -> Unit)? = null) { note.value = Note(text, undo) }
}
