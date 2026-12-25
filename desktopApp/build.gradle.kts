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


// HupuHub 定稿图标以 base64 文本存仓库，构建时解码生成 icon.png / icon.ico
val decodeHupuHubIcon by tasks.registering {
    val b64Dir = layout.projectDirectory.dir("src/jvmMain/resources/icon-b64")
    val pngFile = layout.projectDirectory.file("src/jvmMain/resources/icon.png")
    val icoFile = layout.projectDirectory.file("src/jvmMain/resources/icon.ico")
    inputs.dir(b64Dir)
    outputs.files(pngFile, icoFile)
    doLast {
        val b64Text = b64Dir.asFile.listFiles()!!.filter { it.name.endsWith(".b64") }.sortedBy { it.name }.joinToString("") { it.readText() }
        val pngBytes = java.util.Base64.getMimeDecoder().decode(b64Text)
        pngFile.asFile.writeBytes(pngBytes)
        // ICO: 256x256 PNG 嵌入（Vista+ 支持）
        val img = javax.imageio.ImageIO.read(pngBytes.inputStream())
        val scaled = java.awt.image.BufferedImage(256, 256, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        scaled.createGraphics().apply {
            setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(img, 0, 0, 256, 256, null); dispose()
        }
        val baos = java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(scaled, "png", baos)
        val icoPng = baos.toByteArray()
        val out = java.io.ByteArrayOutputStream()
        fun le16(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }
        fun le32(v: Int) { le16(v and 0xFFFF); le16((v shr 16) and 0xFFFF) }
        le16(0); le16(1); le16(1)              // ICONDIR
        out.write(0); out.write(0); out.write(0); out.write(0)  // 256x256, palette, reserved
        le16(1); le16(32)                      // planes, bpp
        le32(icoPng.size); le32(22)            // size, offset
        out.write(icoPng)
        icoFile.asFile.writeBytes(out.toByteArray())
    }
}
tasks.matching { it.name.startsWith("package") || it.name.startsWith("createDistributable") }
    .configureEach { dependsOn(decodeHupuHubIcon) }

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
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb)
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
