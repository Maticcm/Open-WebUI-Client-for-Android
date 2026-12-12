plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    jvmToolchain(17)
    android {
        namespace = "com.maticcm.openwebuiclient.core"
        compileSdk = 36
        minSdk = 24
    }
    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "OpenWebUIShared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.multiplatform.foundation)
            api(libs.kotlinx.coroutines)
            implementation(libs.kotlinx.json)
            implementation("com.doist.x:normalize:1.2.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
