import java.util.Properties
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.Exec
import org.gradle.internal.jvm.Jvm

val worldlineProps = Properties().apply {
    rootProject.file("playtest/release/worldline.properties").reader(Charsets.UTF_8).use { load(it) }
}
val worldlineVersion = worldlineProps.getProperty("version")?.trim()
    ?: error("missing version in playtest/release/worldline.properties")

group = "org.lazuria"
version = worldlineVersion
layout.buildDirectory.set(rootProject.layout.projectDirectory.dir(".worldline/gradle-build/${project.name}"))

val packageEngineTask = rootProject.tasks.findByName("packageEngine")
    ?: rootProject.tasks.register("packageEngine", Exec::class.java) {
        group = "build"
        description = "Builds deterministic Worldline engine jars via gate/Gate.java."
        workingDir = rootProject.projectDir
        val javaExe = Jvm.current().javaExecutable.absolutePath
        commandLine(javaExe, "-Xmx1g", "gate/Gate.java", "package-engine")
    }.get()

val distDir = rootProject.layout.projectDirectory.dir(".worldline/dist/engine")
val mainJarFile = distDir.file("${project.name}-$worldlineVersion.jar").asFile
val sourcesJarFile = distDir.file("${project.name}-$worldlineVersion-sources.jar").asFile
val javadocJarFile = distDir.file("${project.name}-$worldlineVersion-javadoc.jar").asFile
val sourceOnlyProvider = project.findProperty("worldline.sourceOnly") == "true"

if (!sourceOnlyProvider) {
    extensions.configure(org.gradle.api.plugins.JavaPluginExtension::class.java) {
        val compat = if (project.name == "worldline-runner" || project.name == "worldline-cli") {
            JavaVersion.VERSION_21
        } else {
            JavaVersion.VERSION_1_8
        }
        sourceCompatibility = compat
        targetCompatibility = compat
    }
    tasks.matching {
        it.name == "compileJava" || it.name == "processResources" || it.name == "classes"
            || it.name == "jar" || it.name == "test"
    }.configureEach {
        enabled = false
    }
    listOf("apiElements", "runtimeElements").forEach { cfgName ->
        configurations.findByName(cfgName)?.let { cfg ->
            cfg.outgoing.artifacts.clear()
            cfg.outgoing.artifact(mainJarFile) {
                builtBy(packageEngineTask)
            }
        }
    }
}

val stagingDirProp = providers.gradleProperty("worldline.stagingRepo")
    .orElse(System.getProperty("worldline.stagingRepo")
        ?: rootProject.layout.buildDirectory.dir("central-m2").get().asFile.absolutePath)

extensions.configure(PublishingExtension::class.java) {
    publications.create("maven", MavenPublication::class.java) {
        groupId = "org.lazuria"
        artifactId = project.name
        version = worldlineVersion

        if (sourceOnlyProvider) {
            pom.packaging = "pom"
            artifact(sourcesJarFile) {
                classifier = "sources"
                builtBy(packageEngineTask)
            }
        } else {
            from(components.getByName("java"))
            artifact(sourcesJarFile) {
                classifier = "sources"
                builtBy(packageEngineTask)
            }
            artifact(javadocJarFile) {
                classifier = "javadoc"
                builtBy(packageEngineTask)
            }
        }

        pom {
            name.set("Worldline (${project.name})")
            description.set(project.description ?: "Deterministic verification oracle module ${project.name}")
            url.set("https://github.com/Project-Lazuria/Worldline")
            licenses {
                license {
                    name.set("MIT License")
                    url.set("https://opensource.org/license/mit")
                }
            }
            developers {
                developer {
                    id.set("lazuria")
                    name.set("Project Lazuria maintainers")
                    url.set("https://lazuria.org")
                }
            }
            scm {
                connection.set("scm:git:https://github.com/Project-Lazuria/Worldline.git")
                developerConnection.set("scm:git:ssh://git@github.com/Project-Lazuria/Worldline.git")
                url.set("https://github.com/Project-Lazuria/Worldline")
            }
        }
    }
    repositories {
        maven {
            name = "centralStaging"
            url = uri(stagingDirProp.get())
        }
    }
}
