package ar.unrn.deckard

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.quality.CheckstyleExtension
import org.gradle.api.plugins.quality.PmdExtension
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.javadoc.Javadoc

/**
 * `id("ar.unrn.deckard")` en la raíz de una práctica creada con `deckard practica nueva`.
 *
 * Registra las tareas `deckardAgregar`, `deckardSincronizar`, `deckardEstado`, `deckardVerificarContrato`,
 * `deckardEmpaquetar` y `deckardInstalar`, y aplica las convenciones de la cátedra a cada subproyecto
 * Java (Checkstyle y PMD con la `config/` de la práctica, UTF-8). La práctica también construye sin el
 * plugin: lo que genera deckard es un build de Gradle común.
 */
class DeckardPlugin : Plugin<Project> {
    override fun apply(proyecto: Project) {
        val ext = proyecto.extensions.create("deckard", DeckardExtension::class.java)
        val raiz = proyecto.rootProject.layout.projectDirectory

        fun configurar(t: TareaDeckard) {
            t.practica.set(raiz)
            t.banco.set(ext.banco)
            t.ejecutable.set(ext.ejecutable)
        }

        proyecto.tasks.register("deckardAgregar", DeckardAgregar::class.java) { configurar(this) }
        proyecto.tasks.register("deckardSincronizar", DeckardSincronizar::class.java) { configurar(this) }
        proyecto.tasks.register("deckardEstado", DeckardEstado::class.java) { configurar(this) }
        proyecto.tasks.register("deckardVerificarContrato", DeckardVerificarContrato::class.java) { configurar(this) }
        proyecto.tasks.register("deckardEmpaquetar", DeckardEmpaquetar::class.java) {
            configurar(this)
            salida.set(proyecto.layout.buildDirectory.dir("deckard"))
        }
        proyecto.tasks.register("deckardInstalar", DeckardInstalar::class.java) {
            version.set(ext.versionBinario)
            url.set(ext.urlBinario)
        }

        val checkstyleXml = raiz.file("config/checkstyle/checkstyle.xml").asFile
        val reglasPmd = raiz.dir("config/pmd").asFile.listFiles { f -> f.extension == "xml" }?.sortedBy { it.name } ?: emptyList()

        proyecto.subprojects {
            val sub = this
            sub.plugins.withId("java") {
                sub.afterEvaluate {
                    if (ext.convenciones.utf8.get()) {
                        sub.tasks.withType(JavaCompile::class.java).configureEach { options.encoding = "UTF-8" }
                        sub.tasks.withType(Javadoc::class.java).configureEach { options.encoding = "UTF-8" }
                    }
                }
                if (ext.convenciones.checkstyle.getOrElse(true) && checkstyleXml.isFile) {
                    sub.pluginManager.apply("checkstyle")
                    sub.extensions.configure(CheckstyleExtension::class.java) {
                        configDirectory.set(checkstyleXml.parentFile)
                        isIgnoreFailures = false
                    }
                }
                if (ext.convenciones.pmd.getOrElse(true) && reglasPmd.isNotEmpty()) {
                    sub.pluginManager.apply("pmd")
                    sub.extensions.configure(PmdExtension::class.java) {
                        ruleSetFiles = sub.files(reglasPmd)
                        ruleSets = emptyList()
                    }
                }
            }
        }
    }
}
