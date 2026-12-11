import java.util.Properties

rootProject.name = "samedream"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

// Load optional git-ignored local.properties early so local proxy/mirror settings apply to dependency resolution
val localPropsFile = file("local.properties")
if (localPropsFile.isFile) {
    val localProps = Properties().apply {
        localPropsFile.inputStream().use { load(it) }
    }
    listOf(
        "http.proxyHost",
        "http.proxyPort",
        "https.proxyHost",
        "https.proxyPort",
        "http.nonProxyHosts",
    ).forEach { key ->
        val value = localProps.getProperty(key)?.trim()
        if (!value.isNullOrEmpty() && System.getProperty(key).isNullOrBlank()) {
            System.setProperty(key, value)
        }
    }
}

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":shared-core")
include(":shared-protocol")
include(":server")
include(":composeApp")
