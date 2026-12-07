plugins {
    base
    `maven-publish`
}

description = "Worldline StationAPI runtime provider sources."
extra["worldline.sourceOnly"] = "true"

apply(from = rootProject.file("publish/conventions.gradle.kts"))
