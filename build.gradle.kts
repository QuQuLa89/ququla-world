import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jlleitschuh.gradle.ktlint.KtlintExtension

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.shadow) apply false
    alias(libs.plugins.ktlint) apply false
}

subprojects {
    if (!project.path.startsWith(":plugins:")) {
        return@subprojects
    }

    apply(plugin = "org.jetbrains.kotlin.jvm")
    apply(plugin = "com.gradleup.shadow")
    apply(plugin = "org.jlleitschuh.gradle.ktlint")

    group = "com.ququla89.ququlaworld"
    version = "0.1.0"

    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
    }

    dependencies {
        add("compileOnly", rootProject.libs.paper.api)
        if (project.name == "world-core") {
            add("implementation", rootProject.libs.kotlin.stdlib)
        } else {
            add("compileOnly", rootProject.libs.kotlin.stdlib)
            add("testImplementation", rootProject.libs.kotlin.stdlib)
        }
        add("testImplementation", rootProject.libs.kotlin.test.junit5)
        add("testImplementation", rootProject.libs.paper.api)
        add("testRuntimeOnly", rootProject.libs.junit.platform.launcher)
    }

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(25))
    }

    extensions.configure<KotlinJvmProjectExtension> {
        jvmToolchain(25)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_25)
            javaParameters.set(true)
        }
    }

    extensions.configure<KtlintExtension> {
        version.set("1.8.0")
        verbose.set(true)
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }

    tasks.named<ProcessResources>("processResources") {
        val props = mapOf("version" to project.version.toString())
        inputs.properties(props)
        filesMatching(listOf("paper-plugin.yml", "plugin.yml")) {
            expand(props)
        }
    }

    tasks.named<Jar>("jar") {
        archiveClassifier.set("plain")
    }

    tasks.named<ShadowJar>("shadowJar") {
        archiveBaseName.set(project.name)
        archiveVersion.set("")
        archiveClassifier.set("")
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
        mergeServiceFiles()
    }

    tasks.named("build") {
        dependsOn(tasks.named("shadowJar"))
    }
}
