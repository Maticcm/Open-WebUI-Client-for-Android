plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Include the edition in the task inputs so switching builds never reuses a stale constant.
val generateSupporterBuild = tasks.register("generateSupporterBuild") {
    val directory = layout.buildDirectory.dir("generated/supporter/kotlin")
    val supporterEdition = providers.gradleProperty("supporterBuild").orElse("false").get().toBooleanStrict()
    val allowLink = providers.gradleProperty("independentDistribution").orElse("false").get().toBooleanStrict()
    inputs.property("supporterBuild", supporterEdition)
    inputs.property("independentDistribution", allowLink)
    outputs.dir(directory)
    doLast {
        val file = directory.get().file("SupporterBuild.kt").asFile
        file.parentFile.mkdirs()
        file.writeText("""
            internal object SupporterBuild {
                const val enabled = $supporterEdition
                const val allowSupportLink = $allowLink
            }
        """.trimIndent())
    }
}

kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "OWUI"
            isStatic = true
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateSupporterBuild)
            kotlin.srcDir("../../shared/src/commonMain/kotlin")
            resources.srcDir("../../shared/src/commonMain/resources")
            dependencies {
                implementation(libs.multiplatform.foundation)
                implementation("org.jetbrains.compose.material3:material3:1.9.0")
                implementation(libs.kotlinx.coroutines)
                implementation(libs.kotlinx.json)
                implementation("com.doist.x:normalize:1.2.0")
            }
        }
        commonTest {
            kotlin.srcDir("../../shared/src/commonTest/kotlin")
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        iosMain.dependencies {
            implementation("io.ktor:ktor-client-darwin:3.1.3")
        }
    }
}
