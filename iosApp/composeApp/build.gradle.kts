plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "OpenWebUI"
            isStatic = true
        }
    }

    sourceSets {
        commonMain {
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
