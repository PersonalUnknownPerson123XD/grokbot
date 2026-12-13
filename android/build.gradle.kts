plugins {
    id("com.android.application") version "9.5.3" apply false
    // Kotlin встроен в AGP 9+; плагин compose остаётся отдельным
    kotlin("plugin.compose") version "2.4.0" apply false
}