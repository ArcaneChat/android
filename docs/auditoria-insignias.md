# Auditoría del sistema de insignias de usuarios

Fecha: 24 de diciembre de 2026 (UTC).

> Seguimiento: este informe describe el commit original indicado en el alcance. El prototipo comunitario añadido después es independiente de esas insignias; se documenta en [la propuesta de interoperabilidad](community-badges-interoperability.md). Sus cambios no corrigen por sí solos los hallazgos del sistema original.

## 1. Alcance, método y límites

- Repositorio Android: `arcane15248-lang/android`, commit `326f76aaccffb62d743a209fe0c2cea2c250c440`.
- Rama examinada: `arena/062229d2-android`.
- Núcleo: submódulo `jni/deltachat-core-rust`, commit **`e31d5984bc77249306c6ce1ff6b67812b3958223`**. Se inicializó el submódulo para examinar exactamente la dependencia fijada, no una versión arbitraria de Internet.
- Inventario inicial del repositorio principal: 1.436 entradas versionadas, 474 archivos Java con 78.725 líneas y 492 XML con 62.227 líneas. Estos recuentos no incluyen los archivos internos del submódulo.
- Se realizó un inventario transversal y una lectura detallada de la lógica de insignias y sus puntos de integración: Android, RPC, JNI, Rust, almacenamiento, transporte, eventos, recursos y pruebas.
- **No sería correcto afirmar que se ha auditado línea por línea todo el repositorio.** El desglose por líneas de este informe cubre el subsistema de insignias; otros módulos se revisaron en la medida necesaria para seguir sus dependencias.
- Auditoría estática y comprobaciones estructurales mediante Python. No se ejecutó la aplicación ni una prueba integral entre dispositivos. Las reproducciones descritas son casos propuestos, no ejecuciones realizadas.
- La revisión de firmas se limita a describir la integración con las bibliotecas existentes y la separación de responsabilidades. No constituye una certificación criptográfica.
- No se modificó código de producción, no se hizo commit y no se abrió ninguna PR.

### Convenciones de rutas

Para evitar repetir rutas extensas:

- **UI/** = `src/main/java/org/thoughtcrime/securesms/`
- **RPC/** = `src/main/java/chat/delta/rpc/`
- **JAVA/** = `src/main/java/com/b44t/messenger/`
- **RES/** = `src/main/res/`
- **CORE/** = `jni/deltachat-core-rust/`

Las líneas citadas corresponden a los commits anteriores.

## 2. Conclusión ejecutiva

El sistema no consiste solamente en dibujar un icono. Existe un flujo completo de credencial de apoyo emitida por una cuenta oficial, entregada al destinatario, guardada en su perfil y difundida a otros contactos mediante mensajes.

La separación principal está bien definida: el núcleo procesa la credencial y Android selecciona y dibuja su variante. No encontré una integración automática entre pagos y concesión de insignias en el flujo examinado: la entrada localizada es una acción manual del perfil, disponible para la cuenta emisora.

Los problemas más relevantes son de **privacidad del estado ya difundido, bloqueo de interfaz, actualización temporal y cobertura de pruebas**. También hay una prueba con fecha de fallo próxima: **2027-01-15 08:00:00 UTC**.

| ID | Prioridad | Hallazgo | Grado de evidencia |
|---|---|---|---|
| H1 | Alta | «Ocultarla a los demás» no retira la copia ya guardada en otros clientes | Comportamiento deducido de las rutas completas de envío y recepción |
| H2 | Alta | RPC bloqueante en callbacks del hilo principal durante consulta, emisión y configuración | Llamadas y espera síncrona confirmadas; latencia/ANR sin medir |
| H3 | Media | La caducidad no tiene invalidación visual programada | Comprobación de fecha solo al calcular/renderizar; sin ejecución en dispositivo |
| H4 | Media | El editor de perfil conserva estado de insignia sin refrescarlo por eventos | Inicialización y ausencia de observación confirmadas en la clase |
| H5 | Media | Un mensaje legítimo antiguo que llegue tarde puede sustituir una renovación | Escritura sin comparación de versión/fecha de actualización |
| H6 | Media | Prueba del núcleo dependiente de una fecha absoluta próxima | Timestamp y dependencia del reloj confirmados |
| H7 | Media | Falta cobertura específica Android y de integración de este flujo | Inventario y búsquedas en las pruebas disponibles |
| H8 | Media | Formulario cierra ante entrada inválida y equipara encolado con envío | Callback estándar y secuencia de llamadas confirmados |
| H9 | Baja | Textos de administración sin traducir, RTL físico y accesibilidad incompleta | Recursos y métodos de dibujo examinados |
| H10 | Baja | Contrato de variantes distinto entre UI y núcleo, y emisor duplicado | Comparación estructural de fuentes |

Las prioridades expresan impacto de producto y mantenimiento. No equivalen a una afirmación de explotación ni a un fallo de los algoritmos criptográficos.

## 3. Qué significa cada tipo de insignia

### 3.1. Insignias de apoyo

Hay ocho variantes, no ocho permisos distintos:

| Identificador | Recurso | Apariencia principal |
|---|---|---|
| `bronze` | `drawable/badge_bronze.xml` | Bronce, `#CD7F32` |
| `silver` | `drawable/badge_silver.xml` | Plata, `#AEB7C2` |
| `gold` | `drawable/badge_gold.xml` | Dorado, `#E3B323` |
| `purple` | `drawable/badge_purple.xml` | Morado, `#8E44AD` |
| `rainbow` | `drawable/badge_rainbow.xml` | Bandas arcoíris |
| `black` | `drawable/badge_black.xml` | Negro, `#09090B` |
| `green` | `drawable/badge_green.xml` | Verde, `#2E8B57` |
| `transgender` | `drawable/badge_transgender.xml` | Bandas azul, rosa y blanco |

Todos los vectores tienen tamaño intrínseco 38 × 44 dp. El selector enumera `transgender` antes de `black` y `green`, mientras que el enum Java usa otro orden; **no es un fallo actual**, porque la selección usa nombres, no ordinales.

No se encontraron privilegios adicionales concedidos por el color en el código de insignias. No debe inferirse el género, la identidad o una aportación económica concreta de una persona a partir de una variante.

### 3.2. Marca de cuenta oficial

**Matiz importante de esta versión:** `DcContact.isVerified()` llega a `CORE/deltachat-ffi/src/lib.rs:3875-3891`, donde se compara la huella del contacto con la del emisor oficial. En este checkout, esa llamada no significa genéricamente «cualquier amigo verificado mediante QR».

Además, Android trata los chats de mensajes guardados y del dispositivo como oficiales para mostrar `ic_verified`: `UI/ConversationTitleView.java:118-123` y `UI/ConversationListItem.java:161-174`.

En las superficies de nombres que admiten ambos iconos, la marca oficial tiene prioridad sobre la insignia de apoyo. La insignia del avatar puede seguir apareciendo independientemente.

### 3.3. Indicadores distintos que también contienen “badge”

No forman parte de la credencial de apoyo:

- Contadores de mensajes sin leer, solicitudes y archivados.
- Puntos de conectividad del perfil.
- Badges de notificaciones Android y del icono de la aplicación.
- Etiqueta `team_badge`: depende de `team_profile`; véanse `JAVA/DcContext.java:346-348` y `UI/preferences/widgets/ProfilePreference.java:93-94`.

`AvatarView` reutiliza la misma `ImageView` para distintas superposiciones; por eso hay llamadas que desactivan el pintado de apoyo para preservar el punto de conectividad.

## 4. Modelo de datos y recorrido completo

### 4.1. Datos

El payload incluye:

- `id`: huella del destinatario, no su nombre ni el ID numérico local de Android.
- `tier`: identificador de variante.
- `expires_at`: segundos Unix de caducidad.

El sobre de transporte contiene dos cadenas: `payload` y `signature`. **`payload` es una cadena JSON, no un objeto JSON anidado**. Android vuelve a interpretar esa cadena al pintar.

Almacenamiento: `Param::ProfileBadge`, representado por `!`, dentro de `contacts.param`. No hay una tabla de niveles, puntos o compras en este diseño.

Fuentes: `CORE/src/badge.rs:36-42,61-98,214-222`; `CORE/src/param.rs:229-230`; `CORE/src/contact.rs:699-739,1444-1453`.

### 4.2. Emisión

1. El perfil de contacto crea el menú `give_badge`, oculto por defecto.
2. La UI comprueba la cuenta emisora y que el destinatario tenga huella.
3. El diálogo precarga una credencial vigente si existe. De lo contrario usa `bronze` y 365 días.
4. La duración permitida en Android es **1–36.500 días**.
5. Se calcula la fecha desde el momento de confirmar; no se suman automáticamente días a la caducidad existente.
6. `Rpc.sendBadge(accountId, contactId, payload)` invoca `send_badge` en el núcleo.
7. El núcleo comprueba el destinatario, procesa la credencial mediante la biblioteca existente y crea un mensaje `BadgeGrant`, oculto y con `GuaranteeE2ee`.
8. Después de `chat::send_msg`, guarda también la insignia en el contacto local del emisor. Por diseño, el emisor no necesita esperar a que el destinatario vuelva a anunciarla.

Fuentes: `UI/ProfileActivity.java:103-111,246-248`; `UI/components/SupporterBadgeUtil.java:110-132,162-267`; `RPC/Rpc.java:1686-1690`; `CORE/deltachat-jsonrpc/src/api.rs:2420-2430`; `CORE/src/badge.rs:150-175`.

La comprobación del menú **no es la única comprobación de autorización**: el núcleo también exige la identidad del emisor en `CORE/src/badge.rs:101-126`. No debe diagnosticarse la mera existencia de un menú oculto como ausencia de control en el núcleo.

### 4.3. Recepción de la concesión

- El parser reconoce `badge-grant`.
- La recepción obtiene la identidad firmante del mensaje y pasa la primera parte al manejador de concesiones.
- El núcleo procesa el sobre, comprueba que corresponde al perfil receptor y lo guarda en el contacto `SELF`.
- La persistencia emite `ContactsChanged`.
- El tratamiento de mensajes mantiene oculta esta clase de mensaje.

Fuentes: `CORE/src/mimeparser.rs:725-726`; `CORE/src/receive_imf.rs:730-748,1841-1845`; `CORE/src/badge.rs:178-194,214-222`.

### 4.4. Difusión a otros contactos

- `advertise_badge` vale **1 por defecto**.
- La preferencia es por cuenta, acepta `0`/`1` y está incluida en la sincronización de configuración entre dispositivos, cuando esa sincronización está habilitada.
- `self_badge()` no devuelve credencial si la difusión está apagada o la credencial no resulta válida en ese momento.
- El renderizador la añade como cabecera `Chat-User-Badge`, codificada en base64 URL-safe sin padding, en mensajes elegibles para datos de perfil.
- En el flujo cifrado, esa cabecera permanece dentro del contenido protegido; no está en la lista de cabeceras copiadas al exterior.
- El cliente receptor procesa la cabecera y actualiza el contacto del remitente.

Fuentes: `CORE/src/config.rs:168-170,494-498,652-666,763-784`; `CORE/src/badge.rs:198-244`; `CORE/src/mimefactory.rs:337-374,935-955,2004-2016`; `CORE/src/receive_imf.rs:751-756`.

**Límite:** la inclusión de la insignia en `mimefactory.rs:2006` comprueba la elegibilidad de datos de perfil, no `is_encrypted`. Existen rutas `ForcePlaintext` en ese renderizador (`:549-552,774-775`). Antes de prometer que jamás se difunde fuera de un mensaje cifrado, habría que verificar la alcanzabilidad de esas rutas con un perfil que tenga insignia. No se ha reproducido una salida en claro y no se afirma que ocurra en el flujo normal.

### 4.5. Lectura por Android

Dos vías acceden al mismo dato persistido:

- **JNI:** `DcContact.getProfileBadge()` → `jni/dc_wrapper.c` → FFI Rust → `Contact::get_profile_badge()`.
- **RPC:** `getContact(...).badge`, utilizado para precargar el formulario.

El getter de contacto devuelve el dato guardado; no es una consulta que elimine automáticamente credenciales caducadas. Android comprueba `expires_at` al calcular la insignia visible.

Fuentes: `JAVA/DcContact.java:65`; `jni/dc_wrapper.c:1768-1773`; `CORE/deltachat-ffi/src/lib.rs:3971-3983`; `CORE/src/contact.rs:1634-1637`; `CORE/deltachat-jsonrpc/src/api/types/contact.rs:42-43,72`; `RPC/types/Contact.java:5-6`.

## 5. Dónde se muestra

| Superficie | Comportamiento | Referencias |
|---|---|---|
| Lista de chats y búsqueda | Avatar y nombre; el icono oficial tiene prioridad en el nombre | `UI/ConversationListItem.java:159-174,177-229,364-378` |
| Cabecera de conversación | Avatar y nombre en chats apropiados; excluye apoyo en nombre de grupos y chats especiales | `UI/ConversationTitleView.java:96-106` |
| Selección de contactos/miembros | Avatar y nombre; marca oficial prioritaria en nombre | `UI/contacts/ContactSelectionListItem.java:81-88` |
| Mensajes con remitente visible | Avatar; insignia junto al nombre cuando no es reenviado ni oficial | `UI/ConversationItem.java:813-822,943-978` |
| Perfil de contacto | Insignia de apoyo en avatar; nombre reservado a marca oficial; diálogo al tocar insignia | `UI/ProfileAvatarItem.java:87-99,113-115`; `UI/ProfileAdapter.java:213-229`; `UI/ProfileActivity.java:322-329` |
| Preferencia de perfil propio | Avatar y nombre respetan la difusión local | `UI/preferences/widgets/ProfilePreference.java:65-94` |
| Editor del perfil propio | Muestra insignia disponible y switch; el avatar respeta el switch | `UI/CreateProfileActivity.java:256-303` |
| Selector de cuentas | Nombre con el contexto de cada cuenta; avatar reservado a conectividad | `UI/accounts/AccountSelectionListItem.java:88-109` |
| Título principal | Insignia propia junto al nombre; se limpia al entrar en modo compartir | `UI/ConversationListActivity.java:333-356` |

No todo el perfil lleva la insignia junto al nombre: en `ProfileAvatarItem` se muestra en el avatar. Esto es una diferencia de diseño respecto a la lista de contactos, no una prueba de pérdida de datos.

## 6. Hallazgos detallados

### H1 — Alta: ocultar no retira la insignia ya difundida

**Evidencia:** apagar `advertise_badge` hace que `self_badge()` devuelva `None` (`CORE/src/badge.rs:226-239`). El renderizador omite la cabecera (`CORE/src/mimefactory.rs:2006-2016`). El receptor solo cambia su copia cuando hay cabecera (`CORE/src/receive_imf.rs:751-756`), y `set_profile_badge()` solamente guarda sobres nuevos (`CORE/src/badge.rs:214-222`). No hay una señal de retirada en este recorrido.

**Resultado:** un contacto que ya guardó una insignia vigente puede seguir viéndola hasta que caduque o cambie su estado local. Tampoco se puede borrar lo que otra persona ya haya visto o exportado. El texto español «Desactívala para ocultarla a los demás» promete más que detener futuros anuncios. El emisor, además, guarda una copia local al concederla por diseño (`badge.rs:172-174`).

**Caso de aceptación propuesto:** A difunde a B; B ve la insignia; A desactiva el switch y envía otro mensaje; comprobar si B deja de mostrarla. Con la lógica actual, la ausencia de cabecera no borra el estado previo.

**Recomendación:** cambiar inmediatamente el texto a «Dejar de compartir mi insignia en mensajes futuros» y explicar la persistencia de copias previas. Si el requisito es retirarla de interfaces cooperativas, diseñar una actualización explícita de estado de perfil y probar su propagación; no prometer borrado remoto universal.

### H2 — Alta: trabajo bloqueante en el hilo de interfaz

**Evidencia:** `RPC/BaseRpcTransport.java:47-58` termina en `future.get()`. `canGiveBadge()` se llama al crear el menú (`UI/ProfileActivity.java:104-111`). La precarga y el envío se ejecutan directamente en el método del diálogo y en su callback (`UI/components/SupporterBadgeUtil.java:165-182,240-264`). El editor también consulta y cambia la preferencia desde su inicialización/listener (`UI/CreateProfileActivity.java:256-303`).

**Impacto:** esperas de base de datos, cola y operaciones del núcleo retienen el hilo principal. Es un riesgo de congelación/ANR; **no se midió ni se afirma un ANR observado**. Que exista un worker para recibir las respuestas RPC no convierte al llamador en asíncrono.

**Recomendación:** ejecutar consultas y emisión fuera del hilo principal con gestión del ciclo de vida; mostrar progreso, evitar confirmaciones repetidas y volver al hilo UI para actualizar vistas. Capturar una sola cuenta de origen para toda la operación.

### H3 — Media: caducidad evaluada al dibujar, no por invalidación temporal

**Evidencia:** `badgeForContact()` consulta el reloj en `UI/components/SupporterBadgeUtil.java:77`. `setBadge()` y `setNameBadge()` instalan una imagen/drawable sin programar su retirada (`UI/components/AvatarView.java:88-92`; `SupporterBadgeUtil.java:97-107`). No se localizó un evento específico de caducidad en este subsistema.

**Impacto:** una vista que no vuelva a enlazarse ni reciba otro refresco puede mantener una insignia después del instante de caducidad. Los mensajes futuros sí pueden dejar de anunciarla por la comprobación del núcleo. Al renderizar nuevamente, Android vuelve a comprobarla.

**Recomendación:** inyectar una fuente de tiempo comprobable y refrescar al reanudar y al siguiente vencimiento visible. Probar el segundo exacto del límite: `expires_at <= now` significa oculta.

### H4 — Media: editor de perfil con estado inicial retenido

**Evidencia:** `refreshOwnBadgeLabel()` se invoca desde `initializeBadgeAdvertisement()` (`UI/CreateProfileActivity.java:256-277`), a su vez llamado en `onCreate` (`:100`). La clase no observa `ContactsChanged` ni vuelve a cargar la insignia por un `onResume`. El campo `ownBadge` se reutiliza al cambiar el switch (`:296`).

**Impacto:** si llega una concesión, una renovación o una actualización sincronizada mientras el editor permanece abierto, el formulario puede seguir con el estado anterior. Si se abrió sin insignia, la fila queda oculta. Si caduca con el editor abierto, alternar el switch puede reutilizar el enum antiguo.

**Distinción:** el perfil de consulta sí se actualiza: `UI/ProfileFragment.java:106-122` observa contactos y llama a `update()`. El `handleEvent()` vacío de `ProfileActivity` no demuestra que ese perfil esté roto.

**Recomendación:** observar el estado de la cuenta, recargar al reanudar y recalcular vigencia al cambiar el switch. Coordinar el listener para que actualizar su valor desde el modelo no vuelva a persistirlo accidentalmente.

### H5 — Media: renovación sin regla de ordenación de actualizaciones

**Evidencia:** `CORE/src/badge.rs:214-222` compara igualdad literal del sobre y, si difiere, lo guarda. No compara una versión de actualización. En contraste, avatar y estado tienen control de timestamp en `CORE/src/receive_imf.rs:758-775`.

**Impacto funcional:** con entrega fuera de orden de mensajes legítimos, una credencial anterior todavía vigente puede sustituir a una renovación ya recibida. No hace falta que las variantes tengan un orden jerárquico para que se produzca la inconsistencia.

**Caso de aceptación propuesto:** retrasar en una prueba de integración un mensaje de perfil con la concesión inicial; procesar antes la renovación; entregar luego el mensaje retrasado y comprobar el estado final.

**Recomendación:** definir explícitamente qué actualización prevalece y cubrirlo mediante pruebas de orden de entrega. No usar solamente «mayor fecha de caducidad» como definición de más reciente: un cambio legítimo puede acortar la duración.

### H6 — Media y próxima en el tiempo: prueba con vencimiento fijo

**Evidencia:** `CORE/src/badge.rs:257-262` usa `expires_at: 1800000000` y espera que `payload_subject()` tenga éxito. Esa función consulta el reloj real y exige `expires_at > now` (`:80-88`).

**Consecuencia determinista:** a partir de **2027-01-15 08:00:00 UTC**, la prueba `validates_minimal_payload_schema_and_subject` fallará aun sin cambios en el producto. En la fecha de esta auditoría el vencimiento todavía es futuro.

**Recomendación:** separar el tiempo como dependencia de la validación para las pruebas, con un instante fijo controlado. Sustituirlo por otro número futuro solo aplaza el problema.

### H7 — Media: cobertura insuficiente para el recorrido real

No se encontraron pruebas específicas de apoyo entre los 15 archivos Java de `src/test` y `src/androidTest` (varios son utilidades, no clases de tests). El núcleo contiene dos pruebas locales en `CORE/src/badge.rs:246-264`:

1. Correspondencia entre clave pública embebida y huella configurada.
2. Esquema mínimo e identidad del payload, con la fecha fija anterior.

No se localizaron pruebas dedicadas de concesión completa, difusión y ocultación, renovación, sincronización de preferencia, UI reciclada o vencimiento visible. Esto describe la cobertura del código disponible, no cualquier sistema de pruebas externo que pueda existir.

**Recomendación:** priorizar la matriz de la sección 9 antes de ampliar el catálogo o cambiar el contrato.

### H8 — Media: experiencia de errores y confirmación de envío

**Evidencia:** el formulario usa `AlertDialog.Builder.setPositiveButton()` (`UI/components/SupporterBadgeUtil.java:234-267`). Los errores se gestionan dentro del callback con Toast. El listener estándar cierra el diálogo aunque el callback salga con `return`. El mensaje de éxito se muestra inmediatamente después del retorno de `sendBadge()` (`:260-261`). El núcleo ya guarda la insignia local del emisor tras `send_msg` (`CORE/src/badge.rs:171-174`).

**Impacto:** introducir 0, un campo vacío o un número excesivo pierde el formulario en vez de permitir corregirlo. «Badge grant sent» no acredita recepción y aplicación en el dispositivo remoto. Si falla la persistencia local posterior al encolado, la llamada puede informar error aunque el mensaje ya se haya creado para envío.

**Recomendación:** validación inline sin cerrar el diálogo; errores específicos para duración y destinatario; estado de progreso; distinguir «concesión preparada/encolada», «enviada» y «recibida» según los eventos realmente disponibles. Definir el resultado de éxito parcial antes de añadir reintentos automáticos.

### H9 — Baja: traducción, RTL y accesibilidad

- El menú `RES/menu/profile_common.xml:8` contiene `Give badge` literal.
- El formulario y sus mensajes usan literales en inglés: `SupporterBadgeUtil.java:34,201,206,218,235,261`.
- Los identificadores técnicos del selector se muestran directamente, en vez de etiquetas traducidas separadas.
- `setNameBadge()` usa drawables físicos izquierdo/derecho (`:106-107`), y las filas usan `leftMargin` (`:157,225`), no APIs relativas start/end.
- `RES/layout/avatar_view.xml:19-31` deja la descripción de la insignia a `@null`, incluso donde la imagen recibe un listener para abrir información. El emblema del editor también es `@null` (`RES/layout/profile_create_activity.xml:88-93`).

**Impacto:** administración no localizada; colocación que no sigue necesariamente la dirección de lectura; insignia interactiva sin nombre accesible propio. La magnitud visual y de TalkBack requiere prueba en dispositivo.

**Recomendación:** recursos de texto, etiquetas separadas de IDs, drawables y márgenes relativos, descripción localizada de variante para iconos informativos y un área táctil adecuada. No imponer un contentDescription global que haga perder la información ya anunciada del contacto.

### H10 — Baja: contrato de variantes y mantenimiento duplicado

- Android admite ocho nombres reconocidos, ignorando mayúsculas/minúsculas pero sin recortar espacios (`SupporterBadgeUtil.java:58-64`).
- El esquema Rust exige un `tier` string no vacío, no que pertenezca a los ocho (`CORE/src/badge.rs:75-79`). Una variante futura o un nombre accidental puede almacenarse pero ser invisible en este cliente Android.
- La identidad del emisor está duplicada en Java y Rust (`SupporterBadgeUtil.java:114`; `CORE/src/badge.rs:31`). Coinciden en el estado actual.
- La credencial no incorpora una versión explícita de esquema; el formulario tampoco ofrece retirada administrativa antes de caducidad. Son límites de evolución/producto, no evidencia por sí solos de un fallo de firma.

**Recomendación:** documentar IDs y compatibilidad con variantes desconocidas; centralizar el contrato o comprobarlo en CI. Planificar cambios del emisor y del esquema de forma coordinada, sin eliminar las comprobaciones del núcleo.

## 7. Desglose por líneas de los archivos centrales

Este apartado cubre todos los bloques funcionales de los dos archivos que concentran el sistema. Los imports y llaves de cierre se agrupan: explicarlos individualmente no añade un hallazgo técnico.

### 7.1. `UI/components/SupporterBadgeUtil.java` (269 líneas)

| Líneas | Lectura y responsabilidad |
|---|---|
| 1–30 | Paquete y dependencias Android, RPC, JNI y JSON; la clase mezcla reglas de presentación y formulario de emisión. |
| 32–34 | Clase utilitaria, etiqueta de log y error genérico en inglés. |
| 36–55 | Enum de ocho variantes y vínculo a recursos; no concede capacidades adicionales. |
| 57–64 | Resolución por nombre case-insensitive; null/desconocido se convierte en ausencia de insignia; no hay trim. |
| 67 | Constructor privado. |
| 69–73 | Lectura defensiva de contacto y cadena persistida. |
| 74–78 | Dos parses JSON: sobre y payload string; filtro temporal y resolución de variante. No sustituye al procesamiento del núcleo. |
| 79–82 | JSON inválido: aviso en log y ausencia de icono, sin cerrar la app por JSONException. |
| 85–91 | Solo para SELF aplica además la preferencia local; para terceros usa la copia guardada. |
| 93–95 | Sobrecarga que toma el contexto de cuenta activo desde la vista. |
| 97–107 | Drawable del tamaño del texto, conservando proporción y otros lados; sustituye el lado derecho físico. |
| 110–119 | Consulta síncrona de cuenta emisora; al fallar la consulta no habilita la acción. |
| 121–132 | Consulta adicional de cuenta y huella del destinatario. El núcleo vuelve a validar al emitir. |
| 134–159 | Construcción de una fila con icono y texto, densidad/padding y margen físico izquierdo; no reutiliza convertView. |
| 162–164 | Defaults: bronze y 365 días. |
| 165–178 | Precarga de credencial vigente; duración restante redondeada al alza y limitada a 36.500 días. |
| 179–183 | Error de precarga no aborta: deja valores por defecto y escribe aviso. |
| 185–200 | Spinner mediante array de recursos y adapter; selección por nombre, no ordinal. |
| 201–207 | Etiquetas literales y entrada numérica de duración; validación real diferida al confirmar. |
| 209–232 | Construcción programática y medidas del formulario. |
| 234–240 | Diálogo con cancelar y confirmar estándar; comportamiento de cierre relevante para H8. |
| 241–246 | Recuperación de variante y parseo de int; duración obligatoria 1–36.500. |
| 248–254 | Reobtiene cuenta activa y huella del destinatario; sin huella, no envía. |
| 255–259 | Fecha en segundos y payload. `86400L` fuerza multiplicación long: **no hay desbordamiento int en ese cálculo actual**. |
| 260–264 | RPC bloqueante, Toast inmediato de éxito o error genérico; no conserva un estado explícito de emisión. |
| 265–269 | Cierre del callback, presentación del diálogo y cierre de la clase. |

### 7.2. `CORE/src/badge.rs` (264 líneas)

| Líneas | Lectura y responsabilidad |
|---|---|
| 1–29 | Propósito del módulo y dependencias de integración, tiempo, datos, mensajería y persistencia. |
| 31–34 | Identidad oficial y límites de 4.096 bytes para payload y 16.384 para sobre; clave pública embebida. |
| 36–42 | Esquema del sobre: dos strings. |
| 44–47 | Predicado de identidad oficial reutilizable por FFI. |
| 49–59 | Carga de la clave pública embebida y comprobación de correspondencia con la identidad fijada. |
| 61–74 | Límite de tamaño del payload, objeto JSON e ID string no vacío. |
| 75–79 | `tier` string no vacío; sin catálogo de variantes. |
| 80–89 | Caducidad entera no negativa y futura usando reloj real. |
| 92–99 | Identidad del payload debe corresponder al perfil esperado. |
| 101–126 | Integración de emisión con biblioteca existente y serialización del sobre. Control oficial también en el núcleo. |
| 129–146 | Procesamiento de sobre y validación mediante biblioteca existente antes de devolver su payload. |
| 148–158 | Entrada de emisión; rechaza contactos especiales y exige destinatario con huella. |
| 160–164 | Obtiene clave de cuenta y convierte el sobre a representación de transporte de una línea. |
| 166–171 | Crea chat, mensaje oculto y requisito de E2EE; delega envío a infraestructura normal. |
| 172–175 | Actualiza de inmediato el contacto local del emisor después de enviar/encolar. |
| 178–194 | Recepción de concesión y aplicación a SELF tras comprobar sus datos. |
| 197–211 | Recepción de credencial anunciada por un contacto y aplicación a ese contacto. |
| 214–222 | Persistencia: evita reescribir el mismo sobre; guarda uno distinto y emite evento. Sin regla de orden de renovación. |
| 225–239 | Consulta de insignia propia difundible: preferencia, existencia y validez actual. |
| 241–244 | Codificación base64 URL-safe sin padding para cabecera. |
| 246–255 | Primera prueba: correspondencia de identidad de clave embebida. |
| 257–264 | Segunda prueba: esquema e identidad con fecha absoluta de caducidad. |

### 7.3. Integraciones relevantes, por bloque

| Archivo | Líneas | Análisis |
|---|---|---|
| `UI/components/AvatarView.java` | 25–50 | Contenedor con imagen de avatar, imagen de superposición y estado enum de apoyo. |
| Mismo | 53–72 | Asigna apoyo automáticamente si está habilitado; ignora SELF-talk; al deshabilitar deja la superposición existente a propósito. |
| Mismo | 75–101 | Cambiar drawable borra apoyo; el listener solo delega si el enum de apoyo no es null. |
| Mismo | 103–111 | Código comentado de presencia; no es comportamiento activo. |
| Mismo | 113–153 | Conectividad y otros badges reutilizan la imagen; `hideBadge` solo cambia visibilidad. |
| Mismo | 155–158 | Limpia avatar y estado de apoyo. |
| `UI/accounts/AccountSelectionListItem.java` | 88–109 | Usa contexto de la cuenta para nombre; reserva superposición de avatar a conectividad mediante cuarto argumento false. |
| `UI/CreateProfileActivity.java` | 256–303 | Inicializa, oculta fila si no hay credencial vigente, lee/escribe preferencia y restaura switch tras fallo RPC. |
| Mismo | 307–345 | Nombre/estado/avatar se guardan con el botón de guardar; la preferencia de insignia ya se escribió al alternar. Esta diferencia de persistencia merece explicarse en UX. |
| `UI/ProfileActivity.java` | 103–111,159–176 | Visibilidad de concesión calculada al crear menú, no reevaluada en onPrepareOptionsMenu. Una actualización de elegibilidad con la pantalla abierta debe probarse. |
| Mismo | 246–248,322–329 | Entrada al diálogo de concesión e información genérica de apoyo; esta última no muestra variante, fecha ni estado de entrega. |
| `UI/ProfileFragment.java` | 106–145 | Observa cambios de contactos y reconstruye datos del perfil; evita atribuir al perfil general el problema específico del editor. |
| `UI/ProfileAdapter.java` | 213–229 | Enlaza acción sobre insignia y marca oficial al item del avatar. |
| `JAVA/DcContact.java` y `jni/dc_wrapper.c` | 65;1768–1773 | Puente de lectura; el JNI convierte la cadena y libera el buffer nativo temporal. |
| `RPC/BaseRpcTransport.java` | 47–65,68–101 | El receptor trabaja en otro hilo, pero el solicitante espera el future; fundamento de H2. |
| `CORE/deltachat-jsonrpc/src/api.rs` | 2420–2430 | Traduce cuenta/contacto/payload a llamada del núcleo y devuelve ID de mensaje. |
| `CORE/deltachat-jsonrpc/src/api/types/contact.rs` | 42–43,72 | Expone sobre completo como campo opcional de contacto, no como DTO de presentación con estado. |
| `CORE/deltachat-ffi/src/lib.rs` | 3875–3891,3971–3983 | Define semántica oficial de isVerified y expone cadena de credencial guardada. |
| `CORE/src/config.rs` | 168–170,494–498,652–666,763–784 | Default activo, validación booleana, sincronización y evento de contacto SELF al cambiar difusión. |
| `CORE/src/contact.rs` | 699–763,1444–1453,1634–1637 | Carga snapshot del contacto, persiste param y ofrece getter de credencial. |
| `CORE/src/receive_imf.rs` | 730–756,1841–1845 | Procesa concesión/perfil y mantiene ocultos los mensajes de concesión. |
| `CORE/src/mimefactory.rs` | 935–955,2004–2016 | Decide adjuntar datos de perfil y añade cabecera de insignia cuando hay credencial difundible. |
| `RES/layout/avatar_view.xml` | 19–45 | Superposición en esquina con inicio a 69% y parte superior a 69%; descripción accesible nula. |
| `RES/layout/profile_create_activity.xml` | 77–113 | Fila propia, emblema de 64dp y switch con texto localizado. |
| `RES/values/arrays.xml` | 4–13 | Catálogo del selector; mismos ocho IDs que el enum. |
| `RES/drawable/badge_*.xml` | Cada archivo de variante completo | Vectores con proporción común; colores y bandas distintos. `badge_divider.xml` no es una variante. |
| `RES/values*/strings_arcanechat.xml` | Cuatro recursos de insignia por directorio disponible | Verificación estructural en 47 directorios: claves presentes y placeholder de nombre conservado. No es una evaluación lingüística de todas las traducciones. |

**Nota de mantenimiento de AvatarView:** los métodos `setConnectivity()` y `setBadge(int,color)` no limpian el campo enum `badge`, y `hideBadge()` no lo elimina. Los usos actuales examinados separan las superficies, y no se ha demostrado un clic incorrecto en producción; conviene representar el tipo de superposición explícitamente y probar el reciclado antes de reutilizar esta vista en más sitios.

## 8. Aspectos correctos y falsos positivos evitados

1. El núcleo aplica comprobaciones propias de emisión; no depende solo de esconder el menú Android.
2. La identidad de la credencial está ligada a huella de perfil, no al nombre mostrado ni al ID local de contacto.
3. Android oculta variantes desconocidas o JSON no interpretable en vez de dibujar un recurso arbitrario.
4. El cálculo de duración usa `long`: 36.500 × 86.400 = 3.153.600.000 segundos, valor que excedería un int, pero el literal `86400L` evita ese desbordamiento concreto.
5. El puente JNI de lectura libera el buffer temporal; no se detectó una fuga obvia en ese método.
6. El enum y el array de selección coinciden por conjunto, aunque tengan orden distinto.
7. Los ocho recursos existen y comparten dimensiones intrínsecas.
8. El selector de cuentas pasa explícitamente el contexto de cada cuenta al helper del nombre, evitando usar para ese cálculo la preferencia de la cuenta activa.
9. Las superficies principales limpian/reasignan drawables antes de mostrar otra fila; no se diagnosticó un badge fantasma genérico sin evidencia.
10. El perfil de consulta y la lista principal reaccionan a `ContactsChanged`; el problema de actualización del editor no debe generalizarse a toda la app. Véase también `UI/ConversationListFragment.java:413-418` y `UI/ConversationActivity.java:1935-1945`.

## 9. Matriz de pruebas recomendada

Estas pruebas son propuestas; **no se presentan como ejecutadas**.

| Prioridad | Caso | Resultado a especificar/verificar |
|---|---|---|
| P0 | Ocultar después de que otro cliente haya guardado la insignia | Aclarar si solo se detienen anuncios o si se retira estado visual cooperativo |
| P0 | Emisión con núcleo lento | Interfaz responde, muestra progreso y no duplica operación |
| P0 | Prueba de payload con reloj posterior a 2027-01-15 | Tests independientes de la fecha real |
| P1 | Concesión completa entre cuentas de prueba autorizadas | Aplicación a SELF y posterior anuncio a tercero |
| P1 | Cada una de las ocho variantes | Recurso correcto en selector, avatar y nombre |
| P1 | Sin credencial y contacto null | Ningún icono residual ni excepción |
| P1 | Variante desconocida | Fallback compatible documentado |
| P1 | Caducidad: antes, instante exacto y después | Límite coherente entre UI y núcleo |
| P1 | Caducidad con pantalla inmóvil | Retirada visual sin necesitar otro mensaje |
| P1 | Renovación con mensajes legítimos entregados fuera de orden | Estado nuevo no sustituido por estado anterior |
| P1 | Editor abierto durante recepción/renovación | Fila, icono y switch se actualizan |
| P1 | Difusión inicialmente desactivada | No se anuncia al recibir nueva concesión |
| P1 | Preferencia en dos dispositivos de la misma cuenta | Sincronización según configuración y UI actualizada |
| P1 | Dos cuentas con preferencias distintas | No cruza iconos ni preferencias entre perfiles |
| P1 | Cambio de cuenta mientras se prepara el diálogo | Operación conserva cuenta y destinatario correctos o se cancela claramente |
| P1 | Fallo de envío o actualización local posterior | Resultado parcial claro; sin reintento ambiguo |
| P1 | Sin conexión al emitir | Diferencia entre encolado y entrega visible para emisor |
| P2 | Vacío, 0, 1, 36.500 y 36.501 días | Errores inline y conservación del formulario |
| P2 | Número fuera de rango int | Error controlado y recuperable |
| P2 | Contacto sin huella y cuenta no emisora | UI coherente con rechazo del núcleo |
| P2 | Cuenta oficial con insignia y chats especiales | Prioridad de iconos documentada |
| P2 | Reciclado apoyo → conectividad → apoyo → sin icono | Estado visual y listener correctos |
| P2 | Reenvíos, stickers, grupos, búsquedas y canales | Semántica consistente con cada superficie |
| P2 | TalkBack, fuente grande, árabe/hebreo y tema oscuro | Nombre accesible, posición y legibilidad adecuados |
| P2 | Guardar/cancelar edición del perfil | Semántica de persistencia del switch explícita |
| P2 | Rutas excepcionales de mensajes sin cifrar | La política de difusión coincide con la promesa de privacidad |

## 10. Comprobaciones realizadas y resultado

Se ejecutaron comprobaciones estructurales locales mediante Python estándar:

- **OK:** ocho variantes únicas en enum y array, con conjuntos iguales.
- **OK:** existen los ocho drawables y son XML vectoriales de 38 × 44.
- **OK:** identidad oficial literal de Java coincide con la constante Rust.
- **OK:** cuatro claves de texto de insignia completas en 47 directorios `values*` que las contienen; sin archivos parcialmente traducidos de ese grupo.
- **OK:** se conserva `%1$s` en los mensajes informativos examinados.
- **Confirmado:** dos funciones `#[test]` locales al módulo Rust de insignias.
- **Confirmado:** no hay referencias específicas a `SupporterBadge`, `sendBadge`, `advertise_badge` o `profile_badge` en los 15 archivos Java de pruebas/utilidades inventariados.
- **Confirmado:** `1800000000` corresponde a `2027-01-15T08:00:00+00:00`.

Estas comprobaciones no ejecutan los métodos Android/Rust y no sustituyen tests de comportamiento ni de renderizado.

Se intentó:

```sh
./gradlew testFossDebugUnitTest --offline
```

Resultado: no pudo arrancar porque `JAVA_HOME` no está configurado y no hay comando `java` en PATH. Tampoco se localizaron `cargo` ni `rustc`, por lo que no se ejecutaron las pruebas Rust. No se declara compilación ni suite aprobada.

## 11. Orden de trabajo sugerido

1. **Antes de ampliar el sistema:** corregir la promesa de ocultación y definir la persistencia remota esperada; eliminar la fecha fija de la prueba antes del 15 de enero.
2. **Responsividad:** mover las operaciones RPC a trabajo asíncrono con estado de progreso y contexto de cuenta estable.
3. **Estado temporal:** observar cambios en el editor y resolver la invalidación de insignias caducadas.
4. **Consistencia:** definir orden de renovación y resultados parciales de emisión.
5. **Pruebas:** implementar primero los casos P0/P1; verificar también la política de cabeceras en rutas excepcionales.
6. **Calidad de UI:** traducciones del formulario, accesibilidad y RTL.
7. **Evolución:** contrato compartido de variantes, DTO de presentación y documentación operativa de cambios del emisor/esquema.

**Diagnóstico final:** existe una implementación de extremo a extremo con una división reconocible entre núcleo y presentación, pero el ciclo de vida de la insignia —ocultación, renovación, expiración y feedback de entrega— necesita más definición y pruebas. Las correcciones prioritarias no requieren rediseñar la apariencia de las ocho variantes.
