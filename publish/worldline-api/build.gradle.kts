plugins {
    `java-library`
    `maven-publish`
}

description = "Worldline core behavioral contract and evidence API."

dependencies {
}

apply(from = rootProject.file("publish/conventions.gradle.kts"))
