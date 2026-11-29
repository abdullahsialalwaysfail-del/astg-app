buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // AGP 9 needs a newer Kotlin Gradle plugin at runtime (same setup as the NewPipe project)
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.5.2" apply false
}
