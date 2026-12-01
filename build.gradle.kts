// Plugin de Gradle de deckard para prácticas Java (docs/deckard-java.md en INGCOM-UNRN/deckard).
plugins {
    `kotlin-dsl`
    `java-gradle-plugin`
    `maven-publish`
}

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(17)
}

gradlePlugin {
    plugins {
        create("deckard") {
            id = "ar.unrn.deckard"
            implementationClass = "ar.unrn.deckard.DeckardPlugin"
            displayName = "deckard"
            description = "Prácticas Java del banco de la cátedra: sumar ejercicios, sincronizar, verificar contratos y empaquetar."
        }
    }
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // El plugin se compila para Java 17, pero las prácticas que arma deckard compilan con release 21:
    // las pruebas (y el Gradle de TestKit, que hereda su JVM) corren con JDK 21.
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
    // DECKARD_BIN (opcional): el deckard real para las pruebas de integración.
    System.getenv("DECKARD_BIN")?.let { environment("DECKARD_BIN", it) }
    System.getenv("DECKARD_TEST_GRADLE_HOME")?.let { environment("DECKARD_TEST_GRADLE_HOME", it) }
}
