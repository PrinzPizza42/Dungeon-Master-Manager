import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)

    implementation(libs.compose.uiToolingPreview)

    // sqlite-jdbc logs through SLF4J 1.7; without a backend it prints a warning at startup
    runtimeOnly(libs.slf4j.nop)
}

compose.desktop {
    application {
        mainClass = "de.luca.dungeon_master_manager.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "dungeon-master-manager"
            packageVersion = "1.0.1"
            description = "Dungeon Master Manager"
            // Not part of the default runtime: java.sql for the entity database, jdk.unsupported for PDFBox
            modules("java.sql", "jdk.unsupported")

            buildTypes.release.proguard {
                isEnabled.set(false)
            }

            val iconsDir = project.file("src/main/resources/icons")
            val pngIcon = iconsDir.resolve("app_icon.png")
            val icoIcon = iconsDir.resolve("app_icon.ico")
            val icnsIcon = iconsDir.resolve("app_icon.icns")

            windows {
                menuGroup = "Dungeon Master Manager"
                if (icoIcon.exists()) iconFile.set(icoIcon)
                else if (pngIcon.exists()) iconFile.set(pngIcon)
            }
            linux {
                shortcut = true
                menuGroup = "DnD"
                if (pngIcon.exists()) iconFile.set(pngIcon)
            }
            macOS {
                if (icnsIcon.exists()) iconFile.set(icnsIcon)
                else if (pngIcon.exists()) iconFile.set(pngIcon)
            }
        }
    }
}