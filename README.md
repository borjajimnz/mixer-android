# Mezclador — estudio de audio y vídeo multipista (Android nativo)

App Android **nativa en Java** (sin WebView/HTML) para mezclar audios y vídeo:
importa audios de WhatsApp, música o cualquier formato habitual, graba con el
micrófono y mézclalo en una línea de tiempo tipo editor de audio. Si una pista
sale de un vídeo, la imagen se ve en la previsualización y la exportación puede
salir en MP4.

## Corrección 1.7.1

- **Vídeos grabados en vertical (rotados) ya no salen desplazados en el
  MP4**: al recomponer un vídeo que el teléfono guarda girado 90° (rotación
  en los metadatos), el fotograma se giraba sobre el centro equivocado y la
  imagen aparecía corrida hacia la derecha, con una franja negra a la
  izquierda y recortada por el otro lado. Ahora se gira y se encaja en el
  lienzo de salida, así que ocupa el fotograma entero y coincide con la
  vista previa. La reproducción y la copia directa (un solo vídeo sin
  retoques) ya se veían bien y no cambian.

## Novedades de la versión 1.7

- **Guías de composición en la vista previa**: al arrastrar o pellizcar una
  foto o un texto aparecen el **centro**, los **tercios**, el **margen seguro**
  y el elemento se **imanta** a esas líneas (la guía se ilumina al encajar).
- **Tipografías para los textos**: Clásica, Fina, Cursiva, Serif, Mono y
  Condensada; alineación izquierda/centro/derecha, espaciado entre letras,
  mayúsculas, opacidad y cuatro fondos (sin fondo, oscuro, claro y acento).
- **Efectos de letra**: sombra suave, sombra dura, **relieve 3D**, **neón** y
  **contorno**, además de las animaciones de entrada que ya había.
- **Estilos de foto**: formas (rectángulo, redondeado y elipse), **borde** con
  grosor y color, **sombras** suave/dura, **relieve 3D** y opacidad.
- Todo se ve igual en la **vista previa** y en el **MP4 exportado** (la foto usa
  el mismo renderizador en ambos lados) y se guarda en el proyecto, con
  deshacer/rehacer.

## Novedades de la versión 1.6

- **Fotos y textos colocables en la vista previa**: arrastra con un dedo para
  moverlos y pellizca con dos para cambiar el tamaño. Un toque sobre la foto
  abre sus ajustes y un toque sobre el texto abre su editor.
- La foto tiene además **tamaño, posición horizontal y vertical** con
  deslizadores en «Ajustes de pista» y un botón para volver a centrarla.
- El texto conserva los tres sitios de siempre, pero al moverlo en la vista
  previa pasa a **posición libre**. Se guarda con el proyecto y entra en
  deshacer/rehacer.
- La posición y el tamaño se aplican también al **MP4 exportado**.

## Novedades de la versión 1.5

- **Calidad de exportación corregida**: el tamaño del MP4 ya no se toma de la
  primera pista con imagen (un logo pequeño podía dejar todo el vídeo a
  300×132). Ahora manda la pista de imagen **más grande** del proyecto, tanto en
  «Original» como al elegir 1080p/720p/480p.
- **Bitrate de vídeo más alto** (0,12 bits por píxel y fotograma, mínimo
  2 Mbps): menos bloques en degradados y movimiento.

## Novedades de la versión 1.4

- **Grabar escuchando la mezcla**: en la hoja de grabación puedes elegir entre
  **«Escuchar la mezcla»** y **«Solo micrófono»**. Al monitorizar, la reproducción
  arranca en el cursor a la vez que la grabación (la toma se sigue colocando en
  ese punto). La elección se recuerda y, si hay auriculares conectados, se
  preselecciona escuchar para evitar que el altavoz se cuele en la toma.
- Si suena el altavoz, el propio sonido puede entrar por el micrófono: la app
  avisa y recomienda auriculares.

## Novedades de la versión 1.3

- **Fotos como pista**: importa **PNG, JPEG, WebP, GIF, BMP, HEIC/HEIF y SVG**
  desde el selector o compartiéndolas desde otra app. La foto entra en la línea
  de tiempo como una pista de 5 s que se puede **mover, recortar, estirar,
  duplicar y dividir** igual que un vídeo. Los SVG se rasterizan en el propio
  teléfono (sin librerías externas ni conexión).
- **Efectos de entrada y salida** para cualquier imagen (fotos y vídeo):
  **fundido**, **deslizar** ← → ↑ y **zoom**, con la duración que marquen los
  fundidos de cada lado. Se ven en la previsualización y salen en el MP4.
- **Fundido del vídeo corregido**: antes el fundido solo bajaba el audio y la
  imagen aparecía/desaparecía de golpe. Ahora la imagen también funde (en la
  vista previa y en la exportación) y, si hay fundidos o efectos, la exportación
  recompone los fotogramas en lugar de copiar el vídeo tal cual.
- La tira de la pista muestra la miniatura de la foto y un icono propio.
- Compartir fotos con «Compartir → Mezclador» (SEND/SEND_MULTIPLE/VIEW con
  `image/*`).

## Novedades de la versión 1.2

- **Marcas de rango A/B**: define con precisión dónde empieza y termina el
  resultado. Se pueden colocar en el cursor o arrastrar sobre la regla; la
  exportación (WAV o MP4) y la reproducción respetan ese tramo.
- **Audio en bucle**: tras recortar una pista de audio puedes activar «Bucle» y
  elegir cuántas veces se repite (×2, ×4, ×8 o hasta 32). La línea de tiempo,
  la mezcla y la exportación se alargan automáticamente.
- **Iconos más finos** y **dock inferior perfectamente alineado** (icono y
  etiqueta centrados).
- El rango se guarda dentro del proyecto y se muestra en una barra propia.
- La exportación por rango funciona también para MP4, recomponiendo solo el
  tramo seleccionado.

## Novedades de la versión 1.1

- **Interfaz rediseñada** con un sistema de diseño propio (paleta, tipografía,
  iconos vectoriales dibujados a mano, hojas inferiores, ripples y háptica),
  inspirada en los editores móviles actuales.
- **Previsualización tipo estudio**: lienzo oscuro, controles flotantes,
  reproducción en bucle, pantalla completa inmersiva y tiempo actual/total.
- **Línea de tiempo profesional**: columna lateral con el tipo de pista,
  bloques con degradado, miniaturas o forma de onda, asas de recorte, halo de
  selección, rejilla temporal, imán con guía visual y barra de desplazamiento.
- **Dividir en el cursor** (como el corte de CapCut), con fundidos limpios en
  el punto de corte.
- **Solo, silencio y bloqueo** por pista. Una pista bloqueada se puede
  seleccionar pero no mover ni recortar. El modo *solo* silencia el resto.
- **Normalizar volumen** con un toque y paleta de colores por pista.
- **Hoja de textos** mejorada: color, tamaño, fondo, efectos, duración y
  difuminados; lista de rótulos para editarlos o borrarlos.
- **Exportación más clara**: nombre de archivo, formato, resolución y calidad
  con segmentos seleccionables, progreso con porcentaje y opción de abrir el
  resultado además de compartirlo.
- **Guardado más seguro**: subtítulo con el proyecto y las pistas, indicador
  ámbar de cambios sin guardar y aviso al salir con cambios pendientes.
- **Volumen general** y **tono de prueba** desde el menú «Más».

## Qué hace

- **Importar** varios audios, vídeos o fotos a la vez (selector del sistema,
  `ACTION_OPEN_DOCUMENT`). Formatos de audio: `.opus` / `.ogg` (notas de voz de
  WhatsApp), `.m4a` / `.aac`, `.mp3`, `.wav`, `.amr`, `.3gp`… (decodificación con
  `MediaExtractor` + `MediaCodec`, con parser WAV de reserva). Formatos de vídeo:
  `.mp4`, `.mkv`, `.webm`, `.3gp`… Se extrae su audio como pista y se guardan la
  resolución, la rotación y miniaturas para la línea de tiempo. Formatos de
  imagen: `.png`, `.jpg` / `.jpeg`, `.webp`, `.gif`, `.bmp`, `.heic` / `.heif`,
  `.avif`, `.svg`; la foto se añade como pista de 5 s con silencio y se le
  pueden aplicar efectos de entrada y salida.
- **Recibir por “Compartir”**: desde WhatsApp, la galería u otra app,
  “Compartir → Mezclador” añade el audio, el vídeo o la foto directamente
  (`ACTION_SEND`, `ACTION_SEND_MULTIPLE`, `ACTION_VIEW`).
- **Grabar** con el micrófono (`AudioRecord`, PCM 16 bits) con medidor de nivel en vivo.
  La captura usa la fuente de voz y la frecuencia nativa del dispositivo (48 kHz
  cuando está disponible), con filtros para quitar retumbe y evitar el aliasing al
  convertir al proyecto. La toma empieza exactamente en la posición del cursor y se
  coloca ahí en la línea de tiempo. Puedes elegir entre **escuchar la mezcla
  mientras grabas** (para cantar o tocar encima) o grabar solo el micrófono.
- **Biblioteca de sonidos libres**: busca loops y efectos **CC0 (dominio público)** en
  la API pública de **Openverse** (https://api.openverse.org, sin clave) y los añade
  como pista con un toque. Catálogo agregado de Freesound y otros.
- **Editor multipista** sobre `Canvas`:
  - Forma de onda por pista.
  - Arrastrar la pista para colocarla en el tiempo (con imán al inicio y al cursor).
  - Recortar por los extremos (trim) y **mover la pista** arrastrando por el centro.
  - **Mover el cursor** (cabezal) arrastrando la regla superior o su cabeza roja.
  - **Mover la línea de tiempo**: arrastra el fondo (donde no hay pista) o
    desliza con **dos dedos** (además de hacer zoom con el pellizco). En la
    cabecera tienes imán, alejar, acercar y «ajustar a todo».
  - Volumen por pista, silencio (mute), fade de entrada y de salida, y
    **efectos de entrada/salida** de la imagen (fundido, deslizar, zoom).
  - **Reordenar carriles**: arrastra una pista arriba o abajo. El orden decide
    qué vídeo se ve cuando dos se solapan (manda el de más abajo).
  - **Deshacer / rehacer** (botones en la barra superior, hasta 60 pasos):
    mover, recortar, dividir, reordenar, volumen, fades, mute, solo, bloqueo,
    nombre, importar, borrar, textos y cambios de proyecto. Las instantáneas
    comparten el audio, así que apenas ocupan memoria.
  - Duplicar, eliminar, renombrar, dividir en el cursor, normalizar volumen,
    bloquear y poner en solo.
  - Zoom con pinch o con los controles de la cabecera y volumen general.
- **Varios vídeos**: cada pista de vídeo se ve en su tramo; si uno termina y otro
  empieza en otra pista, la previsualización y la exportación cambian solas.
- **Rótulos de texto** como un elemento más de la línea de tiempo: aparecen en
  una franja propia («TEXTO») con su bloque, se **arrastran** en el tiempo, se
  **estiran** por los extremos y tienen **difuminado de entrada y salida**
  (además del efecto: fundido, deslizar, zoom, escribir). Tocar el bloque abre
  su editor (texto, efecto, posición, duración, difuminados, color, tamaño y
  fondo). La lista de textos permite editarlos o borrarlos. Se guardan con el
  proyecto, entran en deshacer/rehacer y salen en el MP4 exportado.
- **Proyectos**: guarda y abre la sesión completa (pistas, recortes, volúmenes,
  fades, orden, textos). Las grabaciones y tonos generados se guardan como WAV
  dentro del proyecto; el resto se relee de su archivo original.
- **Reproducción** de la mezcla en tiempo real (`AudioTrack` en streaming) con
  previsualización del vídeo sincronizada con el cursor. Los controles flotantes
  permiten reproducir, repetir en bucle y poner la vista previa a pantalla
  completa inmersiva. Si el vídeo es más corto que su audio, la imagen se queda
  en el último fotograma.
- **Exportar** en `Descargas/Mezclador/` mediante `MediaStore`, y **compartir** el
  resultado. Al pulsar Exportar se elige:
  - **Formato**: MP4 (si hay vídeo) o WAV (solo audio).
  - **Resolución** del vídeo: Original, 1080p, 720p o 480p.
  - **Calidad de audio**: 96 / 128 / 160 / 192 kbps.
  - Si hay un solo vídeo, sin textos y en resolución original, el MP4 se hace
    **copiando la imagen sin recomprimir** (rápido y sin pérdida). En el resto de
    casos se **recompone fotograma a fotograma** (varios vídeos, textos o cambio
    de resolución) y se codifica en H.264 + AAC.
  - **WAV** (PCM 16 bits, 44,1 kHz estéreo) cuando se elige solo audio.

## Cómo se compila

No usa Gradle: se compila con la cadena de herramientas del SDK (`aapt2`, `javac`,
`d8`, `zipalign`, `apksigner`).

```sh
./build.sh
```

Genera `Mezclador.apk` firmado (keystore `keystore.jks`, creado si no existe).

Variables opcionales: `ANDROID_JAR` (por defecto `/root/android/pf/android-35/android.jar`),
`JAVA_HOME` (por defecto JDK 17).

## Estructura

```
app/
  AndroidManifest.xml
  res/                       recursos (icono, tema, nombre)
  java/com/libra/mixer/
    MainActivity.java        UI nativa, hojas, permisos, importar/grabar/exportar/compartir
    Ui.java                  sistema de diseño (colores, tipografía, botones, hojas)
    Icons.java               iconos vectoriales dibujados con Canvas
    TimelineView.java        línea de tiempo, forma de onda y reordenar carriles
    AudioDecoder.java        decodificación a PCM estéreo @44100
    MediaImporter.java       importa audio, vídeo o foto y prepara la pista
    ImageImporter.java       carga fotos (PNG, JPEG, WebP, SVG…) como pista
    ImageRenderer.java       dibuja la foto con forma, borde, sombra y 3D
    ImageFxView.java         capa de la foto en la vista previa
    GuideOverlayView.java    guías de centro, tercios y margen seguro
    PreviewEditView.java     gestos de arrastrar y pellizcar en la vista previa
    SvgRenderer.java         rasteriza SVG a bitmap con Canvas (sin librerías)
    VideoSource.java         info de vídeo (tamaño, rotación, duración) y miniaturas
    VideoPreview.java        previsualización del vídeo sobre un Surface
    Mixer.java               reproducción en vivo y render de la mezcla
    Mp4Exporter.java         exportación MP4: copia rápida o compositor
    VideoComposer.java       compone varios vídeos + texto y codifica H.264
    AacEncoder.java          mezcla -> AAC
    TextItem.java            modelo y dibujo de los rótulos con efectos
    TextOverlayView.java     capa de texto sobre la previsualización
    ProjectStore.java        guardar/abrir proyectos (JSON + WAV)
    History.java             deshacer/rehacer con instantáneas ligeras
    Recorder.java            grabación con el micrófono
    WavWriter.java           escritura WAV en streaming
    SoundLibrary.java        API Openverse (búsqueda/descarga CC0)
    SoundLibraryDialog.java  ventana de la biblioteca de sonidos
    Track.java               modelo de pista
    Utils.java               utilidades
build.sh                     script de compilación
```

## Fuentes de audio libres (investigación)

| Fuente | API | Clave | Licencias | Notas |
|--------|-----|-------|-----------|-------|
| **Openverse** (openverse.org) | `https://api.openverse.org/v1/audio/` | **No** | CC0, CC-BY, etc. | Agrega Freesound, Jamendo… Filtrado a `license=cc0`. **Integrado en la app.** |
| Freesound | `freesound.org/apiv2` | Sí (gratis) | CC0 / CC-BY | El mejor catálogo de FX; la descarga requiere OAuth2. Openverse ya da acceso a sus CC0 (previews). |
| Jamendo | `api.jamendo.com/v3.0` | Sí (gratis) | CC (música) | Bueno para música completa. |
| Pixabay | `pixabay.com/api` | Sí (gratis) | Propia, uso libre | Su API documentada es de imágenes/vídeo; el audio no siempre está cubierto. |
| Internet Archive | `archive.org/advancedsearch.php` | No | Dominio público / CC | Colecciones grandes, calidad variable. |

La app usa Openverse porque **no exige clave** y permite filtrar por **CC0**
(uso libre, sin obligación de atribución).

## Notas

- `minSdk 24`, `targetSdk 35`. Versión 1.7 (versionCode 8).
- **Privacidad**: el audio y el vídeo se procesan en el teléfono. Solo la
  biblioteca de sonidos hace peticiones a Openverse para buscar y descargar
  audios CC0.
- Exporta a **WAV** (sin pérdida y compatible con WhatsApp). Es el formato más
  fiable sin librerías externas; para MP3/AAC haría falta un codificador aparte.
- Permisos: `RECORD_AUDIO` (se pide al abrir la app) y, solo en Android < 10,
  `WRITE_EXTERNAL_STORAGE`.
