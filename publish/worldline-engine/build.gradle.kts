plugins {
    `java-library`
    `maven-publish`
}

description = "Worldline deterministic oracle engine, trace, invariants, and minimization modules."

dependencies {
    api(project(":worldline-api"))
}

apply(from = rootProject.file("publish/conventions.gradle.kts"))
