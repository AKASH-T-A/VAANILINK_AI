plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}

// Keep Gradle build intermediates outside OneDrive to avoid cloud-sync file locks and reparse points.
subprojects {
    val localAppData = System.getenv("LOCALAPPDATA")
    if (!localAppData.isNullOrBlank() && rootDir.absolutePath.contains("OneDrive", ignoreCase = true)) {
        val checkoutId = Integer.toHexString(rootDir.canonicalPath.hashCode())
        layout.buildDirectory.set(file("$localAppData/VaaniLinkAI/build/$checkoutId/${project.name}"))
    }
}
