plugins {
    base
    `maven-publish`
}

description = "Worldline ModLoader and Forge runtime provider sources."
extra["worldline.sourceOnly"] = "true"

apply(from = rootProject.file("publish/conventions.gradle.kts"))
