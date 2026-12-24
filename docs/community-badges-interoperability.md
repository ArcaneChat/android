# Community Badges v1 — propuesta experimental de interoperabilidad

**Estado:** borrador implementado en esta distribución; no es un estándar acordado ni una integración aceptada por otros clientes. Fecha: 2026-12-24.

Esta propuesta permite acreditar pertenencia a una comunidad, con autoridades que cada usuario acepta explícitamente. No modifica la identidad, las credenciales, la confianza ni la marca oficial del sistema de insignias de ArcaneChat.

## 1. Semántica de «oficial»

Una credencial puede significar «la comunidad X acredita a este perfil». No significa «este perfil es oficial de ArcaneChat», ni que los mantenedores del cliente respalden a la comunidad.

La UI debe mostrar **«Comunidad: X · aceptada por ti»**, el identificador de la autoridad y el estado de la acreditación. El nombre es autodeclarado. Los roles no conceden permisos de moderación, acceso, administración o facturación. No se reutiliza `ic_verified`, `DcContact.isVerified()`, `ProfileBadge`, `send_badge` ni `Chat-User-Badge`.

## 2. Autoridades y consentimiento

- No hay autoridades comunitarias aceptadas de fábrica, ni siquiera la creada por el propio usuario.
- La creación de una comunidad no equivale a aceptarla como observador.
- La identidad de autoridad es una clave de firma **independiente** de las claves OpenPGP del chat.
- Su identificador es `cb1-` seguido del SHA-256 de su clave pública DER SubjectPublicKeyInfo, codificado en base64url sin padding.
- Antes de aceptar, el usuario compara ese identificador completo por un canal de confianza independiente y confirma expresamente la comparación.
- El nombre y el perfil de chat declarados en la tarjeta no constituyen por sí solos una prueba de identidad ni de control de ese perfil.
- La aceptación inicial es por perfil observador y dispositivo. No se hereda de otros perfiles, mensajes, grupos o dispositivos. El consentimiento incluye seguir relevos autorizados por la autoridad aceptada, con las salvaguardas de la sección 7.
- La clave incluida en una tarjeta no es una fuente de confianza automática. Una credencial tampoco incorpora ni descarga su propia autoridad.
- Cambiar el nombre o el perfil declarados de una autoridad ya registrada se rechaza; esta primera versión no contiene un flujo de modificación de metadatos.
- Se puede dejar de confiar en una comunidad. Se ocultan sus acreditaciones localmente, pero se conservan la identidad aceptada y las versiones ya recibidas para mantener el orden si vuelve a aceptarse.

No se puede introducir unilateralmente una nueva autoridad en un cliente ajeno. Ese cliente debe implementar este formato y su propio consentimiento explícito; el reconocimiento predeterminado requeriría además una política aceptada por sus mantenedores, fuera del alcance de esta entrega.

## 3. Tarjeta pública de autoridad

Objeto JSON con exactamente estas claves:

| Campo | Tipo | Regla |
|---|---|---|
| `type` | string | `community-authority` |
| `v` | integer | `1` |
| `id` | string | Identificador derivado de `spki` |
| `name` | string | Nombre autodeclarado, no vacío, máximo 60 unidades UTF-16; sin caracteres de control o de formato |
| `profile` | string | Huella de perfil declarada: 40 o 64 dígitos hexadecimales; representación interna en mayúsculas |
| `spki` | string | DER SubjectPublicKeyInfo RSA, base64url sin padding |

La tarjeta se limita a 4.096 caracteres. Se admiten claves públicas RSA de 2.048 a 4.096 bits y un SPKI decodificado de hasta 1.024 bytes. El emisor Android crea RSA de 2.048 bits mediante Android Keystore.

Los nombres no son identificadores únicos. La tarjeta es pública, no contiene una clave privada y no se acepta por haber llegado desde un contacto con un nombre parecido al de la comunidad.

Ejemplo conceptual (los marcadores siguientes no son datos importables):

```json
{
  "type": "community-authority",
  "v": 1,
  "id": "cb1-<digest-SPKI>",
  "name": "Comunidad de ejemplo",
  "profile": "<huella del perfil dedicado>",
  "spki": "<clave pública DER en base64url>"
}
```

Hay tarjetas y credenciales públicas importables para pruebas en `src/test/resources/community/`. Nunca debe usarse una identidad de prueba como autoridad de producción.

## 4. Formato de credencial

Se usa **JWS Compact Serialization**, con tres partes base64url sin padding:

```text
BASE64URL(protected-header).BASE64URL(payload).BASE64URL(signature)
```

Integración de firma/verificación: JCA `SHA256withRSA`, correspondiente a JWS **RS256**. No hay un algoritmo criptográfico nuevo. Esta adaptación de formato no se presenta como una biblioteca JOSE auditada.

Cabecera protegida, exactamente dos campos, con orden y espacios de serialización no significativos para su interpretación:

```json
{"alg":"RS256","typ":"community-badge+jwt"}
```

`community-badge+jwt` es una etiqueta experimental de esta propuesta, **no un tipo registrado o avalado por una organización de estándares**. No se negocian algoritmos, no se aceptan URLs de claves ni claves embebidas en la cabecera. Se verifica sobre los segmentos originales codificados, sin volver a serializarlos.

Payload JSON con exactamente estos campos:

| Campo | Tipo | Regla |
|---|---|---|
| `v` | integer | `1` |
| `iss` | string | Identificador de autoridad ya aceptada por el observador |
| `sub` | string | Huella del perfil acreditado; no nombre, correo ni ID local de contacto |
| `badge` | string | Concesión: `member`, `supporter` o `moderator`; retirada: cadena vacía |
| `action` | string | `grant` o `revoke` |
| `seq` | integer | 1 a 9.007.199.254.740.991; versión monotónica del emisor |
| `iat` | integer | Segundos Unix de emisión, no negativos, hasta el límite entero anterior |
| `exp` | integer | Concesión: posterior a `iat`, como máximo 365 días después; retirada: `0` |

Los enteros no se aceptan como strings ni números con parte decimal. Los campos adicionales requieren una futura versión explícita; no se interpretan como extensiones implícitas.

Límites: credencial completa de hasta 8.192 caracteres; cabecera decodificada hasta 256 bytes, payload hasta 2.048 bytes y firma hasta 512 bytes. Se utiliza base64url canónico sin padding.

## 5. Aplicación de actualizaciones

El estado se identifica por `(observador, dispositivo, autoridad, sujeto)`. Hay **una acreditación actual por autoridad y sujeto**, no un conjunto independiente por cada rol.

1. Localizar la autoridad a partir de `iss`, solo para la búsqueda local. Los campos sin verificar no se usan para conceder confianza ni mostrar acreditación.
2. Exigir que esa autoridad ya haya sido aceptada.
3. Procesar la credencial y verificarla con su clave pública aceptada.
4. En la importación manual Android, exigir que `sub` sea la huella mostrada. La recepción automática almacena por `sub`; al consultar un perfil solo se muestra su huella exacta.
5. Aplicar la versión con mayor `seq`, no la de mayor caducidad ni la del último mensaje recibido.
6. Reimportar exactamente la misma credencial es idempotente.
7. La misma secuencia con contenido diferente se rechaza como conflicto.
8. Una actualización de un sujeto o autoridad no puede sustituir al estado de otro.

La secuencia es global por emisor en este MVP, aunque la comparación del estado sea por sujeto. Se reserva y persiste antes de firmar: los huecos por operaciones fallidas son válidos. No hay emisión multidispositivo concurrente ni reinicio de secuencia para la misma identidad.

### Vigencia

Una concesión es visible cuando `iat <= ahora < exp`. Una credencial hasta 300 segundos adelantada puede almacenarse, pero no se muestra antes de `iat`. Se rechazan adelantos mayores. El reloj es una entrada explícita de la validación para poder probar los límites sin depender de la fecha real.

Las credenciales caducadas siguen pudiendo importarse como estado histórico más reciente; no vuelven a mostrarse activas. La vista se recalcula al reanudar y mediante un temporizador al siguiente límite temporal, con comprobación periódica máxima de 60 segundos mientras está visible.

### Retirada

Una retirada usa `action=revoke`, `badge=""`, `exp=0` y una secuencia nueva. Se conserva como estado sin fecha de eliminación automática. Una concesión posterior requiere una secuencia superior.

La retirada **no es un borrado remoto**. Cada observador debe recibir la actualización; los mensajes con prefijo se importan automáticamente tras aceptación local. No se promete revocación inmediata de copias desconectadas, exportadas o mostradas por otros programas.

## 6. Transporte automático opcional y recepción

No se modifica MIME, JNI, el núcleo Rust ni el canal oficial de insignias. Se usan mensajes de texto ordinarios visibles con estos prefijos exactos, seguidos de un salto de línea LF:

| Prefijo | Cuerpo |
|---|---|
| `community-badge:v1` | Una credencial JWS (máximo 8.192 caracteres) |
| `community-rotation:v1` | Un relevo JWS (máximo 16.384 caracteres) |
| `community-migration-request:v1` | Solicitud para aprobación manual, no ejecutable por recepción |
| `community-updates:v1` | Objeto JSON `{v:1,items:[{kind,data},…]}` |
| `community-sync:v1` | Objeto JSON `{v:1,profile:<huella>,items:[{kind,data},…]}` |

En los objetos JSON anteriores todos los nombres de campos se entrecomillan. Se exigen exactamente los campos indicados. `kind` solo admite `badge` o `rotation`; `data` es el JWS correspondiente. No hay elementos de tipo confianza, clave privada, autorización de dispositivo o configuración del emisor.

- Lotes: máximo 48.000 unidades UTF-16, máximo 32 elementos, versión entera 1. Se dividen por tamaño y número. Primero se procesan relevos, después credenciales. Un elemento inválido no impide aplicar los demás; no hay atomicidad de lote.
- El observador multiaccount escucha `INCOMING_MSG` y `MSGS_CHANGED` y procesa en un worker serial, agrupando eventos durante dos segundos. Los eventos con ID de mensaje revisan esos mensajes; eventos globales, arranque y la revisión explícita buscan el texto `community-` por cada chat local no bloqueado, incluidos archivados. Se evita la búsqueda global del núcleo, limitada a 1.000 resultados; la búsqueda por chat no tiene ese tope.
- La aceptación de una comunidad solicita una revisión del historial. Se repiten pasadas productivas para resolver relevos recibidos en orden inverso, incluidos lotes separados.
- No se extraen credenciales incrustadas en prosa ni se interpreta HTML. Un JWS sin prefijo conserva importación manual. Mensajes informativos del núcleo no se interpretan. Las credenciales individuales reenviadas son admisibles por su firma.
- Los lotes `sync` requieren sincronización comunitaria habilitada, chat propio, mensaje no reenviado y `profile` igual a la huella local. Estas comprobaciones delimitan el transporte, **no prueban autenticidad**: cada elemento se verifica con una autoridad localmente aceptada o una solicitud de migración preparada localmente.
- Concesiones, cambios de rol y retiradas se aplican automáticamente solo de autoridades ya aceptadas. La recepción no confía en remitente, nombre, cuenta SELF ni metadatos del sobre para autorizar un cambio de confianza.
- Un cliente sin soporte ve texto ordinario. No existe difusión global: al emitir se ofrece enviar al contacto mostrado; terceros deben recibir su copia. Poner en cola no acredita entrega.

### Sincronización entre dispositivos ya vinculados

Se reutiliza **sin cambios** el flujo existente de Añadir segundo dispositivo por QR. No se introduce un protocolo comunitario paralelo de vinculación de cuentas. El modo multidispositivo del chat debe estar activo.

La sincronización comunitaria está apagada inicialmente y requiere activación explícita en cada dispositivo. Al activarla, publicar estado significa enviar las últimas credenciales almacenadas (incluidas emisiones propias, retiradas y estado histórico) y relevos a **Mensajes guardados**. No se sincronizan decisiones de confianza/rechazo, claves privadas, permisos ni el contador de emisión de una misma clave. Cada destino necesita su aceptación inicial. La retirada local de confianza no ordena retirar confianza en otros dispositivos.

El núcleo fijado en este repositorio selecciona `Encryption::Asymmetric` para self-talk en `src/mimefactory.rs` y usa las claves de chat existentes para el envío; no se añade cifrado propio ni se infiere cifrado a partir de `fromId=SELF`. La verificación comunitaria es independiente del transporte. Compartir a través de otra aplicación no garantiza cifrado en el canal elegido.

Se publica una instantánea tras cambios de estado y revisiones, evitando reenviar una instantánea idéntica durante el mismo proceso. El arranque puede volver a publicarla; la importación es idempotente. No hay acuse de aplicación remoto ni publicación periódica sin cambios. El núcleo gestiona su cola de envío; ante un fallo de puesta en cola se hacen reintentos limitados durante el proceso y en revisiones/eventos posteriores. Desactivar no retira mensajes ya puestos en cola ni copias compartidas.

### Bandeja persistente de envío al destinatario

Existe un consentimiento local independiente, apagado inicialmente, para enviar automáticamente cada nueva emisión explícita al contacto mostrado. No renueva ni emite sin confirmación, no envía credenciales antiguas retroactivamente ni difunde a terceros. El registro de la emisión y la entrada de bandeja se guardan en un mismo commit después de reservar secuencia. Se conserva solo la última versión por sujeto; el registro de una emisión anterior no desplaza a la nueva.

Antes de despachar se vuelve a comprobar opción activa, emisor no retirado, token/ID de destino aún actuales, identidad del perfil y huella del contacto. Emisión, cancelación, relevo y encolado se serializan con el bloqueo del almacén. Se elimina la entrada después de poner el texto en la cola nativa, no al recibir un acuse remoto. Fallos previos mantienen el token para reintento. Una interrupción entre encolado y commit puede duplicar texto: no se promete exactamente una entrega y la recepción mantiene idempotencia.

Reintentos locales limitados: 5s, 30s, 120s, 300s y 900s, más debounce de dos segundos; no mantienen vivo Android ni constituyen renovación automática. Un nuevo arranque retoma la bandeja persistida; la revisión explícita reinicia el presupuesto. Una vez en cola nativa, las entregas de red dependen del núcleo. Desactivar y autorizar un relevo cancelan entradas comunitarias no enviadas, pero no mensajes ya encolados. El sucesor empieza con este envío apagado. La opción, bandeja e IDs locales no se sincronizan.

Detalles de compatibilidad con la aplicación instalada y verificaciones de APK: [guía de compatibilidad](community-apk-compatibility.md).

## 7. Cuenta emisora, almacenamiento y relevo autorizado

El usuario selecciona un perfil dedicado bajo su control. Una clave independiente no exportable de Android Keystore queda ligada a esa huella; la clave pública se comprueba antes de firmar. No se obtiene control de cuentas ajenas. Una comunidad emisora por perfil; no hay emisión concurrente ni renombrado.

Preferencias comunitarias separadas del núcleo, por huella observadora, con persistencia síncrona de cambios. Se reserva secuencia antes de emitir. Un bloqueo común serializa reserva/firma/registro y autorización del relevo para que una emisión local no atraviese el cierre de autoridad. El worker UI comprueba perfil y contacto antes de operaciones; las confirmaciones emisoras usan el bloqueo del dispositivo disponible (si no hay bloqueo configurado, no añade autenticación adicional).

`allowBackup=false`: exportar el chat no incluye preferencias comunitarias ni claves del Keystore. Una clave huérfana de configuración no se adopta reiniciando su secuencia. La última emisión por sujeto se conserva; no existe un historial completo de auditoría.

### Solicitud del destino

El destino debe ser una copia vinculada del mismo perfil dedicado, sin otro emisor configurado. Importa la tarjeta pública actual y crea/reutiliza una clave de sucesor no exportable. Firma un JWS RS256 con `typ=community-badge-migration-request+jwt` y payload exacto:

| Campo | Valor |
|---|---|
| `v` | Entero 1 |
| `iss` | ID de la clave sucesora |
| `from` | ID de la autoridad anterior |
| `authority` | String con la tarjeta JSON del sucesor |
| `nonce` | UUID aleatorio del sistema, representación hexadecimal con guiones, 36 caracteres |
| `iat` | Segundos Unix de creación |
| `exp` | `iat + 86400` |

La firma prueba posesión de la clave sucesora, **no concede autoridad por sí sola**. Se exige clave distinta y mismo nombre/perfil que el predecesor. Se guarda la solicitud exacta para enlazar la futura respuesta. Una solicitud vigente se recupera sin reemplazarla; una caducada se puede renovar explícitamente antes de la aprobación. No debe renovarse después de aprobar otra anterior.

### Autorización del dispositivo antiguo

El usuario compara directamente el ID sucesor completo mostrado en ambos dispositivos y confirma en el antiguo. Este exige solicitud vigente (`iat <= ahora < exp`) y firma JWS RS256, `typ=community-badge-rotation+jwt`, con campos exactos:

| Campo | Valor |
|---|---|
| `v` | Entero 1 |
| `iss` | ID del predecesor |
| `request` | Solicitud JWS íntegra del destino |
| `cutoff` | Última secuencia reservada localmente (0 a 9.007.199.254.740.991) |
| `iat` | Momento de autorización dentro de la vigencia de la solicitud |

El antiguo persiste el estado terminal y la autorización **antes** de liberar el texto firmado. La aplicación deja de emitir con esa autoridad y conserva el relevo para volver a compartirlo; no elimina la clave anterior. La misma solicitud recupera la misma autorización; otra diferente no recibe una segunda autorización.

Las firmas de solicitud y relevo usan las mismas reglas estrictas RS256/base64url/UTF-8 del protocolo, con tipos separados, cabecera de 256 bytes y firma de hasta 512 bytes. Payload de solicitud máximo 4.096 bytes, de relevo máximo 8.192 bytes; límite interno JWS 32.768 caracteres y límite de transporte de relevo 16.384. La verificación del relevo comprueba ambas firmas, campos, identidad, vigencia en el momento autorizado y adelanto de reloj máximo 300 segundos. Una autorización histórica sigue verificándose después de caducar la solicitud.

### Aplicación y consentimiento

- Solo se admite un relevo de una autoridad ya aceptada localmente, una aprobación local o el que responde exactamente a la solicitud preparada en ese dispositivo. Preparar como emisor no acepta ninguna comunidad como observador.
- Se guarda el relevo terminal. Repetirlo es idempotente; un relevo diferente del mismo predecesor se rechaza. No se permiten sucesores ya retirados ni metadatos de identidad contradictorios.
- El sucesor hereda la aceptación del predecesor, tal como advierte el consentimiento inicial. **Nunca se sobreescribe un rechazo previo del sucesor ni se restaura confianza al repetir un relevo.** Una autoridad rechazada localmente no puede introducir otra a través de mensajes nuevos.
- Todas las acreditaciones del predecesor dejan de mostrarse al aplicar el relevo; nuevas credenciales suyas se rechazan aunque sus secuencias sean mayores. `cutoff` es un dato de auditoría, **no permite conservar ni aceptar concesiones antiguas**. No hay conversión automática de credenciales.
- Solo el dispositivo que conserva la solicitud preparada y la clave correspondiente activa al sucesor como emisor. Su contador empieza en 0; la primera emisión reserva 1 porque el ID de clave es nuevo. Recibir un relevo no instala claves ni habilita otro dispositivo para emitir.
- Los observadores sin conexión siguen con el estado anterior hasta recibir el relevo. El emisor debe distribuirlo y volver a emitir las acreditaciones desde el destino. No hay registro público, resolución de bifurcaciones global ni revocación instantánea.

### Recuperación y límites

El traslado requiere acceso a la clave antigua y al destino preparado. **No hay recuperación de una clave perdida ni aprobación si falta el dispositivo antiguo.** Perder el destino ya autorizado también exige identidad nueva y aceptación renovada. No se extrae material privado ni se pretende restaurarlo desde el chat.

Perder/restaurar preferencias puede hacer perder secuencias recibidas, decisiones de confianza y relevos. El observador debe obtener las actualizaciones actuales por canales de confianza; no se garantiza frescura global tras reinstalar. Tampoco se protege contra manipulación de preferencias por el propietario del dispositivo, copias de máquinas virtuales del sistema, una clave emisora comprometida ni clientes modificados. El bloqueo local de emisión no destruye matemáticamente la capacidad de firmar de una clave antigua: los receptores que recibieron el relevo rechazan esa identidad.

## 8. Presentación Android

Dos entradas:

1. Ajustes → **Insignias de comunidad**: sujeto propio, autoridades aceptadas y configuración del emisor.
2. Perfil de un contacto → menú → **Insignias de comunidad**: sujeto de ese contacto; permite al emisor crear su credencial y al observador importarla/consultarla.

La pantalla separada muestra nombre autodeclarado de comunidad, identificador público, estado activo/inactivo/retirado, rol y fecha de caducidad. No añade el check oficial ni una insignia de apoyo al avatar o al nombre del chat.

La función requiere Android 8/API 26 o posterior; en dispositivos anteriores se explica el requisito sin alterar las funciones de insignias originales. Textos disponibles en inglés y español, con fallback de recursos para otros idiomas.

## 9. Solicitud de integración a otros clientes

Una propuesta de adopción debe adjuntar este documento, los vectores públicos, la política de consentimiento y una matriz de pruebas que incluya:

- Tarjeta e identificador de clave compatibles.
- Lectura de JWS emitidos por una implementación independiente.
- Concesión, cambio de rol, caducidad y retirada.
- Orden de entrega diferente, reimportación y persistencia de secuencias.
- Aislamiento entre observadores y sujetos.
- Revocación local de confianza sin pérdida del orden histórico.
- Distinción visual respecto a verificación oficial.
- Ausencia de aceptación inicial automática, respeto al rechazo local y consentimiento para difusión/sincronización.
- Comportamiento documentado sin conexión y tras pérdida de estado.

Preguntas pendientes para adopción: identificador de formato definitivo, política común de roles, revisión independiente del relevo y sincronización, límites de carga del historial y proceso de mantenimiento del formato. Esta entrega no contacta a mantenedores ni publica una solicitud de integración.

## 10. Implementación y validación

Código principal:

- `community/CommunityBadgeProtocol.java`: formato, integración JCA y reglas de estado, sin dependencias Android.
- `community/CommunityMigration.java`, `community/CommunityTransport.java`: solicitudes, relevos y lotes de mensajes.
- `community/CommunityBadgeDelivery.java`: recepción multiaccount, reproducción de historial y publicación opcional.
- `community/CommunityIssuerKeys.java`: claves de dispositivo y vinculación local al perfil emisor.
- `community/CommunityBadgeStore.java`: consentimiento y estado persistido por observador.
- `CommunityBadgesActivity.java`: configuración, comparación de identidad, importación, emisión y consulta.

Pruebas:

- 35 pruebas JUnit puras: 19 protocolo, 9 relevo, 5 transporte y 2 política de reintentos. Relojes fijos; vectores públicos de credencial Python y relevo Java, sin claves privadas conservadas.
- 24 pruebas de almacén/consentimiento/lotes/bandeja, 2 de Android Keystore y 1 de migración entre almacenes aislados con Keystore real, escritas como instrumentación API 26+.
- Una prueba instrumentada de red adicional, opt-in, prepara dos perfiles reales desechables y comprueba recepción automática; no ejecutada en este entorno. Véase el [runbook de QA](community-qa-runbook.md).
- Verificador Node independiente de las firmas de credenciales y del relevo Java en `scripts/check-community-badge-vectors.mjs`. No sustituye al validador completo ni decide confianza.

```sh
./gradlew testFossDebugUnitTest --tests 'org.thoughtcrime.securesms.community.*'
./gradlew connectedFossDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.package=org.thoughtcrime.securesms.community
node scripts/check-community-badge-vectors.mjs
```

En este sandbox: 35 pruebas puras JVM mediante ECJ/JUnit y 24 pruebas del almacén mediante un adaptador temporal en memoria para Context/SharedPreferences. Esto último comprueba lógica Java, **no persistencia Android real ni instrumentación**. Verificación Node satisfactoria de vectores Python, una credencial Java y solicitud/relevo Java. Store/Keystore compilados contra firmas Android API28; Activity/Delivery compiladas con firmas Android y stubs de dependencias de aplicación/AndroidX. Además pasan 12 pruebas Python del preflight de APK con datos y respuestas de herramientas simulados, sin verificar APKs reales. No se ejecutó instrumentación, build completo ni transporte entre dispositivos; no se generó APK. El wrapper Gradle no pudo descargar su distribución por un error SSL; faltan herramientas Android completas.

### Matriz de aceptación pendiente en dispositivos

1. Build Foss completo y ejecución de toda la instrumentación; revisar formularios y consentimiento en español/inglés.
2. Vincular dos dispositivos por el QR existente; comprobar mensajes propios cifrados y modo multidispositivo. Activar sincronización en ambos y confirmar credenciales en Mensajes guardados, sin claves privadas ni listas de confianza.
3. Aceptar una comunidad solo en A: B no muestra sus acreditaciones hasta aceptarla allí y revisar historial. Cambiar de cuenta y reiniciar; comprobar aislamiento.
4. Concesión → renovación → retirada con mensajes repetidos, retrasados e invertidos. Cerrar/reabrir aplicación y reiniciar Android; una concesión anterior no sustituye una retirada.
5. Desactivar sincronización en B: no importa lotes sync ni publica; las actualizaciones individuales siguen funcionando. Ninguna copia ya compartida se elimina.
6. Preparar solicitud en destino, comparar ID en ambos y aprobar en antiguo. Antiguo deja de emitir, incluso tras reiniciar; destino solo se activa al recibir el relevo exacto. Otro dispositivo que solo reciba el texto no puede emitir.
7. Distribuir relevo a observadores: ocultar credenciales antiguas, rechazar mensajes posteriores del predecesor y aceptar nuevas del sucesor. Repetir relevo tras rechazo local del sucesor no restaura confianza. Ensayar dos relevos sucesivos, con historial y lotes invertidos.
8. Destino sin clave, solicitud caducada, respuesta a solicitud reemplazada, aprobación de otro perfil, emisor perdido y pérdida de preferencias: fallar sin extraer claves, reiniciar contadores de la misma identidad ni aceptar nuevas comunidades implícitamente.
9. Clientes sin soporte muestran texto ordinario, sin check oficial; desconexión mantiene el último estado hasta entrega. Confirmar consumo/carga con historiales largos antes de despliegue.

Prototipo no listo para producción: se requiere revisión independiente y validación real del núcleo/transporte Android antes de publicarlo.
