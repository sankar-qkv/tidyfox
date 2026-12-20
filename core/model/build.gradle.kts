// Plain data classes shared by every module: MediaItem, Suggestion, Plan, Action.
// No Android dependency, so anything can use it and tests run on the JVM.
plugins {
    alias(libs.plugins.tidyfox.jvm.library)
}
