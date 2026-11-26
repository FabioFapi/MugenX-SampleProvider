pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        // Only for d8 (com.android.tools:r8), which turns the classes into classes.dex.
        google { content { includeGroup("com.android.tools") } }
    }
}

rootProject.name = "mugenx-sample-provider"
