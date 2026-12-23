plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.sqldelight)
}

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.sqldelight.driver)
            implementation(libs.sqldelight.coroutines)
            implementation(libs.pdfbox)
            implementation(libs.rhino)
            implementation(libs.jna)
            implementation(libs.jna.platform)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
        }
    }
}

sqldelight {
    databases {
        create("AppDatabase") {
            packageName.set("de.luca.dungeon_master_manager.database")
        }
    }
}

tasks.withType<Test> {
    systemProperty("java.awt.headless", "true")
    // Keep tests away from the real ~/.dungeon-master-manager
    systemProperty("user.home", layout.buildDirectory.dir("test-home").get().asFile.absolutePath)
    // Same texts on every computer. Tests that need German select it themselves
    systemProperty("user.language", "en")
}