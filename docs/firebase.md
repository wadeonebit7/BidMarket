# Firebase y SQLite

## Arquitectura

```mermaid
flowchart LR
    UI[Activities y RecyclerView] --> R[Repositorios]
    R -->|Lectura| SQL[(SQLite v10)]
    R -->|Comandos con UID y operación| F[Cloud Function mercado]
    F -->|Transacciones y hora del servidor| DB[(Realtime Database)]
    DB -->|ValueEventListener por pantalla| S[CloudObserver]
    S -->|Respuesta confirmada| SQL
    R -->|JPEG hasta 2 MiB| ST[Storage]
    ST -->|URL HTTPS| F
    SQL --> UI
```

Firebase Authentication administra correo/contraseña y Google. El correo queda en Authentication y en la caché privada del propio usuario. Los perfiles públicos no incluyen contraseñas ni correos. Configuración permite vincular Google tras confirmar la contraseña actual. La reserva de `@usuario` es transaccional, sin distinguir mayúsculas.

SQLite conserva las relaciones existentes y `cloud_ids(kind, remote_id, local_id)` traduce claves remotas a identificadores locales. `publicaciones.cloud_version` impide reemplazar una versión nueva por una respuesta antigua. `mensajes.cloud_sequence` ordena cada conversación independientemente del ID local.

**Actualizar desde v9 reinicia los datos locales y la sesión**, según lo autorizado. No elimina usuarios ni datos de Firebase. El esquema v10 se crea directamente, sin conversiones monetarias heredadas.

## Modelo remoto

| Ruta | Contenido y acceso |
| --- | --- |
| `bmProfiles/profiles/{uid}` | Perfil; lectura mediante función, escritura validada y reserva de alias en `bmProfiles/usernames`. |
| `bmMarkets/{id}` | Publicación, historial de pujas, adjudicación, chats canónicos y recibos de operaciones. Las transacciones serializan las acciones de una publicación. |
| `bmCatalog/{id}` | Índice por estado y vendedor, proyectado con control de versión. |
| `bmChats/{id}` | Proyección privada de cada conversación, consultable por sus participantes. |
| `bmChatIndex/{uid}` | Conversaciones ordenadas por última actividad. |
| `bmSaved/{uid}` | Publicaciones guardadas por el usuario. |
| `bmSignals/{uid}` | Invalidaciones para refrescar las pantallas activas. |
| Storage `media/{uid}/{archivo}` | Fotografías JPEG inmutables, máximo 2 MiB por archivo. |

Las claves de publicación se generan con `push().getKey()`. Solo el servidor modifica datos de negocio. Las fotografías conservan URL HTTPS y ruta de Storage. Una edición sube las fotos antes de confirmar los metadatos; una revisión desactualizada se rechaza. La limpieza al guardar perfil/publicación elimina cargas sin referencias de más de una hora; así no borra cargas simultáneas ni imágenes aún usadas por otra publicación. No hay tarea programada de limpieza.

## Contrato de operaciones

`mercado` es una función HTTPS invocable en `us-central1`. Requiere Firebase Authentication y valida que la cuenta no esté deshabilitada. Acciones: `profileGet`, `profileSave`, `username`, `sync`, `save`, `state`, `bid`, `saved`, `messages`, `send`, `read` y `cleanup`.

Los comandos de publicación, puja y chat incluyen un identificador de operación persistido en el teléfono. El servidor guarda recibos para reconocer reintentos; el cliente conserva la clave si pierde la respuesta y no reenvía automáticamente el contenido. Los precios son CLP enteros entre 1 y 10¹²; las fechas son milisegundos UTC del servidor.

El cierre se ejecuta al consultar u operar: registra una única adjudicación al mayor postor, o `SIN_OFERTAS` sin compra. La oferta ganadora no puede aumentarse por el mismo usuario hasta ser superada. Una subasta con pujas no puede pausarse, retirarse ni editarse. Solo vendedor y ganador conversan tras la adjudicación. En venta directa, el interesado crea el chat al enviar el primer mensaje; el vendedor puede responder. No se procesan pagos.

## Conexión, caché y límites

Sin conexión se muestran datos previamente recibidos, con un aviso visible. Solo estarán disponibles las fotografías descargadas en la caché de imágenes; las demás muestran un marcador. Se bloquean las escrituras, sin cola de acciones. Al reconectar se actualizan los datos desde el servidor. El primer acceso o registro necesita conexión.

Las consultas de catálogo, publicaciones propias, guardados y conversaciones usan páginas de 30; los mensajes, páginas de 50. Las listas cargan páginas anteriores al llegar al final; el chat ofrece un botón para mensajes anteriores. Los listeners se eliminan al salir de la pantalla. SQLite conserva el historial consultado.

## Desarrollo y despliegue

Requisitos adicionales: Node.js 22, JDK del entorno de compilación (el JBR de Android Studio sirve) y Firebase CLI. No versionar credenciales privadas ni archivos de exportación de usuarios.

```powershell
npm --prefix functions ci
npm --prefix functions run build
.\gradlew.bat assembleDebug lintDebug
npx -y firebase-tools@latest deploy --project bidmarket-fd950 --only "auth,database,storage,functions:bidmarket"
```

La estructura contiene la aplicación, el backend y las reglas de despliegue, sin suites de pruebas ni configuración de emuladores Firebase.

Las funciones tienen cero instancias mínimas y máximo dos. Artifact Registry elimina automáticamente artefactos de compilación de más de un día. Blaze puede cobrar por ejecución, almacenamiento, transferencia y artefactos de compilación; los créditos y alertas no constituyen un límite de gasto. Revisar consumo en Firebase y Google Cloud y establecer alertas antes de ampliar usuarios. Las notificaciones push no forman parte de esta entrega.

## Demostración con dos usuarios

1. Registrar vendedor y comprador en dispositivos distintos y comprobar sesiones persistentes.
2. Publicar venta y subasta con fotografías; editar desde el vendedor y verificar el cambio en el comprador.
3. Comprobar propiedad, guardados y privacidad del correo. Intentar editar datos ajenos debe rechazarse.
4. Con dos postores, probar ofertas simultáneas y el bloqueo del líder. Al vencer, consultar para adjudicar; repetir sin duplicar compra. Probar otra subasta sin ofertas.
5. Contactar una venta sin aprobación; verificar grupos de vendedor y pestaña comprador, orden reciente y marcadores de lectura. Un tercero no debe leer el chat.
6. Abrir publicaciones y fotos, activar modo avión y reiniciar la app. Verificar caché y acciones bloqueadas. Reconectar: ninguna acción rechazada debe enviarse sola.

```mermaid
erDiagram
    CUENTAS ||--|| USUARIOS : perfil
    USUARIOS ||--o{ PUBLICACIONES : vendedor
    CATEGORIAS ||--o{ PUBLICACIONES : clasifica
    PUBLICACIONES ||--|{ IMAGENES : galeria
    PUBLICACIONES ||--o| SUBASTAS : modalidad
    SUBASTAS ||--o{ PUJAS : oferta
    PUBLICACIONES ||--o| COMPRAS : adjudicacion
    USUARIOS ||--o{ FAVORITOS : guarda
    PUBLICACIONES ||--o{ FAVORITOS : guardada
    PUBLICACIONES ||--o{ CHATS : interesados
    CHATS ||--o{ MENSAJES : historial
    CLOUD_IDS }o--|| USUARIOS : clave_remota
    CLOUD_IDS }o--|| PUBLICACIONES : clave_remota
    CLOUD_IDS }o--|| CHATS : clave_remota
```
