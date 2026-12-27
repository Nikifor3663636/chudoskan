pluginManagement {
    repositories {
        google {
            content { includeGroupByRegex("(androidx|com\\.android|com\\.google)(\\..*)?") }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google {
            content { includeGroupByRegex("(androidx|com\\.android|com\\.google\\.(android|mlkit|firebase))(\\..*)?") }
        }
        mavenCentral()
    }
}

rootProject.name = "RustSteps"
include(":core") // логика без интерфейса: собирается и тестируется без Android SDK
include(":app")  // интерфейс: Android и ПК
