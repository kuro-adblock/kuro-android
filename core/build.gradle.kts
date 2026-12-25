import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// :core is plain Kotlin/JVM on purpose: no Android plugin, no Android dependencies.
// It must stay portable so it can later be replaced by a Rust core with the same behaviour.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

// Guard for the "no Android in :core" rule. Android classes can't compile here anyway (no Android
// jar on the classpath); this also stops an Android library sneaking in as a dependency.
val checkNoAndroidDependencies = tasks.register("checkNoAndroidDependencies") {
    description = "Fails if :core depends on any Android library."
    group = "verification"
    val components = configurations.runtimeClasspath.map { config ->
        config.incoming.resolutionResult.allComponents.map { it.id.displayName }
    }
    doLast {
        val androidPrefixes = listOf("androidx.", "com.android.", "com.google.android.")
        val offenders = components.get().filter { id -> androidPrefixes.any { id.startsWith(it) } }
        check(offenders.isEmpty()) { ":core must stay platform-neutral, but depends on: $offenders" }
    }
}

tasks.check {
    dependsOn(checkNoAndroidDependencies)
}
