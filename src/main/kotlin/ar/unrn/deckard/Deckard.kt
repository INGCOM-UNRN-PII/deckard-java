package ar.unrn.deckard

import groovy.json.JsonSlurper
import org.gradle.api.GradleException
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.File

/** Resultado de una llamada a `deckard … --json`. */
class RespuestaDeckard(val codigo: Int, val json: Map<String, Any?>?, val salida: String, val errores: String) {
    val ok: Boolean get() = codigo == 0 && (json?.get("ok") as? Boolean ?: true)

    @Suppress("UNCHECKED_CAST")
    fun lista(clave: String): List<Any?> = (json?.get(clave) as? List<Any?>) ?: emptyList()

    fun mensajeDeError(): String = (json?.get("error") as? String) ?: errores.ifBlank { salida }.trim().takeLast(800)
}

/**
 * Cómo se encuentra y se llama a deckard. El plugin no reimplementa nada: toda la lógica (formato de la
 * práctica, sincronización, contratos, empaquetado) es de deckard y se usa por su salida JSON.
 */
object Deckard {
    const val VARIABLE = "DECKARD_BIN"

    fun binarioInstalado(): File {
        val nombre = if (System.getProperty("os.name").lowercase().contains("win")) "deckard.exe" else "deckard"
        return File(System.getProperty("user.home"), ".cache/deckard/bin/$nombre")
    }

    /** El comando de deckard: configurado, `$DECKARD_BIN`, `deckard` en el PATH o el instalado. */
    fun comando(configurado: String?): List<String> {
        configurado?.takeIf { it.isNotBlank() }?.let { return it.trim().split(Regex("\\s+")) }
        System.getenv(VARIABLE)?.takeIf { it.isNotBlank() }?.let { return it.trim().split(Regex("\\s+")) }
        enPath("deckard")?.let { return listOf(it.absolutePath) }
        val instalado = binarioInstalado()
        if (instalado.canExecute()) return listOf(instalado.absolutePath)
        throw GradleException(
            "No se encontró deckard: configurá deckard { ejecutable = … }, definí $VARIABLE, instalalo en el PATH " +
                "o corré `gradle deckardInstalar` para bajar el binario."
        )
    }

    fun enPath(nombre: String): File? {
        val path = System.getenv("PATH") ?: return null
        val extensiones = if (System.getProperty("os.name").lowercase().contains("win")) listOf(".exe", ".cmd", ".bat", "") else listOf("")
        return path.split(File.pathSeparator).asSequence()
            .flatMap { dir -> extensiones.asSequence().map { File(dir, nombre + it) } }
            .firstOrNull { it.isFile && it.canExecute() }
    }

    fun plataforma(): String {
        val os = System.getProperty("os.name").lowercase()
        val arq = System.getProperty("os.arch").lowercase()
        return when {
            os.contains("win") -> "windows-x86_64.exe"
            os.contains("mac") -> if (arq.contains("aarch64") || arq.contains("arm")) "macos-arm64" else "macos-x86_64"
            else -> "linux-x86_64"
        }
    }

    /** Corre deckard con `argumentos` en `directorio` y lee su JSON (si lo hay). */
    fun correr(exec: ExecOperations, comando: List<String>, argumentos: List<String>, directorio: File): RespuestaDeckard {
        val salida = ByteArrayOutputStream()
        val errores = ByteArrayOutputStream()
        val resultado = exec.exec {
            commandLine(comando + argumentos)
            workingDir = directorio
            standardOutput = salida
            errorOutput = errores
            isIgnoreExitValue = true
        }
        val texto = salida.toString(Charsets.UTF_8)
        @Suppress("UNCHECKED_CAST")
        val json = texto.trim().takeIf { it.startsWith("{") }?.let {
            runCatching { JsonSlurper().parseText(it) as Map<String, Any?> }.getOrNull()
        }
        return RespuestaDeckard(resultado.exitValue, json, texto, errores.toString(Charsets.UTF_8))
    }
}
