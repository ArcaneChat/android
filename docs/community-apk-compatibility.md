# Compatibilidad con la APK actual y automatización

Estado: la beta anterior y sus pruebas Android/red están documentadas en el [runbook de QA](community-qa-runbook.md). Esta ampliación añade reintentos persistentes y un ensayo automatizado de instalación sobre una beta anterior. La [ejecución51696480126](https://github.com/arcane15248-lang/android/actions/runs/51696480126) pasó ambas fases de instalación y la suite Android/red:34 casos pasados,2 fixtures omitidos en la suite normal por ejecutarse aparte y0 fallos. Su baseline/candidata x86_64 comparten una clave debug de ensayo; no se extrapola a las firmas de las APK distribuidas por otros runners. No hay APK del usuario adjunta para contrastar; no se garantiza una actualización sobre su instalación.

## Qué se conserva en el proyecto

- Aplicación mínima Android 5/API 21, `compileSdk`/`targetSdk` 37: esta ampliación no cambia estos valores.
- Función comunitaria disponible desde Android 8/API 26. Los accesos anteriores a API26 avisan del requisito; no se crea el procesador automático. La aplicación general mantiene su mínimo21.
- No se cambia el esquema de la base de datos del chat, JNI, el submódulo del núcleo ni las insignias oficiales. Las preferencias comunitarias tienen su namespace existente por huella, con campos nuevos opcionales; ausencia de campos equivale a automatización y sincronización apagadas.
- No se cambia la identidad de paquete, configuración de firma ni `versionCode` existente. No se solicitan claves privadas ni contraseñas de firma en conversación o repositorio.
- Una compilación con el mismo nombre visible no implica que pueda actualizar la instalada. Hace falta contrastar paquete, firmantes, versión y dispositivo.

### Paquetes que define el proyecto

| Variante | applicationId |
|---|---|
| Foss release | `chat.delta.lite` |
| Foss debug / APK de preview | `chat.delta.lite.beta` |
| Gplay release | `com.github.arcanechat` |
| Gplay debug | `com.github.arcanechat.beta` |

La preview Foss debug **no reemplaza una APK release**: tiene otro paquete y normalmente otra firma. Es para pruebas separadas. Sus perfiles y claves comunitarias tampoco son los de la instalación release. No desinstales la aplicación actual para forzar una actualización; podrías perder datos y claves no exportables.

Para distribuir una actualización real se necesita la misma variante e identidad de firma admitida por Android, una política adecuada de `versionCode` y pruebas de actualización. El árbol sigue indicando versión 2.73.0 / código30000759; no se ha reservado ni publicado una versión nueva.

## Verificador local de requisitos de actualización

Incluido `scripts/check-apk-upgrade.py`. No instala, modifica ni sube APKs. Requiere Python3.9+ y herramientas oficiales del Android SDK:

- `apkanalyzer`, en Android SDK Command-line Tools.
- `apksigner`, en Android SDK Build Tools.

Compara una APK base/monolítica actual y una candidata firmada:

```sh
python3 scripts/check-apk-upgrade.py actual.apk candidata.apk \
  --apksigner "$ANDROID_HOME/build-tools/<version>/apksigner" \
  --apkanalyzer "$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer" \
  --device-sdk 35 \
  --device-abi arm64-v8a \
  --device-abi armeabi-v7a
```

Sustituye versión, API y ABI por las reales. Puedes obtener la API y las ABI del teléfono conectado mediante `adb shell getprop ro.build.version.sdk` y `adb shell getprop ro.product.cpu.abilist`. La APK instalada puede obtenerse por el canal de distribución original o, en tu dispositivo autorizado, consultando sus rutas mediante `adb shell pm path <applicationId>` y copiando la base con `adb pull <ruta> actual.apk`. Si aparecen varias APKs se trata de un conjunto split: este script **no valida el conjunto completo**.

El script ejecuta `apksigner verify`, exige poder identificar todos los firmantes y compara sus SHA-256, además del paquete, código de versión, mínimo Android y ABI indicadas. Si se indica API, también la pasa al verificador de firmas. No basta con imprimir certificados sin verificar la APK. La lectura ZIP identifica ABI sin extraer archivos.

- Salida JSON con `static_requirements_match` y listas de errores/advertencias.
- Código0: coinciden los requisitos estáticos comprobados, **no significa instalación o ejecución garantizadas**.
- Código1: requisitos no coincidentes.
- Código2: no se pudo completar la inspección (herramientas ausentes, APK inválida, salida no admitida…).

Es conservador: firmantes distintos se rechazan sin evaluar linajes de rotación de claves que Android podría admitir. Mismo `versionCode` genera advertencia, no una declaración de versión nueva. Sin API/ABI concretas se emiten advertencias por cobertura incompleta. No valida `sharedUserId`, permisos, migraciones, bibliotecas nativas completas, splits ni funciones en runtime.

## Automatización de envío de credenciales

En la pantalla comunitaria de un perfil emisor activo:

1. Activa **Envío automático a destinatarios**, lee el alcance y confirma mediante el bloqueo del dispositivo disponible.
2. Emite una concesión, renovación o retirada del modo habitual. **La emisión sigue siendo explícita**; no se renuevan credenciales ni se aprueban relevos sin intervención.
3. La emisión y su destino se guardan juntos en preferencias. La bandeja mantiene solo el estado más reciente por sujeto; una retirada nueva sustituye una concesión todavía pendiente. Activarlo no envía credenciales antiguas retroactivamente.
4. El worker de la aplicación comprueba la identidad del perfil y la huella actual del destinatario antes de poner el mensaje con prefijo en la cola nativa del chat. Si cambió la huella, no lo redirige al contacto equivocado.
5. El contador **Pendientes en la bandeja comunitaria** informa de lo que todavía no se puso en la cola nativa. Cero **no confirma recepción ni aplicación por el destinatario**; consulta el estado del chat.

Si falla la puesta en cola o publicación, se programan hasta cinco reintentos en este proceso: 5s, 30s, 2min, 5min y 15min, más el agrupamiento de eventos de dos segundos. Además, antes de intentar vaciar una bandeja activa no vacía se registra un trabajo único de **WorkManager**, con requisito de red, retraso mínimo inicial de10s, backoff exponencial desde30s y hasta cinco intentos por trabajo. Este trabajo sobrevive al cierre del proceso y reinicio del dispositivo según las restricciones de Android. Solo reintenta la bandeja; no emite, renueva, importa confianza ni publica historiales automáticamente.

El trabajo y el procesador normal usan el mismo ejecutor serial. Solo se guardan ID de cuenta y huella del perfil en sus parámetros: cada ejecución vuelve a comprobar que la cuenta existe, sigue habilitada, conserva esa identidad y tiene consentimiento activo. Un ID reutilizado no puede redirigir pendientes a otro perfil. Desactivar cancela el trabajo al reconciliar; aunque se ejecute antes de esa cancelación, la comprobación actual impide enviar. Los trabajos no contienen tokens, claves, contactos ni decisiones de confianza.

La aplicación no se mantiene viva artificialmente. Android puede demorar los trabajos y no los ejecuta mientras la app esté forzada a detenerse. Hay una ventana entre guardar la emisión y registrar el trabajo: si el proceso muere ahí, el arranque siguiente recupera la bandeja. Alcanzar cinco intentos no borra pendientes. La reconexión de red, reiniciar la aplicación o una nueva acción vuelve a revisar pendientes sin depender del temporizador anterior. La reconexión no fuerza una lectura de todo el historial. **Revisar mensajes sincronizados** o una nueva emisión/configuración reinicia el presupuesto de reintentos. Una vez aceptado por la cola nativa, los reintentos de red corresponden al núcleo existente.

Desactivar cancela las entradas de la bandeja comunitaria no enviadas, pero no mensajes ya encolados por el chat ni copias remotas. El relevo de autoridad desactiva el envío automático y elimina pendientes del emisor anterior; el sucesor empieza con esta opción apagada. La opción, IDs locales de contacto y la bandeja no se sincronizan. Sí se pueden sincronizar las credenciales públicas emitidas, si se activó esa función por separado.

Una interrupción después del encolado nativo y antes de confirmar el guardado local puede repetir el mismo mensaje tras reiniciar. No se promete entrega exactamente una vez; la recepción por secuencia y token es idempotente. No hay difusión a todos los observadores ni automatización en clientes sin soporte.

## Pruebas y compilación automatizadas

- Workflow **Community offline checks**: valida vectores públicos con Node y ejecuta las pruebas Python del preflight. Se ejecuta por cambios relevantes o manualmente; no requiere claves ni afirma verificar una APK real.
- Workflow existente **Upload Preview APK**: ahora admite `workflow_dispatch` además de PR y usa Java21, igual que el workflow de pruebas unitarias. La ejecución manual publica el artefacto de preview si termina correctamente. La preview sigue siendo Foss debug arm64-v8a, no una release firmada para actualizar la instalada.
- Los tests JVM comunitarios se incorporan al conjunto existente de `testFossDebugUnitTest`. Las pruebas instrumentadas de almacén/Keystore se incorporan a `connectedFossDebugAndroidTest`.

La compilación remota funciona en Actions; las ejecuciones reales y el procedimiento local se documentan en el [runbook de QA](community-qa-runbook.md). No se publicó una release.

Pruebas locales disponibles:

```sh
python3 -m unittest discover -s scripts/tests -v
node scripts/check-community-badge-vectors.mjs
./gradlew testFossDebugUnitTest --tests 'org.thoughtcrime.securesms.community.*'
./gradlew connectedFossDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.package=org.thoughtcrime.securesms.community
```

La beta anterior pasó31 pruebas Android (28 comunitarias, incluida red real). Para la ampliación actual hay24 tests Python de lógica/orquestación y vectores públicos Node comprobables localmente; las pruebas nuevas de WorkManager y actualización requieren el emulador. No confundir los mocks de Python con una instalación Android real.

## Ensayo automático sobre una beta anterior

Solo se admite **un emulador desechable API26+**, paquete beta exacto y APKs con firmas compatibles. El harness no borra datos, desinstala, hace downgrade ni vuelve a firmar APKs:

```sh
bash scripts/test-community-apk-upgrade.sh anterior.apk candidata.apk candidata-test.apk
```

1. Verifica paquete, firmas, versión, API y ABI **antes** de instalar.
2. Instala la beta anterior y la instrumentación de la candidata.
3. Ejecuta únicamente `CommunityUpgradeFixtureTest#prepareBaseline`, sin Orchestrator: genera una identidad sintética Keystore, una credencial aceptada, secuencia y ajustes v1 sin campos opcionales.
4. Detiene el proceso e instala la candidata con `adb install -r`.
5. Ejecuta `verifyAfterUpgrade`: comprueba ajustes, identidad, credencial, aceptación, secuencia y clave Keystore conservados. La falta de campos opcionales no activa envío automático ni sync. Un campo desconocido se conserva. Emite una renovación de ensayo con la misma clave para verificar su disponibilidad.
6. Exige que ambas fases hayan ejecutado exactamente un test satisfactorio; un código cero de `adb` no basta. Solo después escribe `result.json`.

Los métodos fixture están omitidos en las suites normales: requieren `communityUpgradeFixture=true` y nunca se habilitan para una cuenta real. Los registros de ensayo se limpian después de verificar; ante un fallo se conservan en el emulador desechable para diagnóstico. Este ensayo no prueba por sí mismo todos los datos de chat, adjuntos, permisos ni splits.

El workflow existente permite construir una versión antecesora y candidata **con la misma clave debug del runner**, sin re-firmar archivos distribuidos:

```sh
gh workflow run instrumented-tests.yml \
  --repo arcane15248-lang/android --ref arena/062229d2-android \
  -f community_network_e2e=true \
  -f community_upgrade_baseline=c3b609e8e857591a6921f3b04cb7eef706d9929f
```

Exige un SHA completo antecesor y el mismo núcleo y entradas de compilación nativa para reutilizar sus bibliotecas. No cambia de rama. Es una instalación sobre código anterior con firma de ensayo compartida: **no demuestra** que una release, otra beta firmada por otro runner o la APK del usuario admita la actualización. El mismo `versionCode` prueba reinstalación sobre código anterior, no una nueva versión de distribución. El reporte se incorpora al artefacto `instrumented-test-results/upgrade`.

## Aceptación antes de distribuir

1. Generar candidata de ensayo y ejecutar el preflight con la APK actual y dispositivo concretos.
2. En un dispositivo de prueba respaldado, instalar sobre la misma variante sin borrar datos; comprobar cuentas, mensajes, adjuntos, ajustes y sistema oficial de insignias.
3. Probar que una actualización conserva el namespace comunitario y claves Keystore, con automatización inicialmente desactivada si no había consentimiento.
4. Con consentimiento activo, emitir sin conexión, cerrar/reabrir proceso y comprobar envío al destinatario correcto sin segunda confirmación; ensayar fallo de cola, renovación/retirada pendiente y duplicados.
5. Desactivar mientras hay pendientes y autorizar un relevo: las emisiones antiguas pendientes no deben salir. Un diálogo de emisión abierto antes de cambiar de emisor debe fallar, no emitir bajo otra clave.
6. API21–25: el chat y las insignias oficiales continúan disponibles, la función comunitaria informa del requisito26. API26+: configuración, emisión, recepción y sincronización con dos dispositivos reales.
7. Contrastar firma release mediante herramientas oficiales y la instalación real, sin cambiar firma ni desinstalar para ocultar incompatibilidades.
