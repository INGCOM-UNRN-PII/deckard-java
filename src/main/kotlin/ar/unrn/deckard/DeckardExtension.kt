package ar.unrn.deckard

import org.gradle.api.Action
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Nested
import javax.inject.Inject

/**
 * Configuración del plugin:
 *
 * ```kotlin
 * deckard {
 *     banco = file("../enunciados/banco")      // por omisión, el registrado en .deckard/practica.toml
 *     ejecutable = "deckard"                    // o "uvx --from git+https://…/deckard@<commit> deckard"
 *     convenciones { checkstyle = true; pmd = true }
 * }
 * ```
 *
 * Sin `ejecutable`, se busca `$DECKARD_BIN`, después `deckard` en el PATH y por último el binario
 * instalado con `gradle deckardInstalar` (en `~/.cache/deckard/bin/`).
 */
abstract class DeckardExtension @Inject constructor(objetos: ObjectFactory) {
    abstract val banco: DirectoryProperty
    abstract val ejecutable: Property<String>
    /** Versión del binario de deckard que descarga `deckardInstalar`. */
    abstract val versionBinario: Property<String>
    /** De dónde se descarga el binario: `{tramo}` es `latest/download` o `download/v<versión>`; `{plataforma}`, p. ej. `linux-x86_64`. */
    abstract val urlBinario: Property<String>

    @get:Nested
    val convenciones: Convenciones = objetos.newInstance(Convenciones::class.java)

    fun convenciones(accion: Action<in Convenciones>) = accion.execute(convenciones)

    init {
        versionBinario.convention("latest")
        urlBinario.convention("https://github.com/INGCOM-UNRN/deckard/releases/{tramo}/deckard-{plataforma}")
    }
}

abstract class Convenciones {
    /** Checkstyle en cada ejercicio si la práctica tiene `config/checkstyle/checkstyle.xml`. */
    abstract val checkstyle: Property<Boolean>
    /** PMD en cada ejercicio si la práctica tiene reglas en `config/pmd/`. */
    abstract val pmd: Property<Boolean>
    /** UTF-8 en la compilación y los Javadoc. */
    abstract val utf8: Property<Boolean>

    init {
        checkstyle.convention(true)
        pmd.convention(true)
        utf8.convention(true)
    }
}
