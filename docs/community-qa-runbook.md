# Generación de APK y pruebas con cuentas desechables

## Estado comprobado

- No hay APK nueva generada en el sandbox ni cuentas remotas de prueba creadas desde él.
- El entorno local no tiene Android SDK, NDK, `adb`, emulador ni una distribución Gradle instalada. La distribución Gradle tampoco se pudo descargar anteriormente por un error SSL.
- GitHub devuelve cero workflows y cero ejecuciones visibles en este fork. El intento de lanzar `preview-apk.yml` devolvió HTTP404; consultar la administración de permisos de Actions devolvió HTTP403 (`Resource not accessible by integration`). La presencia de los YAML en el repositorio no demuestra que Actions esté habilitado o accesible para esta conexión.
- Las comprobaciones locales pasan: 35 tests JVM puros, 24 del almacén mediante preferencias simuladas, 12 tests Python y vectores Node. No son pruebas de una APK instalada.
- Hay 27 pruebas comunitarias instrumentadas sin red y una nueva prueba de red opt-in. La nueva prueba solo se comprobó mediante compilación parcial con firmas Android/stubs; no se ejecutó.

No se afirma que se haya verificado «todo»: instalación, interfaz, transporte real, sincronización entre dispositivos y actualización sobre una APK existente requieren ejecución real y evidencias separadas.

## Publicación e intentos de ejecución

El código de implementación y pruebas se publicó únicamente en `arena/062229d2-android`, commit `60c82bbafedc17d2b9c0d425b5b075b74d3515e5`. No se abrió una PR ni se publicó una release. Después del push se intentaron ambos `workflow run` indicados más abajo: los dos devolvieron HTTP404. La consulta posterior siguió mostrando cero workflows/ejecuciones accesibles. Por ello no hay identificador de ejecución, APK ni cuentas remotas creadas como resultado de esos intentos. Es necesario habilitar/acceder a Actions antes de retomarlos.

## Vía 1 — GitHub Actions

Es necesario habilitar Actions en el fork, en:

https://github.com/arcane15248-lang/android/actions

Si ya está habilitado y siguen apareciendo errores de acceso, revisa los permisos de la conexión GitHub de Arena y reconéctala con acceso a Actions. No compartas tokens, contraseñas ni claves privadas en la conversación.

Los cambios deben estar publicados en `arena/062229d2-android`. Desde un equipo con `gh` autorizado:

```sh
gh workflow run preview-apk.yml \
  --repo arcane15248-lang/android \
  --ref arena/062229d2-android

gh workflow run instrumented-tests.yml \
  --repo arcane15248-lang/android \
  --ref arena/062229d2-android \
  -f community_network_e2e=true

gh run list --repo arcane15248-lang/android --branch arena/062229d2-android
```

El primer workflow genera una preview Foss debug arm64-v8a si compila correctamente. El segundo compila para emulador x86_64 y ejecuta la instrumentación; el parámetro explícito habilita la prueba comunitaria de red. Sin él, esa prueba se omite y no crea los dos perfiles nuevos. Las pruebas de onboarding preexistentes ya tienen su propio alta de cuenta de ensayo.

No se necesita firma release. La preview usa `chat.delta.lite.beta`, no reemplaza una instalación release y no se publica en tiendas.

Tras una ejecución satisfactoria, consulta sus artefactos:

```sh
gh run view <ID_REAL> --repo arcane15248-lang/android
# Crear una carpeta vacía y descargar allí el artefacto de la ejecución elegida.
gh run download <ID_REAL> --repo arcane15248-lang/android \
  --name app-preview.apk --dir build/community-preview
```

`<ID_REAL>` es el identificador devuelto por GitHub, no un valor de ejemplo para ejecutar literalmente. Una ejecución en cola o un artefacto existente no prueban que los tests hayan pasado: revisa resultado, commit probado, fallos y omisiones.

## Vía 2 — Equipo con Android SDK y emulador

Requisitos del proyecto: Java21, Android SDK platform37, NDK indicado en `ANDROID_NDK_ROOT`, Rust/rustup, Node y Python3. El wrapper conserva su distribución y checksum; no se rebajan versiones ni se omite verificación TLS para compilar. Instala/acepta las herramientas Android en tu equipo siguiendo su distribución oficial.

Con el checkout de esta rama y las variables `ANDROID_HOME` y `ANDROID_NDK_ROOT` configuradas:

```sh
# Compilar el núcleo, ejecutar tests JVM y crear APK beta para teléfono arm64.
bash scripts/run-community-qa.sh

# Además, instrumentación sin red comunitaria en un emulador desechable.
bash scripts/run-community-qa.sh --device

# Además, crear dos perfiles de ensayo y comprobar entrega real por el relay CI.
bash scripts/run-community-qa.sh --device --network
```

`--device` exige exactamente un emulador x86_64 API26+, sin teléfonos físicos conectados. Rechaza dispositivos cuyo `ro.kernel.qemu` no sea1. Android Test Orchestrator borra datos de la aplicación de prueba: **usa un emulador desechable, nunca tu instalación cotidiana**.

Resultados: `build/community-qa/apk/`, `SHA256SUMS` y reportes offline/network. El script se detiene si falla cualquier paso; no inventa artefactos ante un fallo. Su sintaxis y ayuda se validaron aquí, pero no la ejecución Android completa.

## Qué hace la nueva prueba de red

`CommunityNetworkE2eTest` solo corre con `communityNetworkE2e=true`, desde API26 y con paquete exacto `chat.delta.lite.beta`:

1. Crea dos perfiles nuevos mediante el RPC del núcleo, con nombres aleatorios de ensayo: emisor y receptor.
2. Inicializa su transporte en `ci-chatmail.testrun.org`, el servidor de pruebas ya utilizado por este proyecto. Comprueba configuración y dominio del transporte. No utiliza credenciales del usuario.
3. Intercambia únicamente sus identidades públicas mediante vCard y crea el chat entre ellos.
4. Configura una autoridad comunitaria temporal en Android Keystore y habilita su bandeja automática.
5. Envía una concesión por el procesador real; espera que llegue al chat receptor y comprueba que todavía no hay confianza comunitaria.
6. Concede consentimiento explícito desde el test, solicita revisión y espera la importación automática. No pega ni importa manualmente credenciales.
7. Emite renovación y retirada; espera que el estado recibido cambie por secuencia y se conserve al reabrir el almacén.
8. Reenvía la concesión antigua y comprueba que no sustituye la retirada. Comprueba también el rechazo de una huella destinataria incorrecta.
9. Detiene la automatización, elimina únicamente los perfiles locales creados, limpia sus preferencias y elimina la clave Keystore temporal. Conserva/restaura la selección previa del gestor de cuentas.

La prueba tiene límites temporales y necesita el relay disponible. **Eliminar el perfil local no borra la cuenta remota del relay**; su retención/caducidad depende del servidor. No se suben bases de datos, contraseñas, archivos de cuenta ni claves privadas como artefactos de este flujo.

## Lo que sigue fuera de esa prueba

- Inspección visual y accesibilidad de todas las pantallas.
- Vinculación real de dos dispositivos y recepción de lotes sync entre ellos.
- Relevo físico del emisor entre dos Keystores independientes (el test de migración existente usa almacenes aislados en un solo entorno Android).
- Actualización sobre la APK actual del usuario, con firma, variante, datos y dispositivo reales.
- Escenarios de largo plazo, batería, modo suspendido de Android, historiales masivos y compatibilidad de clientes ajenos.

Para esos casos utiliza la matriz de [interoperabilidad](community-badges-interoperability.md) y la guía de [compatibilidad APK](community-apk-compatibility.md). Un APK compilado y unos tests verdes no sustituyen esa matriz.
