plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "ququla-world"

val pluginsDir = file("plugins")
if (pluginsDir.isDirectory) {
    pluginsDir.listFiles()
        ?.filter { it.isDirectory && file("${it.path}/build.gradle.kts").isFile }
        ?.sortedBy { it.name }
        ?.forEach { dir ->
            include(":plugins:${dir.name}")
        }
}
