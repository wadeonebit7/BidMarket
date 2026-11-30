# BidMarket+

BidMarketPlus es una aplicación Android para publicar, comprar y vender productos de dos formas: venta directa a precio fijo y subasta. El objetivo es que el vendedor pueda crear una publicación con fotos y que el comprador pueda elegir entre comprar al precio indicado o hacer una oferta.

## Ficha del proyecto

| Dato | Detalle |
| --- | --- |
| Autor | Walter Valenzuela |
| Asignatura | Programación Android |
| Docente | Leopoldo Rodriguez |
| Institución | Instituto Profesional Santo Tomás, sede Iquique |
| Tipo de proyecto | Aplicación móvil académica |
| Compatibilidad | Android 11 o superior (API 30+) |

## Capturas de la app

La galería está preparada para mostrar el catálogo, el detalle de una publicación y una subasta en curso.

| Catálogo | Detalle de publicación | Subasta |
| :---: | :---: | :---: |
| <img src="docs/capturas/catalogo.png" width="230" alt="Catálogo de productos de BidMarket+"> | <img src="docs/capturas/detalle-publicacion.png" width="230" alt="Detalle y fotografías de una publicación"> | <img src="docs/capturas/subasta.png" width="230" alt="Detalle de una subasta con opción de pujar"> |
| Vista general de los productos activos. | Fotos, precio y datos del producto. | Precio inicial, mayor oferta y formulario de puja. |

## Funciones principales

- **Acceso.** Registro, correo/contraseña y Google mediante Firebase Authentication, con sesión persistente. Configuración permite vincular Google tras autenticar la cuenta con su contraseña actual.
- **Sesión y perfil.** La sesión guardada se valida contra un usuario y una cuenta activa al abrir las pantallas privadas. En Mi espacio se pueden editar nombre, @usuario, descripción y foto circular. La disponibilidad del @usuario se comprueba mientras se escribe y al guardar.
- **Configuración.** El menú de tres puntos de Mi espacio abre una pantalla propia con secciones desplegables para el correo, el método de acceso y el cambio de contraseña. Las cuentas BidMarket pueden cambiar su contraseña con la contraseña actual, la nueva repetida y una confirmación final; las cuentas Google administran su contraseña en Google.
- **Publicaciones.** Crear, editar, pausar, reactivar y retirar publicaciones desde Mi espacio → Mis publicaciones. Allí también se consultan las vendidas y retiradas en modo de lectura. Cada publicación tiene una categoría y entre 1 y 10 fotos; la primera se usa como portada.
- **Venta directa.** Los interesados contactan directamente al vendedor desde el detalle, sin solicitudes ni aprobaciones. Cada interesado tiene su propia conversación privada. No se procesan pagos.
- **Subastas.** Los compradores pueden hacer ofertas durante el plazo de la subasta. Una nueva puja debe alcanzar el precio inicial y superar la mayor oferta registrada.
- **Chat y avisos.** Mis conversaciones separa los chats como comprador y como vendedor. Los del vendedor se agrupan por publicación en secciones desplegables; los grupos y sus conversaciones se ordenan por el último mensaje. Solo aparecen después del primer envío. Un mensaje nuevo deja el chat no leído para ambos usuarios y cada uno lo marca leído al abrirlo. En subastas solo pueden conversar el ganador y el vendedor después de la adjudicación.
- **Mapa y sensores.** La publicación puede incluir coordenadas para mostrarlas en Google Maps. La pantalla del mapa también muestra las lecturas del acelerómetro si el dispositivo cuenta con ese sensor.

Los importes se manejan como pesos CLP enteros, entre 1 y 1.000.000.000.000, usando Java `long` y columnas SQLite `INTEGER` con sufijo `_clp`. Las fechas operativas se guardan como milisegundos UTC en columnas `_ms`.
El esquema local v10 conserva estos campos, agrega correspondencias de claves Firebase, versiones de publicación y secuencias de mensajes. Firebase es la fuente compartida; SQLite conserva la caché relacional.

> **Actualización a v10.** Se autorizó comenzar desde cero: la actualización reinicia la base SQLite y la sesión local. No elimina usuarios ni datos existentes en Firebase.

> **Firebase y SQLite.** Publicaciones, fotografías, pujas, perfiles, guardados y chats se comparten entre teléfonos. Sin conexión se permite consultar la caché y se bloquean las acciones de escritura, sin reenviarlas al reconectar. Las subastas se adjudican en el servidor al consultarlas después del vencimiento. No se procesan pagos ni se envían notificaciones push.

Consulta [arquitectura, esquema remoto, reglas y despliegue](docs/firebase.md).

## Tecnologías y requisitos

- **Lenguaje y entorno.** Java y Android Studio, con Gradle para la compilación.
- **SDK de Android.** Mínimo API 30 (Android 11). El proyecto está configurado para compilar y apuntar a la API 37.
- **Interfaz.** Diseños en XML con componentes de Material Design. El catálogo usa `RecyclerView` para mostrar las publicaciones en dos columnas.
- **Base de datos local.** SQLite, administrada con `SQLiteOpenHelper` para crear y actualizar el esquema.
- **Autenticación y nube.** Firebase Authentication, Realtime Database, Storage y Cloud Functions. Google usa Credential Manager. Glide carga y conserva las fotografías descargadas.
- **Cámara y galería.** `ActivityResultLauncher` gestiona la captura y selección de fotos. `FileProvider` permite compartir con la cámara una URI de contenido en lugar de exponer la ruta del archivo.
- **Mapas y ubicación.** Maps SDK for Android muestra las ubicaciones y Fused Location Provider obtiene la ubicación del dispositivo.

## Organización del código

BidMarket+ usa varias `Activities` para separar las pantallas de acceso, catálogo y gestión de publicaciones. Las pantallas delegan las consultas y las operaciones de guardado a los repositorios, que usan el contrato de SQLite para acceder a los datos.

| Paquete | Responsabilidad |
| --- | --- |
| `activities` | Pantallas, navegación y acciones del usuario. |
| `adapters` | Vincula los datos de las publicaciones con las tarjetas del catálogo. |
| `models` | Representa los datos que usa la app, como una publicación. |
| `auth` | Gestiona el acceso con Google y su vínculo con el perfil local. |
| `repositories` | Consulta y guarda cuentas, publicaciones, fotos, chats y avisos en SQLite. |
| `database` | Define las tablas y columnas y crea el esquema de caché v10. |
| `utils` | Genera y verifica los hashes de las contraseñas locales. |

## Instalación y ejecución

1. Clona el repositorio y abre la raíz del proyecto en Android Studio.
2. Instala el **SDK de Android API 37**, que es el SDK de compilación configurado en el proyecto. Para ejecutar la app basta un dispositivo con **API 30 o superior**. Para probar Google y Maps, usa un dispositivo o emulador con Servicios de Google Play.
3. Configura **Firebase** para el paquete `com.example.bidmarket`. Agrega la huella SHA-1 de la firma con la que ejecutarás la app, habilita Google en **Authentication → Métodos de acceso** y coloca el archivo actualizado `google-services.json` en `app/`. Puedes obtener la huella desde PowerShell con `.\gradlew.bat signingReport`.
4. Habilita **Maps SDK for Android** en Google Cloud y agrega la clave a `local.properties`, en la raíz del proyecto. Usa una clave separada para Maps y restríngela al SDK, al nombre del paquete y a la huella de la firma. No subas `local.properties` al repositorio.

   ```properties
   MAPS_API_KEY=TU_CLAVE_DE_MAPS
   ```

5. Sincroniza Gradle, selecciona la configuración `app` y presiona **Run**.

## Flujo de uso principal

1. Entra con una cuenta de vendedor. Crea una publicación de venta directa, toma una foto y guárdala como portada.
2. Cierra sesión y entra con otra cuenta en un segundo dispositivo (o alternando sesiones en el mismo teléfono). Abre el detalle y contacta al vendedor. Comprueba que el chat aparezca tras enviar el primer mensaje en Como comprador. Vuelve al vendedor y abre Mis conversaciones → Como vendedor: el chat aparece dentro de la publicación. Prueba con un tercer usuario para verificar que tenga otra conversación privada y comprueba los indicadores de lectura.
3. Crea otra publicación como subasta. Desde otra cuenta, registra una oferta durante el plazo y comprueba que la app rechace una puja que no supere la mayor oferta.

## Seguridad

- Los repositorios usan consultas parametrizadas y `ContentValues` para guardar datos en SQLite.
- Firebase Authentication administra las contraseñas; SQLite no guarda las contraseñas de Firebase. Las escrituras de negocio se validan en el servidor y las reglas restringen los datos privados.
- Las pantallas internas no se exportan a otras apps. La cámara recibe una URI de contenido mediante `FileProvider` y el inicio de sesión aplica `FLAG_SECURE` para bloquear capturas.

## Flujo de pantallas

Desde la bienvenida, el usuario puede iniciar sesión o registrarse. Al entrar al catálogo, puede abrir el detalle de un producto, crear una publicación o consultar sus chats y avisos. En el detalle se muestran las acciones que corresponden a la modalidad y al estado de la publicación.

Consulta los [diagramas de navegación y flujo](docs) para ver los recorridos de acceso, publicación, venta directa y subasta.

## Base de datos y documentación del código

SQLite relaciona las cuentas y perfiles con sus publicaciones. Las fotografías tienen un orden de presentación, y las subastas y pujas se relacionan con las adjudicaciones. El esquema también guarda las conversaciones y los avisos locales.

- [Contrato de tablas y columnas de SQLite](app/src/main/java/com/example/bidmarket/database/BidMarketContract.java)
- [Creación y reinicio de la base de datos](app/src/main/java/com/example/bidmarket/database/BidMarketDbHelper.java)
- [Código fuente con JavaDoc](app/src/main/java/com/example/bidmarket)

<p align="center">
  <img src="docs/mer-sqlite.png" width="720" alt="Modelo entidad-relación de la base de datos SQLite de BidMarket+">
</p>
