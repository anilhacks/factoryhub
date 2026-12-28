plugins {
    java
    id("org.springframework.boot") version "4.2.1"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.efactory"
version = "0.0.1-SNAPSHOT"
description = "eFactory platform API (modular monolith)"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

extra["springModulithVersion"] = "2.2.0"
val springdocVersion = "3.3.0"
val mapstructVersion = "1.6.3"
val bouncyCastleVersion = "1.87"
val awsSdkVersion = "2.61.4"
val pdfboxVersion = "3.0.8"

dependencies {
    // Web, validation, API docs
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    // SMTP email (D-76); used only when factoryhub.notification.email.provider is smtp.
    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:$springdocVersion")

    // Security: own user management, platform-issued JWTs (Nimbus), Argon2id (Bouncy Castle)
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
    implementation("org.bouncycastle:bcprov-jdk18on:$bouncyCastleVersion")

    // Persistence
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    // File storage: S3 API (MinIO locally, Amazon S3 on AWS; D-23)
    implementation(platform("software.amazon.awssdk:bom:$awsSdkVersion"))
    implementation("software.amazon.awssdk:s3")

    // PDFs from document templates (ST-03.4, D-32)
    implementation("org.apache.pdfbox:pdfbox:$pdfboxVersion")

    // Cache, OTPs, rate limits, locks
    implementation("org.springframework.boot:spring-boot-starter-data-redis")

    // Module boundaries and outbox (event publication registry)
    implementation("org.springframework.modulith:spring-modulith-starter-core")
    implementation("org.springframework.modulith:spring-modulith-starter-jdbc")
    runtimeOnly("org.springframework.modulith:spring-modulith-actuator")

    // Mapping entity -> audience DTOs
    implementation("org.mapstruct:mapstruct:$mapstructVersion")
    annotationProcessor("org.mapstruct:mapstruct-processor:$mapstructVersion")

    // Operations
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    // Tests. Integration tests use the local factoryhub_test database and Redis (profile "test").
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.modulith:spring-modulith-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

dependencyManagement {
    imports {
        mavenBom("org.springframework.modulith:spring-modulith-bom:${property("springModulithVersion")}")
    }
}

tasks.withType<JavaCompile> {
    options.compilerArgs.addAll(listOf("-parameters", "-Amapstruct.defaultComponentModel=spring"))
}

tasks.withType<Test> {
    useJUnitPlatform()
}
