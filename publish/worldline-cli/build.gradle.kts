plugins {
    `java-library`
    `maven-publish`
}

description = "Worldline command-line launcher."

dependencies {
    api(project(":worldline-api"))
    api(project(":worldline-engine"))
    api(project(":worldline-spec"))
    api(project(":worldline-runner"))
}

apply(from = rootProject.file("publish/conventions.gradle.kts"))
