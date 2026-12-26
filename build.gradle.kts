plugins {
    java
}

group = "io.github.benitoalba"
version = "1.0.0"

repositories {
    mavenCentral()
}

// Keep these versions the same as in pom.xml and ivy.xml.
dependencies {
    runtimeOnly("org.postgresql:postgresql:42.7.15")
    implementation("com.google.code.gson:gson:2.15.0")
    implementation("io.prometheus:prometheus-metrics-core:1.10.0")
    implementation("io.prometheus:prometheus-metrics-exporter-httpserver:1.10.0")
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 25
    options.encoding = "UTF-8"
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

// Unit tests (*Test)
tasks.test {
    exclude("**/*IT.class")
}

// Integration tests (*IT). They need a database, so "gradle build" doesn't run them.
tasks.register<Test>("integrationTest") {
    description = "Runs the tests that need PostgreSQL."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    include("**/*IT.class")
    shouldRunAfter(tasks.test)
    // The database is outside Gradle, so an earlier result can't be trusted.
    outputs.upToDateWhen { false }
}

val copyLibraries = tasks.register<Sync>("copyLibraries") {
    from(configurations.runtimeClasspath)
    into(layout.buildDirectory.dir("libs/lib"))
}

// The jar knows its main class and finds its libraries in lib/
tasks.jar {
    archiveFileName = "backup-monitor.jar"
    manifest {
        attributes(
            "Main-Class" to "io.github.benitoalba.backupmonitor.App",
            "Class-Path" to configurations.runtimeClasspath.get().files.joinToString(" ") { "lib/${it.name}" },
        )
    }
    finalizedBy(copyLibraries)
}
