import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}

extra["localProperties"] = localProps

fun localProperty(key: String, default: String = ""): String {
    val cli = providers.gradleProperty(key).orNull?.trim()
    if (!cli.isNullOrEmpty()) return cli
    val envKey = key.uppercase().replace('.', '_')
    val env = System.getenv(envKey)?.trim()
    if (!env.isNullOrEmpty()) return env
    return localProps.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() } ?: default
}

extra["localProperty"] = ::localProperty

tasks.register("syncCloudflareAssets") {
    group = "deployment"
    description = "Build and sync shared-core JS engine and Compose WasmJS web assets into deploy/cloudflare-web"
    dependsOn(
        ":shared-core:jsBrowserProductionLibraryDistribution",
        ":composeApp:wasmJsBrowserDistribution",
    )
    doLast {
        val engineDir = rootProject.file("deploy/cloudflare-web/src/engine")
        val publicDir = rootProject.file("deploy/cloudflare-web/public")
        delete(engineDir, publicDir)
        copy {
            from(rootProject.file("shared-core/build/dist/js/productionLibrary"))
            include("*.mjs")
            into(engineDir)
        }
        copy {
            from(rootProject.file("composeApp/build/dist/wasmJs/productionExecutable"))
            into(publicDir)
        }
    }
}
