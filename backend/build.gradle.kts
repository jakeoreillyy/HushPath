plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinSerialization)
    application
}

group = "ie.hushpath.backend"
version = "1.0.0"

application {
    mainClass.set("ie.hushpath.backend.ApplicationKt")
}

dependencies {
    // Ktor Server
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.auth.jwt)

    // Ktor Client
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)

    // Exposed ORM & Database
    implementation(libs.exposed.core)
    implementation(libs.exposed.dao)
    implementation(libs.exposed.jdbc)
    implementation(libs.h2.database)
    implementation(libs.postgresql)
    implementation(libs.hikaricp)

    // Password hashing
    implementation(libs.jbcrypt)

    // Walking routes of our own, over OpenStreetMap, so route scoring has more than Google's one or two to choose from
    implementation(libs.graphhopper.core)

    // Logging & Serialization
    implementation(libs.logback)
    implementation(libs.kotlinx.serialization.json)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.client.content.negotiation)
    testImplementation(libs.ktor.serialization.kotlinx.json)
}

// Runs route scoring data feeds once, outside the server: `gradlew :backend:runIngest --args="osm footfall"`.
// With no names it runs every feed.
tasks.register<JavaExec>("runIngest") {
    group = "application"
    description = "Runs route scoring data feeds once"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("ie.hushpath.backend.ingest.IngestMainKt")
}
