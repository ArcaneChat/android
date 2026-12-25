# Generación de APK y pruebas con cuentas desechables

## Continuación: reintentos persistentes y compatibilidad instalada

**Ampliación comprobada el24 de diciembre de2026**, código `285a8c85526f05745a2966ddba31cb094fd97c12`:

| Evidencia nueva | Resultado |
| --- | --- |
| [APK con reintentos persistentes — 51696483222](https://github.com/arcane15248-lang/android/actions/runs/51696483222) | Compilación arm64, firma API26, paquete, mínimo Android y checksum satisfactorios. |
| [Descargar nueva beta](https://github.com/arcane15248-lang/android/actions/runs/51696483222/artifacts/17813062144) | Artefacto `app-preview.apk`: APK, metadatos y `SHA256SUMS`. |
| [Actualización instalada + suite Android + red — 51696480126](https://github.com/arcane15248-lang/android/actions/runs/51696480126) | **Satisfactorio**. Baseline `c3b609e8e857591a6921f3b04cb7eef706d9929f`, candidata `285a8c8`, emulador x86_64 API37. |
| [Reportes nuevos](https://github.com/arcane15248-lang/android/actions/runs/51696480126/artifacts/17812784615) | `instrumented-test-results`: incluye carpeta `upgrade` con preflight, salida de cada fase y `result.json`. |
| [Formato — 51696185125](https://github.com/arcane15248-lang/android/actions/runs/51696185125) | Spotless satisfactorio. |
| [Lógica y vectores — 51695900557](https://github.com/arcane15248-lang/android/actions/runs/51695900557) | Tests Python/vectores satisfactorios. Localmente24 tests Python y vectores Node pasan. |

### Qué se ejecutó realmente

- **Actualización instalada:** dos fases ejecutadas directamente sin Orchestrator (`prepareBaseline` y `verifyAfterUpgrade`), ambas satisfactorias. Instala sobre la beta anterior sin `uninstall`, `pm clear`, downgrade ni re-firma. Ambas APK se construyeron en el mismo runner con la misma clave debug.
- Conservación comprobada: preferencias ordinarias de ensayo, namespace comunitario v1, identidad emisora, aceptación local existente, credencial guardada, orden de secuencia y disponibilidad de la clave Keystore original. Una renovación de ensayo se firma con esa clave. Campos opcionales ausentes siguen apagados; campos desconocidos se conservan.
- **Suite normal:**36 casos encontrados, **34 pasados, 2 omitidos intencionadamente, 0 fallos y 0 errores**. Las dos omisiones son exactamente los métodos fixture anteriores: exigen opt-in y ya se ejecutaron en sus fases separadas. No se presentan como pasados dentro de esa suite.
- **Comunidad:**31 pasados y2 fixtures omitidos en la suite normal; incluye3 tests nuevos de trabajos únicos persistentes, cancelación al desactivar y trabajo obsoleto de una cuenta eliminada. La prueba de red vuelve a crear dos perfiles desechables y pasa.
- Se corrigió un primer intento de QA que no podía comprobar el antecesor con el checkout superficial: ahora la ejecución de actualización obtiene la historia antes de verificarla. El primer fallo fue de preparación, no una actualización instalada fallida.

### Nueva APK y límite de firma

- `ArcaneChat-foss-debug-arm64-v8a-2.73.0.apk`, paquete `chat.delta.lite.beta`, código300007592, minSdk21, ABIarm64-v8a.
- SHA-256 **APK**: `46dd786ea649d7bccd50aba9e7078161c1e98b44f8b3339de1dae5a307273972`.
- Certificado debug SHA-256: `dc14bc4b2de58331b12753bdc451f88f324712c094f365ffacb2c02df9ca8dd4`.
- El certificado difiere del de la preview anterior. **No se afirma que esta descarga actualice esa preview instalada**. No se dispone de su clave privada y no se elude la comprobación de firma de Android.
- El ensayo de instalación usa APKs **x86_64 con firma de ensayo común**; no prueba esta APK arm64 sobre la instalación del usuario. Por ello `installed_upgrade_tested=false` permanece correcto en los metadatos de la descarga.
- Se conserva el mínimo de la app API21 y la función comunitaria API26+. Esta ejecución fue API37; no demuestra funcionamiento de este cambio en API21–26.

La automatización incorpora WorkManager sobre la bandeja consentida, con requisito de red y cinco intentos por trabajo, además de los reintentos en memoria. No automatiza decisiones de confianza, emisión, renovación ni relevos. No se cambian el protocolo v1 ni el esquema del núcleo de chat. Se documentan las restricciones de Android y la ventana entre guardado y registro del trabajo en la [guía de compatibilidad](community-apk-compatibility.md).

Siguen pendientes la actualización con la APK concreta del usuario, prueba sobre teléfono físico, reanudación tras reinicio real del sistema, sincronización entre dispositivos e inspección integral de datos de chat/adjuntos. No se publicó ninguna release.

Para descargar esta beta comprobada (en una carpeta nueva):

```sh
gh run download 51696483222 --repo arcane15248-lang/android \
  --name app-preview.apk --dir build/community-preview-persistent
(cd build/community-preview-persistent && sha256sum -c SHA256SUMS)
```

## Evidencia histórica de la beta anterior — 24 de diciembre de 2026

**APK beta generada y verificada; suite Android completa y prueba comunitaria de red satisfactorias en GitHub Actions.** No se publicó una release.

| Evidencia | Resultado |
| --- | --- |
| [APK final — ejecución 51660531437](https://github.com/arcane15248-lang/android/actions/runs/51660531437) | Build, firma, identidad, ABI, checksum y subida correctos. Commit `c3b609e8e857591a6921f3b04cb7eef706d9929f`. |
| [Descargar artefacto `app-preview.apk`](https://github.com/arcane15248-lang/android/actions/runs/51660531437/artifacts/17798078404) | ZIP con APK, `preview-metadata.json` y `SHA256SUMS`; puede requerir iniciar sesión en GitHub. |
| [Instrumentación — ejecución 51659602112](https://github.com/arcane15248-lang/android/actions/runs/51659602112) | Suite completa satisfactoria en emulador x86_64 API37. Commit `e55beb2`; red comunitaria habilitada. |
| [Resumen independiente de sus JUnit — ejecución 51660906900](https://github.com/arcane15248-lang/android/actions/runs/51660906900) | **31 casos pasados, 0 omitidos, 0 fallidos, 0 errores**. Incluye **28 comunitarios**, de ellos uno de red realmente ejecutado. Descarga y analiza los resultados anteriores, sin crear otras cuentas. |
| [Reportes de instrumentación](https://github.com/arcane15248-lang/android/actions/runs/51659602112/artifacts/17797373800) | Artefacto `instrumented-test-results`, con JUnit y reportes de esa ejecución. |
| [Tests JVM del proyecto — ejecución 51654163782](https://github.com/arcane15248-lang/android/actions/runs/51654163782) | Satisfactorios. |
| [Spotless — ejecución 51655772499](https://github.com/arcane15248-lang/android/actions/runs/51655772499) | Satisfactorio tras corregir formato. |
| [Comprobaciones offline — ejecución 51660067710](https://github.com/arcane15248-lang/android/actions/runs/51660067710) | Vectores públicos Node y tests Python satisfactorios; localmente **20 tests Python** pasan. |

Entre el commit instrumentado y el de la APK final solo cambiaron herramientas de QA/workflows, no el código ni los recursos de la aplicación.

### Identidad de la APK final

- Archivo: `ArcaneChat-foss-debug-arm64-v8a-2.73.0.apk`.
- Paquete: `chat.delta.lite.beta`; versión `2.73.0`, `versionCode=300007592`.
- ABI: `arm64-v8a`; Android mínimo de la APK: API21. La función comunitaria requiere API26+.
- Firma verificada con el `apksigner` oficial para API26. Certificado debug SHA-256: `ca1c5a11cbb1cedd672866285af7d184982c7a768062f9e585f384113bd809e4`.
- **SHA-256 del archivo APK**: `69fb626e01ac8c711d15b4efb021965656201a80dbe47585d735fcb3103911eb`.
- El digest del ZIP del artefacto es distinto: `28f99a2215f2adddcb63250436f321bfb0b5c7b010c08493f873b758e200525e`.

Es una **preview debug desechable**, no una actualización de la release instalada. La clave debug puede cambiar entre runners/compilaciones; no se garantiza actualización sobre otra beta. No desinstales tu aplicación cotidiana ni borres sus datos para probarla.

### Cuentas y alcance real

La prueba de red creó dos perfiles nuevos (emisor y receptor) en `ci-chatmail.testrun.org` y pasó concesión, aceptación explícita, importación automática, renovación, retirada, persistencia y rechazo de replay/destinatario incorrecto. No usa cuentas personales ni entrega sus contraseñas por chat. La limpieza elimina los perfiles locales y su clave temporal; **no elimina las cuentas remotas del relay**. Son cuentas automáticas desechables, no cuentas persistentes para acceso manual del usuario.

No se afirma que se haya verificado «todo»: la instrumentación se ejecutó en emulador, no en un teléfono físico. Quedan fuera la inspección visual integral, sincronización real entre dos dispositivos, relevo físico entre Keystores y actualización sobre la APK del usuario. La APK arm64 se compiló/verificó; la variante ejecutada en el emulador es x86_64.

### Entorno local y bloqueos resueltos

- Actions ya está accesible. Los errores404/403 de intentos anteriores quedaron superados; no es necesario volver a habilitarlo para estas ejecuciones.
- El sandbox no dispone de una cadena Android local completa y las descargas Gradle anteriores fallaron por SSL. **La compilación y las pruebas Android reales se hicieron en Actions**, no localmente.
- Los primeros instrumentados fallaron porque emulator-runner separa su entrada por líneas y rompía la continuación de comandos. Se movió el comando a `scripts/ci-community-instrumented.sh`.
- La primera ejecución real pasó los28 casos comunitarios pero falló un test preexistente de protección de pantalla: buscaba el ajuste en `preferences_advanced`, aunque vive en `preferences_privacy`. Se corrigió únicamente la referencia del test; la protección no se desactivó. La repetición pasó los31 casos.
- La comprobación inicial de metadatos rechazó el nuevo formato textual `V2 Signer:` de build-tools37, no la firma. Se añadió soporte estricto para ese formato de un solo firmante, con test de regresión; la APK final pasó la verificación completa.
- La descarga directa de artefactos/logs desde el sandbox falla por EOF al acceder al almacenamiento externo de GitHub. Los artefactos sí están publicados en Actions; no se incluye una copia binaria local ficticia. Los resúmenes se contrastaron mediante annotations de la API y un job que descargó los JUnit en GitHub.

## Publicación

Los cambios se publicaron únicamente en `arena/062229d2-android`. Se abrió la [PR1](https://github.com/arcane15248-lang/android/pull/1); las correcciones posteriores de QA permanecen en esta rama. No se publicó una release.

## Vía 1 — GitHub Actions

Actions está disponible en https://github.com/arcane15248-lang/android/actions. No compartas tokens, contraseñas ni claves privadas en la conversación.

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

Para descargar la APK final ya comprobada:

```sh
gh run download 51660531437 --repo arcane15248-lang/android \
  --name app-preview.apk --dir build/community-preview
# Desde esa carpeta, comprobar el hash del archivo APK:
(cd build/community-preview && sha256sum -c SHA256SUMS)
```

Para otras ejecuciones satisfactorias, consulta sus artefactos:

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
