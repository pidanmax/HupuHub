plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.sqldelight)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)

    androidTarget()
    jvm("desktop")

    // iOS 与 macOS (Apple Silicon) 共用 appleMain：同一套 Swift 侧依赖入口
    // (IosDependencies / IosCookieStorage) 与 Darwin 网络、Native SQLite 驱动。
    listOf(iosX64(), iosArm64(), iosSimulatorArm64(), macosArm64()).forEach { appleTarget ->
        appleTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        commonMain.dependencies {
            implementation(libs.ktor.client.core)
            implementation(libs.ksoup)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.koin.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.sqldelight.coroutines.extensions)
        }
        androidMain.dependencies {
            implementation(libs.koin.android)
            implementation(libs.koin.androidx.compose)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.sqldelight.android.driver)
            implementation(libs.ktor.client.okhttp)
        }
        val desktopMain by getting {
            dependencies {
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.sqldelight.sqlite.driver)
                implementation(libs.ktor.client.okhttp)
            }
        }
        // iosMain / macosMain 共用 appleMain：两端共用的 Apple 平台依赖与代码只写一份。
        // 显式 creating + dependsOn，不依赖默认层级模板自动生成中间源集
        // （实测 Kotlin 2.0.21 下 appleMain 未被自动创建，报 not found）。
        val appleMain by creating {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.ktor.client.darwin)
                implementation(libs.sqldelight.native.driver)
            }
        }
        listOf("iosX64Main", "iosArm64Main", "iosSimulatorArm64Main", "macosArm64Main")
            .forEach { getByName(it).dependsOn(appleMain) }
    }
}

android {
    namespace = "com.hupux.shared"
    compileSdk = 35
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

sqldelight {
    databases {
        create("HupuDatabase") {
            packageName.set("com.hupux.shared.db")
        }
    }
}
