import java.net.HttpURLConnection
import java.net.URL
import java.util.*

plugins {
    id("java")
    id("idea")
}

group = "io.github.floatingpointmc"
version = "1.0.0"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

subprojects {
    apply {
        plugin("java-library")
    }

    group = "io.github.floatingpointmc"
    version = "1.0.0"

    java {
        withSourcesJar()
        withJavadocJar()
    }

    tasks.withType(Javadoc::class) {
        options.encoding = "UTF-8"
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
    }

    dependencies {
        compileOnly("org.jetbrains:annotations:26.1.0")
        annotationProcessor("org.jetbrains:annotations:26.1.0")
        compileOnly("org.projectlombok:lombok:1.18.48")
        annotationProcessor("org.projectlombok:lombok:1.18.48")
    }
}

tasks.register("publishToCentralPortal") {
    group = "publishing"
    description = "Publishes all modules to Maven Central Portal."

    dependsOn(subprojects.map { "${it.path}:publish" })

    doLast {
        val username = providers.gradleProperty("ossrhUsername").orNull
            ?: throw GradleException("Missing ossrhUsername")

        val password = providers.gradleProperty("ossrhPassword").orNull
            ?: throw GradleException("Missing ossrhPassword")

        val namespace = "io.github.floatingpointmc"

        val credentials = Base64.getEncoder().encodeToString(
            "$username:$password".toByteArray(Charsets.UTF_8)
        )

        val url = URL(
            "https://ossrh-staging-api.central.sonatype.com" +
                    "/manual/upload/defaultRepository/$namespace" +
                    "?publishing_type=user_managed"
        )

        val connection = url.openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 30_000
            connection.readTimeout = 60_000
            connection.doOutput = true

            connection.setRequestProperty(
                "Authorization",
                "Bearer $credentials"
            )
            connection.setRequestProperty("Accept", "*/*")

            val status = connection.responseCode

            val response = (
                    if (status in 200..299) connection.inputStream
                    else connection.errorStream
                    )?.bufferedReader(Charsets.UTF_8)?.use {
                    it.readText()
                } ?: ""

            if (status !in 200..299) {
                throw GradleException(
                    "Central Portal upload failed: HTTP $status\n$response"
                )
            }

            logger.lifecycle("Central Portal submission successful.")
            logger.lifecycle(response)
        } finally {
            connection.disconnect()
        }
    }
}
