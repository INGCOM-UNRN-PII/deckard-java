package ar.unrn.deckard

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.net.URI
import javax.inject.Inject

/** Base de las tareas: dónde está la práctica, el banco y el comando de deckard. */
@DisableCachingByDefault(because = "Invoca la CLI externa de deckard y no es cacheable")
abstract class TareaDeckard : DefaultTask() {
    @get:Internal
    abstract val practica: DirectoryProperty

    @get:Internal
    abstract val banco: DirectoryProperty

    @get:Input
    @get:Optional
    abstract val ejecutable: Property<String>

    @get:Inject
    abstract val exec: ExecOperations

    init {
        group = "deckard"
        // Las tareas hablan con deckard y el banco: nunca están al día.
        outputs.upToDateWhen { false }
    }

    protected fun raiz(): File = practica.get().asFile

    protected fun deckard(vararg argumentos: String): RespuestaDeckard =
        Deckard.correr(exec, Deckard.comando(ejecutable.orNull), argumentos.toList(), raiz())

    protected fun conBanco(argumentos: List<String>): List<String> =
        if (banco.isPresent) argumentos + listOf("--banco", banco.get().asFile.absolutePath) else argumentos

    protected fun deckardJson(argumentos: List<String>): RespuestaDeckard {
        val r = Deckard.correr(exec, Deckard.comando(ejecutable.orNull), argumentos, raiz())
        for (aviso in r.lista("avisos")) logger.warn("deckard: $aviso")
        return r
    }

    protected fun informar(r: RespuestaDeckard, titulo: String) {
        for (clave in listOf("creados", "actualizados", "borrados")) {
            val lista = r.lista(clave)
            if (lista.isNotEmpty()) logger.lifecycle("  ${lista.size} $clave")
        }
        val conflictos = r.lista("conflictos")
        for (c in conflictos) logger.error("  conflicto: $c (modificado en la práctica; lo del banco quedó en $c.banco)")
        if (!r.ok) throw GradleException("$titulo: ${if (conflictos.isNotEmpty()) "${conflictos.size} conflicto(s)" else r.mensajeDeError()}")
        logger.lifecycle("✓ $titulo · ejercicios: ${r.lista("ejercicios").joinToString(", ")}")
    }

    /** El estado de la práctica según deckard (banco registrado y ejercicios). */
    @Suppress("UNCHECKED_CAST")
    protected fun estado(): Map<String, Any?> {
        val r = deckardJson(conBanco(listOf("practica", "estado", raiz().absolutePath, "--json")))
        if (!r.ok || r.json == null) throw GradleException("deckard practica estado: ${r.mensajeDeError()}")
        return r.json
    }

    @Suppress("UNCHECKED_CAST")
    protected fun ejerciciosDeLaPractica(): List<String> = ((estado()["ejercicios"] as? Map<String, Any?>) ?: emptyMap()).keys.sorted()

    @Suppress("UNCHECKED_CAST")
    protected fun bancoEfectivo(): String =
        if (banco.isPresent) banco.get().asFile.absolutePath else ((estado()["practica"] as Map<String, Any?>)["banco"] as String)
}

/** `gradle deckardAgregar --ejercicio tp8-…` (o `--guia guias/tp08.yaml`). */
@DisableCachingByDefault(because = "Invoca la CLI externa de deckard y no es cacheable")
abstract class DeckardAgregar : TareaDeckard() {
    @get:Input
    @get:Option(option = "ejercicio", description = "Ejercicio del banco a sumar (repetible).")
    abstract val ejercicios: ListProperty<String>

    @get:Input
    @get:Optional
    @get:Option(option = "guia", description = "Sumar todos los ejercicios de esta guía.")
    abstract val guia: Property<String>

    @get:Input
    @get:Option(option = "sin-base", description = "No traer los trabajos de base de sus relaciones.")
    abstract val sinBase: Property<Boolean>

    init {
        description = "Suma ejercicios del banco (y su cadena de base) como subproyectos de la práctica."
        sinBase.convention(false)
    }

    @TaskAction
    fun agregar() {
        val argumentos = mutableListOf("practica", "agregar", raiz().absolutePath)
        argumentos += ejercicios.get()
        guia.orNull?.let { argumentos += listOf("--guia", it) }
        if (sinBase.get()) argumentos += "--sin-base"
        if (ejercicios.get().isEmpty() && !guia.isPresent) throw GradleException("Indicá --ejercicio <id> o --guia <guía>.")
        informar(deckardJson(conBanco(argumentos + "--json")), "Ejercicios agregados")
        logger.lifecycle("  (settings.gradle.kts cambió: la próxima corrida de Gradle ya ve los subproyectos nuevos)")
    }
}

/** `gradle deckardSincronizar [--forzar]`. */
@DisableCachingByDefault(because = "Invoca la CLI externa de deckard y no es cacheable")
abstract class DeckardSincronizar : TareaDeckard() {
    @get:Input
    @get:Option(option = "forzar", description = "Pisar también lo modificado en la práctica.")
    abstract val forzar: Property<Boolean>

    init {
        description = "Regenera la práctica desde el banco sin pisar lo modificado (falla con los conflictos)."
        forzar.convention(false)
    }

    @TaskAction
    fun sincronizar() {
        val argumentos = mutableListOf("practica", "sincronizar", raiz().absolutePath, "--json")
        if (forzar.get()) argumentos += "--forzar"
        informar(deckardJson(conBanco(argumentos)), "Práctica sincronizada")
    }
}

/** `gradle deckardEstado`. */
@DisableCachingByDefault(because = "Invoca la CLI externa de deckard y no es cacheable")
abstract class DeckardEstado : TareaDeckard() {
    init {
        description = "Muestra los ejercicios, el commit del banco y lo que cambió de cada lado."
    }

    @Suppress("UNCHECKED_CAST")
    @TaskAction
    fun mostrar() {
        val e = estado()
        val p = e["practica"] as Map<String, Any?>
        logger.lifecycle("${p["nombre"]} · banco ${p["banco"]} @ ${p["commit_banco"] ?: "?"} (actual: ${e["commit_banco_actual"] ?: "?"})")
        for ((id, info) in (e["ejercicios"] as Map<String, Map<String, Any?>>)) {
            val base = if (info["motivo"] == "base") " — base de ${(info["traido_por"] as? List<*>)?.joinToString(", ")}" else ""
            logger.lifecycle("  • $id$base")
        }
        for (clave in listOf("modificados_en_practica", "cambiados_en_banco", "nuevos_en_banco", "conflictos_pendientes")) {
            val lista = e[clave] as? List<*> ?: continue
            if (lista.isNotEmpty()) logger.lifecycle("  ${lista.size} ${clave.replace('_', ' ')}")
        }
    }
}

/** `gradle deckardVerificarContrato [--ejercicio id]`: el lint de deckard (contrato y arquitectura) sobre el banco. */
@DisableCachingByDefault(because = "Invoca la CLI externa de deckard y no es cacheable")
abstract class DeckardVerificarContrato : TareaDeckard() {
    @get:Input
    @get:Option(option = "ejercicio", description = "Sólo estos ejercicios (por omisión, todos los de la práctica).")
    abstract val ejercicios: ListProperty<String>

    init {
        description = "Revisa con deckard bank lint que la solución de la cátedra cumpla el contrato y las reglas de arquitectura."
    }

    @Suppress("UNCHECKED_CAST")
    @TaskAction
    fun verificar() {
        val ids = ejercicios.get().ifEmpty { ejerciciosDeLaPractica() }
        val banco = bancoEfectivo()
        var errores = 0
        for (id in ids) {
            val r = deckardJson(listOf("bank", "lint", id, "--banco", banco, "--json"))
            val hallazgos = (r.json?.get("hallazgos") as? List<Map<String, Any?>>) ?: emptyList()
            val propios = hallazgos.filter { it["regla"] in setOf("contrato", "arquitectura", "firmas") || it["nivel"] == "error" }
            for (h in propios) {
                logger.error("  ✗ $id [${h["regla"]}] ${h["mensaje"]}")
                if (h["nivel"] == "error") errores++
            }
            if (propios.isEmpty()) logger.lifecycle("  ✓ $id")
        }
        if (errores > 0) throw GradleException("$errores problema(s) de contrato o arquitectura en la solución de la cátedra.")
    }
}

/** `gradle deckardEmpaquetar`: un `.ripkg` por ejercicio en `build/deckard/`. */
@DisableCachingByDefault(because = "Invoca la CLI externa de deckard y no es cacheable")
abstract class DeckardEmpaquetar : TareaDeckard() {
    @get:Internal
    abstract val salida: DirectoryProperty

    @get:Input
    @get:Option(option = "ejercicio", description = "Sólo estos ejercicios (por omisión, todos).")
    abstract val ejercicios: ListProperty<String>

    init {
        description = "Empaqueta cada ejercicio de la práctica como .ripkg (sin la solución) en build/deckard/."
    }

    @TaskAction
    fun empaquetar() {
        val ids = ejercicios.get().ifEmpty { ejerciciosDeLaPractica() }
        val banco = bancoEfectivo()
        val dir = salida.get().asFile.apply { mkdirs() }
        for (id in ids) {
            val destino = File(dir, "$id.ripkg")
            val r = deckard("export", "pack", id, "--banco", banco, "--salida", destino.absolutePath)
            if (r.codigo != 0 || !destino.isFile) throw GradleException("deckard export pack $id: ${r.mensajeDeError()}")
            logger.lifecycle("  ✓ ${destino.relativeTo(raiz())}")
        }
    }
}

/** `gradle deckardInstalar`: baja el binario de deckard (PyInstaller) para esta plataforma. */
@DisableCachingByDefault(because = "Invoca la CLI externa de deckard y no es cacheable")
abstract class DeckardInstalar : DefaultTask() {
    @get:Input
    abstract val version: Property<String>

    @get:Input
    abstract val url: Property<String>

    init {
        group = "deckard"
        description = "Descarga el binario autocontenido de deckard en ~/.cache/deckard/bin/ (para máquinas sin Python)."
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun instalar() {
        val version = version.get()
        val tramo = if (version == "latest") "latest/download" else "download/v${version.removePrefix("v")}"
        val direccion = url.get().replace("{tramo}", tramo).replace("{plataforma}", Deckard.plataforma())
        val destino = Deckard.binarioInstalado()
        destino.parentFile.mkdirs()
        logger.lifecycle("Descargando $direccion")
        URI(direccion).toURL().openStream().use { entrada -> destino.outputStream().use { entrada.copyTo(it) } }
        destino.setExecutable(true)
        logger.lifecycle("✓ deckard instalado en $destino")
    }
}
