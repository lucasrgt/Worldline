plugins {
    `java-library`
    `maven-publish`
}

description = "Worldline behavioral test runner, fixtures, and reporting runtime."

dependencies {
    api(project(":worldline-api"))
    api(project(":worldline-engine"))
    api(project(":worldline-spec"))
}

apply(from = rootProject.file("publish/conventions.gradle.kts"))
