package io.github.ekkus93.wavelink.audio

/** One audio epoch. Interruption irrevocably invalidates its old PCM. */
internal class FocusGate {
    enum class State { UNAVAILABLE, FOCUSED, TRANSIENT, DUCKED, LOST, FRESH_START }
    @Volatile private var value=State.UNAVAILABLE
    fun state()=value
    fun acceptsAudio()=value==State.FOCUSED
    @Synchronized fun gain() {
        value=when(value) {
            State.UNAVAILABLE,State.FOCUSED -> State.FOCUSED
            State.TRANSIENT,State.DUCKED -> State.FRESH_START
            State.LOST,State.FRESH_START -> value
        }
    }
    @Synchronized fun transientLoss(duck:Boolean) {
        if(value in setOf(State.UNAVAILABLE,State.FOCUSED,State.TRANSIENT,State.DUCKED))
            value=if(duck) State.DUCKED else State.TRANSIENT
    }
    @Synchronized fun permanentLoss() { value=State.LOST }
    fun wireState()=when(value) {
        State.FOCUSED -> "focused"
        State.TRANSIENT -> "lost_transient"
        State.DUCKED -> "ducked"
        State.LOST -> "lost"
        State.FRESH_START -> "lost_transient"
        State.UNAVAILABLE -> "unavailable"
    }
}
