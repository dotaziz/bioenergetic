package app.bioenergetic.session

/** Leads a session by voice alone: it says what comes next, starts it, and moves on by itself. */
class Narrator(private val session: Session, private val ending: String, private val say: (String) -> Unit, private val speaking: () -> Boolean) {
    private var said: Any? = null
    private var quiet = 0f

    /** Returns false once everything has been said. */
    fun tick(step: Float): Boolean {
        if (session.paused) {
            // Resuming says the line again, since it was cut short.
            said = null
            return true
        }
        val moment = listOf(session.index, session.phase, session.round, session.line)
        if (moment != said) {
            said = moment
            quiet = 0f
            when (session.phase) {
                Phase.Watch -> session.exercise.intro
                Phase.Notice -> session.exercise.notice.first()
                Phase.Finished -> ending
                else -> session.line
            }?.let(say)
        }
        if (session.phase == Phase.Settle || session.phase == Phase.Do) {
            session.tick(step)
            return true
        }
        if (!speaking()) quiet += step
        when (session.phase) {
            Phase.Watch -> if (quiet > 3f) session.begin()
            Phase.Notice -> if (quiet > 8f) session.advance()
            else -> if (quiet > 1f) return false
        }
        return true
    }
}
