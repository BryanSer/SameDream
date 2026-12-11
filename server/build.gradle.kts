import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

application {
    mainClass.set("app.samedream.server.ApplicationKt")
}

val localProps = rootProject.extra["localProperties"] as Properties

tasks.named<JavaExec>("run") {
    val port = localProps.getProperty("samedream.server.port")?.trim()
    val dbPath = localProps.getProperty("samedream.server.dbPath")?.trim()
    val allowedHosts = localProps.getProperty("samedream.server.allowedHosts")?.trim()
    if (!port.isNullOrEmpty() && System.getenv("PORT").isNullOrBlank()) {
        environment("PORT", port)
    }
    if (!dbPath.isNullOrEmpty() && System.getenv("SAMEDREAM_DB_PATH").isNullOrBlank()) {
        environment("SAMEDREAM_DB_PATH", dbPath)
    }
    if (!allowedHosts.isNullOrEmpty() && System.getenv("SAMEDREAM_ALLOWED_HOSTS").isNullOrBlank()) {
        environment("SAMEDREAM_ALLOWED_HOSTS", allowedHosts)
    }
}

dependencies {
    implementation(projects.sharedCore)
    implementation(projects.sharedProtocol)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.cors)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.logback.classic)
    implementation(libs.sqlite.jdbc)

    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.client.websockets)
    testImplementation(libs.ktor.client.content.negotiation)
    testImplementation(libs.kotlin.test)
}
