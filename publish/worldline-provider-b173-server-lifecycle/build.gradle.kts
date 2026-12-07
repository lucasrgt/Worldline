plugins {
    `java-library`
    `maven-publish`
}

description = "Worldline Beta 1.7.3 server lifecycle runtime provider."

dependencies {
    api(project(":worldline-api"))
    api(project(":worldline-spec"))
}

apply(from = rootProject.file("publish/conventions.gradle.kts"))
