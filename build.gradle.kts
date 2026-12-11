// Plugins go on the root build classpath so the Kotlin and Android plugins share one class loader.
// TRACKIT_CORE_ONLY=1 leaves the Android plugins out, so :core builds where no Android SDK exists.
buildscript {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    dependencies {
        val kotlin = "2.1.0"
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlin")
        if (System.getenv("TRACKIT_CORE_ONLY") == null) {
            classpath("com.android.tools.build:gradle:8.7.3")
            classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$kotlin")
            classpath("com.google.devtools.ksp:symbol-processing-gradle-plugin:2.1.0-1.0.29")
            classpath("io.github.takahirom.roborazzi:roborazzi-gradle-plugin:1.39.0")
        }
    }
}
