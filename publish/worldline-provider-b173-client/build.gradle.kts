plugins {
    base
    `maven-publish`
}

description = "Worldline Beta 1.7.3 client runtime provider sources."
extra["worldline.sourceOnly"] = "true"

apply(from = rootProject.file("publish/conventions.gradle.kts"))
