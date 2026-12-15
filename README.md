# KronosRead

**Tu imperio de lectura, offline y sin límites.**  
Por **Kronos Empire**.

KronosRead es un lector Android gratuito y offline-first.

## Incluido en v0.5.0 (en desarrollo)

- Proyecto Gradle con `androidApp` y `kronosread-shared`.
- Importación y lectura local de archivos TXT.
- Importación de EPUB y extracción offline de capítulos XHTML/HTML.
- Recepción de archivos desde Android mediante «Abrir con» y «Compartir» para TXT, EPUB y PDF.
- Diálogo con acciones «Abrir» (guardar y entrar al documento) y «Agregar» (guardar sin abrir).
- Biblioteca persistente mediante Room en `kronosread.db`.
- Guardado automático del progreso y restauración de posición.
- Marcadores persistentes por libro, navegación y eliminación.
- Búsqueda textual dentro del documento con recuento de coincidencias.
- Controles de tamaño de texto y tema claro/oscuro.
- Traducción local mediante ML Kit con selector de idioma de origen y destino.
- Los modelos de traducción se descargan al primer uso; tras descargarlos, la traducción funciona sin conexión.
- Caché persistente privada de hasta 80 resultados recientes, identificados por texto e idiomas, para evitar repetir traducciones.
- Lectura en voz alta mediante el motor Android TextToSpeech, con controles de velocidad y tono y acciones de leer/detener.
- GitHub Actions para generar el APK debug `KronosRead-debug`.

## Limitaciones conocidas de esta versión

- EPUB se presenta como texto extraído; no conserva maquetación CSS, imágenes, tipografías incrustadas ni navegación avanzada del índice.
- Visor PDF offline con `PdfRenderer` de Android: renderizado de páginas y navegación anterior/siguiente. No incluye OCR, selección de texto ni anotación PDF.
- DOC/DOCX, extracción web y motores de limpieza/filtros aún no están incluidos.
- La traducción v0.4.0 opera sobre el texto extraído TXT/EPUB; no traduce páginas PDF. La primera descarga del modelo requiere conexión y disponibilidad de Google Play services. No incluye detección automática del idioma ni traducción bilingüe sincronizada.
- La búsqueda informa del número de coincidencias; todavía no ofrece resaltado ni navegación entre resultados.

Estas funciones no se simulan ni se anuncian como terminadas.

## Arquitectura

- `androidApp`: UI Compose, importación SAF, lectores TXT/EPUB/PDF, Room y almacenamiento privado.
- `kronosread-shared`: modelos y lógica Kotlin Multiplatform.
- `.github/workflows/build.yml`: compilación remota del APK.

## Compilar con GitHub Actions

1. Abre **Actions** en el repositorio.
2. Espera la ejecución **KronosRead Android Build** en la rama principal o en el pull request.
3. Descarga el artefacto **KronosRead-debug**.
4. Extrae el ZIP del artefacto e instala el APK en Android.

## Identidad técnica

- Namespace / applicationId: `com.kronosempire.kronosread`
- Módulo compartido: `kronosread-shared`
- Base de datos: `kronosread.db`
- Room: 2.8.5
- Kotlin: 2.2.21
- KSP: 2.2.21-2.0.4
- Versión Android: 0.5.0

## Licencia

Apache License 2.0. Las dependencias conservan sus licencias y avisos propios.
