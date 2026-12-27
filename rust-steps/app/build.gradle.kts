import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
}

val appVersion = "1.0.0"

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    jvm("desktop") {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.coroutines.core)
            implementation(libs.serialization.json)
            implementation(libs.haze)
        }
        // Файлы, сокеты и шифрование одинаковы на Android и ПК: обе стороны работают на JVM.
        val jvmShared by creating { dependsOn(commonMain.get()) }
        androidMain {
            dependsOn(jvmShared)
            dependencies {
                implementation(libs.activity.compose)
                implementation(libs.coroutines.android)
                implementation(libs.code.scanner)
            }
        }
        val desktopMain by getting {
            dependsOn(jvmShared)
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.coroutines.swing)
                implementation(libs.zxing.core)
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(libs.junit)
                @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
            }
        }
        androidUnitTest.dependencies {
            implementation(libs.junit)
            implementation(libs.robolectric)
        }
    }
}

compose.resources {
    packageOfResClass = "app.ruststeps.res"
}

android {
    namespace = "app.ruststeps"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.ruststeps"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = appVersion
    }
    signingConfigs {
        // Общий отладочный ключ в репозитории: обновление ставится поверх, прогресс не теряется.
        // Для Google Play нужен свой ключ — см. README.
        getByName("debug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

compose.desktop {
    application {
        mainClass = "app.ruststeps.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "RustSteps"
            packageVersion = appVersion
            description = "Rust по шагам"
            vendor = "Rust Steps"
            modules("java.naming", "jdk.crypto.ec", "jdk.unsupported")
            windows {
                menuGroup = "Rust по шагам"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "7b7dbd0f-5a35-4c3f-9d0a-2f2b1f0c6a51"
                iconFile.set(project.file("icons/app.ico"))
            }
            macOS {
                bundleID = "app.ruststeps"
                iconFile.set(project.file("icons/app.icns"))
            }
            linux {
                iconFile.set(project.file("icons/app.png"))
            }
        }
    }
}
