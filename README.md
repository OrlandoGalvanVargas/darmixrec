<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/banner_oscuro.png" />
  <img src="docs/images/banner_claro.png" alt="DarmixRec" width="100%" />
</picture>

<p align="center">
  <a href="https://github.com/OrlandoGalvanVargas/darmixrec/releases/latest"><b>Descargar APK</b></a>
  &nbsp;·&nbsp; Android 8.0 o superior
  &nbsp;·&nbsp; Sin anuncios ni cuentas
</p>

<br />

<p align="center">
  <img src="docs/images/demo.gif" width="300" alt="Demostración de DarmixRec" />
</p>
<p align="center"><sub>Este GIF se grabó con DarmixRec.</sub></p>

<br />

## La idea

Mostrar cómo funciona algo en el teléfono suele terminar en un video de 30 MB que WhatsApp vuelve a comprimir, o en un GIF borroso que pesa más de la cuenta. DarmixRec nació para resolver justo eso: grabar la pantalla y obtener, sin pasos intermedios, un archivo que se vea bien y se pueda enviar de inmediato.

<br />

## GIF o video

Los dos formatos tienen la misma importancia y cada uno guarda su propia configuración.

| | GIF | Video |
|---|---|---|
| **Ideal para** | Mostrar un gesto, un error o una función en segundos | Tutoriales, partidas y grabaciones largas |
| **Duración** | De 1 a 30 s | Hasta 4 horas |
| **Sonido** | — | Interno, micrófono o ambos |
| **Ajustes** | Fluidez, ancho y calidad | Resolución, fluidez, calidad y códec H.265 / H.264 |
| **Después** | Recortar inicio y final, juntar varios, enviar en `.zip` | Vista previa a pantalla completa y compartir |

Si no quieres ajustar nada, los **perfiles** resuelven la configuración con un toque: tutorial, demostración rápida, juego, redes sociales, YouTube y otros más.

<br />

## Lo que la distingue

**El control flotante no sale en la grabación.**
Pausar y detener se hace desde una isla sobre la barra de estado o desde un círculo que se puede mover. Su área se reconstruye cuadro por cuadro, así que el resultado queda limpio.

**Graba sin abrir la app.**
Un botón en Ajustes rápidos inicia y detiene la grabación desde el panel de notificaciones.

**Te avisa si el teléfono no alcanzó.**
Si la grabación omitió cuadros por saturación, la vista previa muestra la fluidez que realmente se obtuvo y cómo mejorarla.

**No se pierde lo grabado.**
Si la app se cierra a mitad de un video, lo recupera la siguiente vez que la abres.

**No llena tu galería.**
Las últimas 20 capturas se quedan dentro de la app durante 7 días, hasta 2 GB. Guardas en la galería solo las que valen la pena.

**Se actualiza sola.**
Cuando sale una versión nueva, la app muestra qué cambió y la instala sin pasar por el navegador.

<br />

## Capturas

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/capturas_oscuro.jpg" />
  <img src="docs/images/capturas_claro.jpg" alt="Pantallas de DarmixRec: inicio en GIF y en video, perfiles, ajustes, vista previa, recorte e historial" width="100%" />
</picture>

<br />

## Instalación

1. Descarga `DarmixRec_X.Y.apk` desde [Releases](https://github.com/OrlandoGalvanVargas/darmixrec/releases/latest).
2. Ábrelo en el teléfono y, si Android lo solicita, autoriza la instalación desde el navegador o el gestor de archivos.
3. Las siguientes versiones llegan desde la propia app.

DarmixRec está registrada en el programa de verificación de desarrolladores de Android y todas sus versiones se firman con el mismo certificado. Antes de instalar una actualización, la app comprueba esa firma, así que un archivo alterado nunca reemplaza a la versión instalada. Al venir de fuera de Google Play, Play Protect puede mostrar un aviso de app no analizada; basta con continuar.

<details>
<summary><b>Permisos y para qué se usa cada uno</b></summary>

<br />

| Permiso | Uso |
|---|---|
| Captura de pantalla | Grabar. Android lo confirma en cada grabación. |
| Mostrar sobre otras apps | El control flotante. |
| Notificaciones | Estado y controles de la grabación (Android 13 o superior). |
| Micrófono | Solo si eliges grabar tu voz en un video. |
| Instalar apps | Solo para instalar una actualización descargada desde la app. |
| Internet | Únicamente para consultar y descargar versiones nuevas desde este repositorio. |

</details>

<details>
<summary><b>Privacidad</b></summary>

<br />

DarmixRec no tiene cuentas, anuncios ni analíticas. Todo se procesa y se guarda en el teléfono, y ninguna grabación sale de él. La única conexión a internet es la consulta de versiones nuevas en GitHub, como máximo una vez cada 30 minutos.

</details>

<details>
<summary><b>Compatibilidad</b></summary>

<br />

- Android 8.0 o superior.
- El audio interno requiere Android 10, y grabar una sola app requiere Android 14.
- Probada en Xiaomi con HyperOS. En Xiaomi, Redmi y POCO, la app guía para activar el permiso de ventanas emergentes que exige esa capa.

</details>

<details>
<summary><b>Compilar desde el código</b></summary>

<br />

Abre la carpeta `DarmixRec` en Android Studio. Para generar una versión firmada, crea `DarmixRec/keystore.properties`:

```properties
storeFile=C:/ruta/a/tu-llave.jks
storePassword=
keyAlias=
keyPassword=
```

Después ejecuta `./gradlew assembleRelease`. El APK queda en `DarmixRec/apk/`. Sin ese archivo, el proyecto compila igual y genera el APK sin firmar.

Kotlin · Jetpack Compose · MediaProjection · MediaCodec · OpenGL ES · Media3

</details>

<br />

<p align="center">
  <sub>Hecho por <a href="https://github.com/OrlandoGalvanVargas">Orlando Galvan Vargas</a> · <a href="https://www.linkedin.com/in/orlandogalvan-dev">LinkedIn</a></sub>
</p>
