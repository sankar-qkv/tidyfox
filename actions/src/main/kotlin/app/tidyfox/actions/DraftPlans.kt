package app.tidyfox.actions

import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hands a plan from the screen that built it to the review screen, which
 * only receives the plan's id. Drafts live in memory: if Android ends the
 * process, review says the draft expired and the user starts again, which is
 * safe because nothing has been changed yet.
 */
@Singleton
class DraftPlans @Inject constructor() {

    private val drafts = object : LinkedHashMap<String, ActionPlan>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ActionPlan>) = size > MAX_DRAFTS
    }

    @Synchronized
    fun put(plan: ActionPlan): String = UUID.randomUUID().toString().also { drafts[it] = plan }

    @Synchronized
    fun get(id: String): ActionPlan? = drafts[id]

    @Synchronized
    fun remove(id: String) {
        drafts.remove(id)
    }

    private companion object {
        const val MAX_DRAFTS = 8
    }
}
