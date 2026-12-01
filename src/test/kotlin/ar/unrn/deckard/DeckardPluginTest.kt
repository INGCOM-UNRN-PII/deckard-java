package ar.unrn.deckard

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Pruebas con Gradle TestKit; deckard se reemplaza por un script que registra los argumentos. */
class DeckardPluginTest {
    @TempDir
    lateinit var dir: File

    private val llamadas get() = File(dir, "llamadas.txt")

    private fun deckardFalso(respuestas: Map<String, Pair<Int, String>>): File {
        val script = File(dir, "deckard-falso")
        val casos = respuestas.entries.joinToString("\n") { (sub, r) ->
            "  *\" $sub \"*) cat <<'FIN'\n${r.second}\nFIN\n  exit ${r.first};;"
        }
        script.writeText(
            """
            |#!/bin/sh
            |echo "$@" >> "${llamadas.absolutePath}"
            |case " $* " in
            |$casos
            |esac
            |echo '{"ok": false, "error": "sin respuesta"}'; exit 1
            """.trimMargin()
        )
        script.setExecutable(true)
        return script
    }

    private fun practica(extra: String = "", subproyecto: Boolean = false) {
        File(dir, "settings.gradle.kts").writeText(
            "rootProject.name = \"p\"\n" + if (subproyecto) "include(\":ej\")\nproject(\":ej\").projectDir = file(\"ejercicios/ej\")\n" else ""
        )
        File(dir, "build.gradle.kts").writeText("plugins {\n    base\n    id(\"ar.unrn.deckard\")\n}\n$extra\n")
    }

    private fun gradle(vararg args: String) = GradleRunner.create()
        .withProjectDir(dir).withPluginClasspath().withArguments(*args, "--stacktrace")

    private val estado = """{"schema_version": 1, "ok": true, "error": null, "practica": {"nombre": "p", "banco": "/banco", "commit_banco": "abc"},
        |"commit_banco_actual": "abc", "ejercicios": {"tp7": {"motivo": "base", "traido_por": ["tp8"]}, "tp8": {"motivo": "pedido"}},
        |"modificados_en_practica": [], "cambiados_en_banco": ["x"], "nuevos_en_banco": [], "conflictos_pendientes": []}""".trimMargin()

    @Test
    fun `deckardAgregar llama a deckard practica agregar`() {
        val falso = deckardFalso(mapOf("agregar" to (0 to """{"ok": true, "ejercicios": ["tp7", "tp8"], "creados": ["a", "b"], "avisos": ["ojo"]}""")))
        practica("deckard { ejecutable = \"${falso.absolutePath}\" }")
        val r = gradle("deckardAgregar", "--ejercicio", "tp8", "--sin-base").build()
        assertEquals(TaskOutcome.SUCCESS, r.task(":deckardAgregar")?.outcome)
        assertTrue(r.output.contains("Ejercicios agregados · ejercicios: tp7, tp8"), r.output)
        assertTrue(r.output.contains("deckard: ojo"))
        val llamada = llamadas.readText().trim()
        assertEquals("practica agregar ${dir.canonicalPath} tp8 --sin-base --json", llamada.replace(dir.absolutePath, dir.canonicalPath))
    }

    @Test
    fun `sincronizar falla con los conflictos`() {
        val falso = deckardFalso(mapOf("sincronizar" to (1 to """{"ok": false, "error": null, "conflictos": ["ejercicios/tp8/README.md"]}""")))
        practica("deckard { ejecutable = \"${falso.absolutePath}\"\n banco = file(\"/banco\") }")
        val r = gradle("deckardSincronizar", "--forzar").buildAndFail()
        assertTrue(r.output.contains("conflicto: ejercicios/tp8/README.md"), r.output)
        assertTrue(r.output.contains("1 conflicto(s)"))
        assertTrue(llamadas.readText().contains("--forzar") && llamadas.readText().contains("--banco /banco"))
    }

    @Test
    fun `estado, verificarContrato y empaquetar usan el banco registrado`() {
        val lint = """{"ejercicios": 1, "errores": 1, "hallazgos": [{"nivel": "error", "regla": "contrato", "donde": "t/tp8", "mensaje": "falta Pila.tope()"}]}"""
        val falso = deckardFalso(mapOf("estado" to (0 to estado), "lint" to (1 to lint)))
        practica("deckard { ejecutable = \"${falso.absolutePath}\" }")
        val r = gradle("deckardEstado").build()
        assertTrue(r.output.contains("p · banco /banco @ abc") && r.output.contains("• tp7 — base de tp8") && r.output.contains("1 cambiados en banco"), r.output)
        val v = gradle("deckardVerificarContrato", "--ejercicio", "tp8").buildAndFail()
        assertTrue(v.output.contains("✗ tp8 [contrato] falta Pila.tope()"), v.output)
        assertTrue(llamadas.readText().contains("bank lint tp8 --banco /banco --json"))
    }

    @Test
    fun `sin deckard explica cómo conseguirlo`() {
        practica()
        val r = gradle("deckardEstado").withEnvironment(mapOf("PATH" to "/nonexistent", "DECKARD_BIN" to "")).buildAndFail()
        assertTrue(r.output.contains("deckardInstalar"), r.output)
    }

    @Test
    fun `convenciones de checkstyle y pmd en los subproyectos`() {
        practica(subproyecto = true)
        File(dir, "config/checkstyle").mkdirs()
        File(dir, "config/checkstyle/checkstyle.xml").writeText("<!DOCTYPE module PUBLIC \"-//Checkstyle//DTD Checkstyle Configuration 1.3//EN\" \"https://checkstyle.org/dtds/configuration_1_3.dtd\">\n<module name=\"Checker\"/>\n")
        File(dir, "config/pmd").mkdirs()
        File(dir, "config/pmd/reglas.xml").writeText("<ruleset name=\"r\" xmlns=\"http://pmd.sourceforge.net/ruleset/2.0.0\"><description>r</description></ruleset>\n")
        File(dir, "ejercicios/ej").mkdirs()
        File(dir, "ejercicios/ej/build.gradle.kts").writeText("plugins { java }\n")
        val r = gradle(":ej:tasks", "--all").build()
        assertTrue(r.output.contains("checkstyleMain") && r.output.contains("pmdMain"), r.output)
    }

    @Test
    fun `deckardInstalar baja el binario desde la url configurada`() {
        val origen = File(dir, "deckard-${Deckard.plataforma()}").apply { writeText("#!/bin/sh\necho deckard\n") }
        practica("deckard { urlBinario = \"${dir.toURI()}deckard-{plataforma}\" }")
        val home = File(dir, "home").apply { mkdirs() }
        val r = gradle("deckardInstalar", "-Duser.home=${home.absolutePath}").withEnvironment(mapOf("HOME" to home.absolutePath)).build()
        assertEquals(TaskOutcome.SUCCESS, r.task(":deckardInstalar")?.outcome, r.output)
        assertTrue(origen.isFile)
    }

    /** Integración con el deckard real (DECKARD_BIN) y un banco Java mínimo: crear, sumar, probar, empaquetar. */
    @Test
    fun `de punta a punta con deckard real`() {
        val bin = System.getenv("DECKARD_BIN")
        assumeTrue(!bin.isNullOrBlank(), "DECKARD_BIN no definido")
        val banco = File(dir, "enunciados/banco/t/suma").apply { mkdirs() }
        File(banco, "ejercicio.yaml").writeText("id: suma\ntitulo: Suma\ntema: t\nbloom: 3\nminutos_estimados: 20\nlenguaje: java\n")
        File(banco, "enunciado.md").writeText("Sumá dos enteros.\n")
        File(banco, "starter/ar/unrn").mkdirs()
        File(banco, "starter/ar/unrn/Suma.java").writeText("package ar.unrn;\npublic class Suma { public static int suma(int a, int b) { return a + b; } }\n")
        File(banco, "tests/ar/unrn").mkdirs()
        File(banco, "tests/ar/unrn/SumaTest.java").writeText(
            "package ar.unrn;\nimport org.junit.jupiter.api.*;\nclass SumaTest { @Test void suma() { Assertions.assertEquals(5, Suma.suma(2, 3)); } }\n"
        )
        val practica = File(dir, "tp")
        val p = ProcessBuilder(bin, "practica", "nueva", practica.absolutePath, "--banco", File(dir, "enunciados/banco").absolutePath, "--json")
            .redirectErrorStream(true).start()
        val salida = p.inputStream.bufferedReader().readText()
        assertEquals(0, p.waitFor(), salida)
        // El daemon de TestKit baja las dependencias en su propio directorio: sin ruta IPv6, Java falla con
        // «Network is unreachable» si no se le pide IPv4.
        File(practica, "gradle.properties").appendText("org.gradle.jvmargs=-Djava.net.preferIPv4Stack=true\n")
        val build = File(practica, "build.gradle.kts")
        build.writeText(build.readText().replace("    base\n", "    base\n    id(\"ar.unrn.deckard\")\n") + "\ndeckard { ejecutable = \"$bin\" }\n")
        // Caché de Gradle reutilizable entre corridas (DECKARD_TEST_GRADLE_HOME, p. ej. ~/.gradle; si no, una
        // persistente en build/): la práctica baja JUnit de Maven Central y TestKit, aislado, lo haría cada vez.
        val cache = System.getenv("DECKARD_TEST_GRADLE_HOME")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(System.getProperty("user.dir"), "build/testkit-gradle")
        val runner = GradleRunner.create().withProjectDir(practica).withPluginClasspath().withTestKitDir(cache)
        runner.withArguments("deckardAgregar", "--ejercicio", "suma").build()
        val test = runner.withArguments(":suma:test").build()
        assertEquals(TaskOutcome.SUCCESS, test.task(":suma:test")?.outcome, test.output)
        val pack = runner.withArguments("deckardEmpaquetar").build()
        assertTrue(File(practica, "build/deckard/suma.ripkg").isFile, pack.output)
    }
}
