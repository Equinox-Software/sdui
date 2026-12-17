plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.multiplatform) apply false
}

// CI runners have cores to spare; run test classes in two forks there so the
// unit and UI test suites finish sooner. Local builds stay single-forked -
// this machine is shared and memory-bound.
subprojects {
    tasks.withType<Test>().configureEach {
        if (System.getenv("CI") == "true") {
            maxParallelForks = 2
        }
    }
}
