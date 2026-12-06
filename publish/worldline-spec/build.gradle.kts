plugins {
    `java-library`
    `maven-publish`
}

description = "Worldline behavioral specification model and authoring API."

dependencies {
    api(project(":worldline-api"))
}

apply(from = rootProject.file("publish/conventions.gradle.kts"))
