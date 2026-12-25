import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

val appVersion: String by project

val generateDesktopBuildConfig by tasks.registering {
    val outputDir = layout.buildDirectory.dir("generated/kotlin")
    outputs.dir(outputDir)
    inputs.property("appVersion", appVersion)
    doFirst {
        val dir = outputDir.get().asFile.resolve("com/hupux/desktop")
        dir.mkdirs()
        dir.resolve("BuildConfig.kt").writeText(
            "package com.hupux.desktop\n\nobject BuildConfig {\n    const val VERSION_NAME = \"$appVersion\"\n}\n"
        )
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    dependsOn(generateDesktopBuildConfig)
}


// HupuHub 定稿图标以 base64 文本存仓库，构建时用外部命令解码生成 icon.png / icon.ico
// 脚本 classpath 受限，不用 java.* API，只做文件拼接 + 外部命令解码
val decodeHupuHubIcon by tasks.registering {
    val pngB64Dir = layout.projectDirectory.dir("src/jvmMain/resources/icon-b64")
    val icoB64Dir = layout.projectDirectory.dir("src/jvmMain/resources/icon-ico-b64")
    val pngFile = layout.projectDirectory.file("src/jvmMain/resources/icon.png")
    val icoFile = layout.projectDirectory.file("src/jvmMain/resources/icon.ico")
    inputs.dir(pngB64Dir)
    inputs.dir(icoB64Dir)
    outputs.files(pngFile, icoFile)
    doLast {
        fun decode(b64Dir: org.gradle.api.file.Directory, outFile: org.gradle.api.file.RegularFile) {
            val merged = layout.buildDirectory.file("icon-decode-${outFile.asFile.name}.b64").get().asFile
            merged.parentFile.mkdirs()
            merged.writeText(
                b64Dir.asFile.listFiles()!!.filter { it.name.endsWith(".b64") }
                    .sortedBy { it.name }.joinToString("") { it.readText() }
            )
            outFile.asFile.parentFile.mkdirs()
            val osName = System.getProperty("os.name").lowercase()
            project.exec {
                if (osName.contains("windows")) {
                    commandLine("certutil", "-f", "-decode", merged.absolutePath, outFile.asFile.absolutePath)
                } else if (osName.contains("mac")) {
                    commandLine("base64", "-D", "-i", merged.absolutePath, "-o", outFile.asFile.absolutePath)
                } else {
                    commandLine("base64", "--decode", merged.absolutePath)
                    standardOutput = outFile.asFile.outputStream()
                }
            }
        }
        decode(pngB64Dir, pngFile)
        decode(icoB64Dir, icoFile)
    }
}
tasks.matching { it.name.startsWith("package") || it.name.startsWith("createDistributable") || it.name.contains("Icon") || it.name.contains("ProcessResources") }
    .configureEach { if (name != "decodeHupuHubIcon") dependsOn(decodeHupuHubIcon) }

kotlin {
    jvmToolchain(17)
    jvm()

    sourceSets {
        val jvmMain by getting {
            kotlin.srcDir(layout.buildDirectory.dir("generated/kotlin"))
            dependencies {
                implementation(project(":shared"))
                implementation(compose.desktop.currentOs)
                implementation(compose.material3)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.coil3.compose)
                implementation(libs.coil3.network.okhttp)
                implementation(libs.koin.core)
                implementation(libs.sqldelight.sqlite.driver)
                implementation(libs.okhttp)
                implementation(libs.jsoup)
                implementation(libs.gson)
                implementation(libs.ktor.client.okhttp)
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.hupux.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Exe, TargetFormat.Deb)
            packageName = "HupuHub"
            packageVersion = appVersion
            macOS {
                dockName = "HupuHub"
                iconFile.set(project.file("src/jvmMain/resources/icon.icns"))
            }
            linux {
                iconFile.set(project.file("src/jvmMain/resources/icon.png"))
            }
            windows {
                iconFile.set(project.file("src/jvmMain/resources/icon.ico"))
                menuGroup = "HupuHub"
                shortcut = true
                dirChooser = true
                upgradeUuid = "B3C4D5E6-F7A8-4B9C-8D0E-1F2A3B4C5D6E"
            }
            modules("java.sql", "java.naming", "jdk.unsupported")
        }
    }
}

// 瘦身：macOS icns 与图标 base64 分片只在构建期用，不打进应用 jar
tasks.withType<org.gradle.api.tasks.Copy>().matching { it.name.contains("ProcessResources") }
    .configureEach {
        exclude("icon.icns", "icon-b64/**", "icon-ico-b64/**")
    }

// 瘦身：Windows 只出 exe。远程 workflow 仍调用 packageMsi 时用兼容任务转发到 packageExe，
// 避免双包（exe+msi 各含一份 JRE）把 artifact 撑到 ~159MB。
// jlink 精简（--strip-debug/--no-header-files/--no-man-pages/--strip-native-commands）
// 是 Compose 插件 AbstractJLinkTask 的默认行为，无公开 DSL 可再调 compressionLevel。
afterEvaluate {
    if (tasks.findByName("packageMsi") == null) {
        tasks.register("packageMsi") {
            group = "compose desktop"
            description = "兼容旧 workflow：Windows 只打包 exe"
            dependsOn("packageExe")
        }
    }
}
