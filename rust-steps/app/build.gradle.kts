import java.time.Instant
import java.time.ZoneOffset
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

// Версия — время последнего коммита: 26.12.30110 — это 30 декабря 2026 года, 110-я десятиминутка суток. Она только растёт, поэтому
// новая сборка ставится поверх старой, а по номеру в «Настройках» видно, одинаковы ли программы на телефоне и ПК.
val committed: Instant = runCatching {
    Instant.ofEpochSecond(providers.exec { commandLine("git", "log", "-1", "--format=%ct") }.standardOutput.asText.get().trim().toLong())
}.getOrDefault(Instant.parse("2026-01-01T00:00:00Z"))
val appVersion = committed.atOffset(ZoneOffset.UTC).run { "${year - 2000}.$monthValue.${dayOfMonth * 1000 + hour * 6 + minute / 10}" }

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    jvm("desktop") { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.coroutines.core)
            implementation(libs.serialization.json)
        }
        // Экраны общие. Обе платформы работают на JVM, поэтому им доступно и ядро :core.
        val jvmShared by creating { dependsOn(commonMain.get()) }
        androidMain {
            dependsOn(jvmShared)
            dependencies {
                implementation(project(":core"))
                implementation(libs.activity.compose)
                implementation(libs.coroutines.android)
                implementation(libs.code.scanner)
            }
        }
        val desktopMain by getting {
            dependsOn(jvmShared)
            dependencies {
                implementation(project(":core"))
                implementation(compose.desktop.currentOs)
                implementation(libs.coroutines.swing)
                implementation(libs.zxing.core)
                implementation(libs.jbr.api)
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(libs.junit)
                @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
            }
        }
    }
}

compose.resources { packageOfResClass = "app.ruststeps.res" }

tasks.withType<Test>().configureEach { maxParallelForks = Runtime.getRuntime().availableProcessors().coerceIn(1, 4) }

android {
    namespace = "app.ruststeps"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.ruststeps"
        minSdk = 26
        // С 37 для связи с ПК нужно спросить разрешение ACCESS_LOCAL_NETWORK: Android 17 закрывает от приложений домашнюю сеть.
        targetSdk = 36
        versionCode = (committed.epochSecond / 600).toInt()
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
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging.resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
}

compose.desktop {
    application {
        mainClass = "app.ruststeps.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "RustSteps"
            packageVersion = appVersion
            description = "Rust Steps" // установщик Windows не понимает кириллицу
            vendor = "Rust Steps"
            modules("java.instrument", "java.management", "java.naming", "jdk.crypto.ec", "jdk.unsupported")
            windows {
                menuGroup = "Rust Steps"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "7b7dbd0f-5a35-4c3f-9d0a-2f2b1f0c6a51"
                iconFile.set(project.file("icons/app.ico"))
            }
            macOS {
                bundleID = "app.ruststeps"
                dockName = "Rust по шагам"
                iconFile.set(project.file("icons/app.icns"))
                infoPlist {
                    // macOS 15 и новее спрашивает про доступ к локальной сети и показывает этот текст.
                    extraKeysRawXml = "<key>NSLocalNetworkUsageDescription</key><string>Чтобы телефон нашёл этот компьютер в домашней сети.</string>"
                }
            }
            linux {
                menuGroup = "Education;Development;"
                iconFile.set(project.file("icons/app.png"))
            }
        }
    }
}
