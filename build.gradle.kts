// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 compiles Kotlin itself ("built-in Kotlin"), so the app module no longer applies
    // org.jetbrains.kotlin.android. Declaring it here only pins the Kotlin version AGP uses.
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
    id("com.google.devtools.ksp") version "2.3.16" apply false
    id("com.google.dagger.hilt.android") version "2.61" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
}
