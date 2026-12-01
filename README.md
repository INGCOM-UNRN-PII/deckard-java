# deckard-java

Plugin de Gradle de [deckard](https://github.com/INGCOM-UNRN/deckard) para las prácticas Java de Programación 2:
una práctica es un build multiproyecto con un subproyecto por ejercicio del banco, armado por
`deckard practica nueva`. El plugin expone las operaciones de deckard como tareas de Gradle; no reimplementa nada
(llama a `deckard … --json`). La especificación completa está en
[docs/deckard-java.md](https://github.com/INGCOM-UNRN/deckard/blob/main/docs/deckard-java.md).

## Uso

```bash
deckard practica nueva tp08 --banco ../enunciados/banco --guia ../enunciados/guias/tp08.yaml --catedra ../catedra
```

```kotlin
// tp08/settings.gradle.kts: mientras el plugin no esté publicado, desde su repositorio
pluginManagement { includeBuild("../deckard-java") }

// tp08/build.gradle.kts (fuera del bloque generado por deckard)
plugins {
    base
    id("ar.unrn.deckard")
}

deckard {
    // banco = file("../enunciados/banco")   // por omisión, el registrado en .deckard/practica.toml
    // ejecutable = "deckard"                // por omisión: $DECKARD_BIN, el PATH o el de deckardInstalar
    convenciones {
        checkstyle = true                   // con config/checkstyle/checkstyle.xml
        pmd = true                          // con reglas en config/pmd/*.xml
    }
}
```

| Tarea | Qué hace |
| :- | :- |
| `deckardAgregar --ejercicio <id> [--guia <guía>] [--sin-base]` | Suma ejercicios del banco (y su cadena de base) como subproyectos. |
| `deckardSincronizar [--forzar]` | Regenera desde el banco sin pisar lo modificado; falla con los conflictos (`<archivo>.banco`). |
| `deckardEstado` | Ejercicios, commit del banco y qué cambió de cada lado. |
| `deckardVerificarContrato [--ejercicio <id>]` | `deckard bank lint`: contrato y reglas de arquitectura de la solución de la cátedra. |
| `deckardEmpaquetar [--ejercicio <id>]` | Un `.ripkg` por ejercicio en `build/deckard/`. |
| `deckardInstalar` | Baja el binario de deckard (PyInstaller) a `~/.cache/deckard/bin/`, para máquinas sin Python. |
| `test` | El de Gradle: JUnit 5 y los `ArquitecturaTest` (ArchUnit) que genera deckard desde el contrato. |

## Desarrollo

```bash
gradle build                                   # compila y corre las pruebas (Gradle TestKit)
DECKARD_BIN=/ruta/a/deckard gradle test        # además, la prueba de punta a punta con deckard real
```

Requiere JDK 21 (el plugin se compila para Java 17; las pruebas corren con 21, como las prácticas).
