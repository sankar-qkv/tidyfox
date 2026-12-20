package app.tidyfox.core.common

import javax.inject.Qualifier

/**
 * Marks a coroutine scope that lives as long as the app process, for work
 * that must finish even if the screen that started it goes away.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
