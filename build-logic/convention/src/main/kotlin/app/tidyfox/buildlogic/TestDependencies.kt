package app.tidyfox.buildlogic

import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/** Unit-test libraries every module gets, so tests look the same everywhere. */
internal fun Project.addUnitTestDependencies() {
    dependencies {
        add("testImplementation", libs.library("junit4"))
        add("testImplementation", libs.library("truth"))
        add("testImplementation", libs.library("turbine"))
        add("testImplementation", libs.library("kotlinx-coroutines-test"))
    }
}
