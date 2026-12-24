# Guía — insignias comunitarias y traslado del emisor (experimental)

Requiere una compilación con estos cambios y Android 8+. Las acreditaciones comunitarias **no son verificaciones oficiales de ArcaneChat** ni conceden permisos de moderación. Los clientes ajenos necesitan implementar el formato; no se les puede imponer soporte ni confianza.

## Crear y emitir

1. Crea y selecciona un **perfil de chat dedicado** mediante el flujo existente de añadir perfil.
2. Abre **Ajustes → Insignias de comunidad → Configurar este perfil como emisor de comunidad**. Introduce el nombre y confirma mediante el bloqueo del dispositivo, si está configurado.
3. Comparte la **identidad pública de comunidad** y comunica su identificador `cb1-…` por otro canal de confianza. Crear una comunidad no equivale a aceptarla como observador.
4. Abre el perfil del contacto destinatario → menú **Insignias de comunidad**. Comprueba la huella mostrada.
5. Crea la insignia, elige rol y duración (1–365 días). Después elige **Enviar actualización a este contacto** para ponerla en la cola del chat, o **Compartir** para enviarla manualmente.

Crear, poner en cola y recibir son pasos distintos. La última emisión se conserva por contacto. No hay difusión global a todos los observadores.

### Enviar automáticamente tras emitir

Activa **Envío automático a destinatarios** en la pantalla del emisor si quieres evitar la segunda confirmación de envío. Se aplica únicamente a nuevas emisiones que confirmes, incluidas renovaciones y retiradas. La bandeja local persiste al cerrar el proceso, conserva solo la última actualización por sujeto y comprueba de nuevo la huella antes de enviar. Desactivar cancela las entradas aún no enviadas, no los mensajes ya encolados por el chat. El contador de pendientes no confirma recepción remota. Los reintentos de puesta en cola están limitados y los de red pertenecen al núcleo. Esta opción no se sincroniza y se apaga al autorizar un relevo.

Consulta [automatización y compatibilidad de APK](community-apk-compatibility.md) para el detalle de reintentos, pruebas y actualización de la aplicación instalada.

## Aceptar una comunidad y recibir actualizaciones

1. Recibe su tarjeta pública; abre **Ajustes → Insignias de comunidad → Importar identidad de comunidad**.
2. Compara el identificador completo mediante un canal independiente. El nombre no demuestra identidad. Lee también la autorización de relevos de clave, confirma la comparación y acepta.
3. Los mensajes compatibles con prefijo `community-badge:v1` se procesan automáticamente al recibirse. También se revisa el historial al aceptar y al iniciar la aplicación. No hace falta pegar cada renovación o retirada.
4. Para consultar tu acreditación abre Ajustes → Insignias de comunidad; para consultar la de otro contacto abre su perfil → menú Insignias de comunidad.
5. Si el mensaje contiene solo el JWS sin prefijo, utiliza **Importar insignia o retirada**, en la pantalla de la huella correspondiente. **Revisar mensajes sincronizados** repite la búsqueda de mensajes con prefijo; espera unos segundos y vuelve a consultar.

Las actualizaciones de autoridades no aceptadas se ignoran. Los roles son descriptivos. La vista se recalcula al reanudar y mientras esté visible, como máximo cada minuto.

## Que otras personas vean tu acreditación

Comparte explícitamente el texto completo con prefijo; un mensaje nuevo o el reenvío de una credencial individual son válidos. Para compartir un JWS sin prefijo, el observador debe importarlo manualmente. Cada observador necesita soporte y debe aceptar por su cuenta la comunidad. No se cambia el check oficial, avatar ni nombre del contacto.

La pertenencia comunitaria puede ser sensible: distribuye los mensajes solo a quienes corresponda. Una retirada debe llegar también a los observadores que recibieron la concesión; enviar al titular **no avisa automáticamente a terceros**.

## Vincular dispositivos y sincronizar

1. Vincula una copia del mismo perfil con el **flujo QR existente de Añadir segundo dispositivo**. No compartas ese QR con terceros. Este cambio no sustituye ni crea un protocolo de vinculación de cuentas.
2. Conserva habilitado el modo multidispositivo del chat en ambos. Comprueba que intercambian mensajes antes de continuar.
3. En cada dispositivo, acepta por separado las comunidades que quieras consultar. **La confianza y las decisiones de dejar de confiar no se copian.**
4. En cada uno activa **Sincronización comunitaria**, tras leer la advertencia de privacidad.
5. Las credenciales firmadas y los relevos guardados se envían automáticamente a **Mensajes guardados**, mediante el cifrado existente del núcleo. No se envían claves privadas, contadores locales del emisor ni listas de confianza. Son mensajes de texto visibles, no mensajes ocultos del núcleo.
6. Los dispositivos compatibles importan solo actualizaciones de comunidades aceptadas allí. Se preservan las secuencias, retiradas y relevos; no se asume autenticidad por el mero remitente o por estar en Mensajes guardados.

La sincronización está **desactivada por defecto**. Desactivarla detiene las futuras publicaciones e importaciones de lotes de sincronización en ese dispositivo, no elimina mensajes ya puestos en cola ni las copias remotas. La recepción de credenciales individuales del chat sigue disponible. No hay garantía de entrega inmediata, ni soporte de emisión simultánea desde varios dispositivos.

## Trasladar el emisor sin exportar la clave

Es un **relevo autorizado**, no una copia de la clave. Necesitas el dispositivo antiguo operativo y su clave original. Primero prueba el proceso con una comunidad de ensayo.

1. Vincula el perfil dedicado al dispositivo destino mediante el flujo QR anterior. **No configures otra comunidad desde cero en el destino.**
2. En Ajustes → Insignias de comunidad del destino, pulsa **Preparar traslado del emisor a este dispositivo** y pega la tarjeta pública actual.
3. El destino crea una clave no exportable y una solicitud firmada válida 24 horas. Conserva la solicitud y compara el identificador sucesor mostrado con el del siguiente paso.
4. En el dispositivo antiguo pulsa **Autorizar relevo en el dispositivo antiguo**, pega la solicitud y compara el identificador sucesor completo directamente con el destino. Confirma solo una solicitud que hayas iniciado.
5. **Autorizar detiene permanentemente las emisiones comunitarias en el antiguo.** Se conserva el relevo firmado; puedes recuperarlo mediante **Ver o compartir relevo autorizado**. No se borra la clave anterior del Keystore, pero la aplicación deja de emitir con ella.
6. En el destino utiliza **Importar relevo autorizado** con ese texto. También puede recibirse mediante sincronización comunitaria si está habilitada en ambos. Se activa únicamente la clave correspondiente a la solicitud preparada localmente.
7. Distribuye el relevo a los observadores (texto con prefijo `community-rotation:v1`). Quienes ya aceptaron al predecesor seguirán su autorización firmada, salvo decisiones locales de rechazo del sucesor. Los clientes sin soporte no lo aplicarán. En relevos sucesivos, los observadores que se hayan perdido pasos necesitarán recibir todos los relevos intermedios; conserva sus mensajes.
8. El identificador comunitario cambia. **Las credenciales anteriores se retiran en cada dispositivo al recibir el relevo; emite nuevas desde el sucesor.** Sus contadores comienzan en 1 porque la identidad de clave es distinta. No se convierten ni vuelven a firmar automáticamente las concesiones antiguas.

No renueves la solicitud del destino después de que el antiguo haya aprobado una anterior: conserva/importa exactamente esa solicitud y su relevo. Antes de aprobar, una solicitud caducada puede renovarse repitiendo Preparar en el destino; se reutiliza la clave local preparada. Conserva ambos dispositivos y el texto autorizado hasta comprobar el resultado y su distribución.

## Renovar, retirar, dejar de confiar y recuperar

- Renovar/cambiar rol: emite una nueva credencial para el contacto y envíala. Sustituye al estado anterior por secuencia, no por orden de entrega.
- Retirar: crea y distribuye la retirada firmada. Un dispositivo sin conexión conserva su estado anterior hasta recibirla o hasta la caducidad.
- **Dejar de confiar** oculta las acreditaciones solo en ese perfil/dispositivo. Conserva el historial necesario para no sustituir retiradas por versiones antiguas. Reimportar el mismo relevo no deshace un rechazo local.
- Las copias del núcleo de chat **no incluyen las preferencias comunitarias ni las claves privadas de Android Keystore**. Restaurar un perfil no habilita por sí solo la emisión.
- Si pierdes la clave emisora antigua antes de autorizar el relevo, **no hay recuperación de esa identidad**. Será necesaria una identidad nueva y un nuevo consentimiento. Tampoco hay recuperación tras perder la clave del sucesor ya autorizado.
- Si un observador pierde sus preferencias locales, vuelve a aceptar su comunidad y recupera las actualizaciones y los relevos actuales de una fuente de confianza. No existe un registro mundial que garantice haber obtenido la última versión.

## Estado de validación

Prototipo, no listo para producción: pruebas JVM y comprobaciones parciales de compilación realizadas; no hay APK ni prueba de transporte en dos dispositivos. Hace falta build Android completo, instrumentación, validación visual y revisión independiente antes de usarlo como autoridad real. Consulta la [especificación y matriz de aceptación](community-badges-interoperability.md).
