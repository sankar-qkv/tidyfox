package app.tidyfox.core.common

import javax.inject.Qualifier

/**
 * Marks the coroutine dispatcher for blocking disk and MediaStore work.
 * Injected rather than hard-coded so tests can swap in a test dispatcher.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher
