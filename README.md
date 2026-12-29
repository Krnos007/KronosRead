# KronosRead

## v0.53.0
- Añade perfiles de cuota por proveedor/modelo, sin asumir límites universales.
- Persiste localmente el consumo RPM/TPM/RPD por perfil y respeta el inicio y próximo reinicio diario proporcionados por cada proveedor.
- Añade pruebas para persistencia entre sesiones, ventanas móviles, límites diarios y pausa mínima.
- Actualiza metadatos Android a versionCode 55 / versionName 0.53.0.

## v0.52.0
- Añade evaluación de límites RPM/TPM/RPD y selección por capítulo actual, rango, capítulos elegidos, pendientes o fallidos.
- La lógica de cuotas recibe el reinicio diario del proveedor; todavía no configura servicios remotos ni muestra una interfaz de cuotas.
- La traducción continúa usando el proveedor local ML Kit hasta implementar los conectores remotos de forma independiente.

# KronosRead

## v0.50.0
- Añade administrador de capítulos para el importador web: selección individual, todos, ninguno e invertir selección.
- Genera el EPUB solo con los capítulos seleccionados y conserva el orden de lectura detectado.
- Añade pruebas para orden estable y selección vacía.

## v0.49.0
- Guarda perfiles de extracción por dominio de forma local en el dispositivo y los aplica automáticamente al reconocer el sitio.
- Permite definir selectores de contenido, título y elementos que deben eliminarse antes de extraer el texto.
- Usa un detector heurístico de contenido como respaldo cuando no existe un elemento `article`.
- Respeta la demora configurada por sitio durante la detección y descarga de capítulos.
- Añade pruebas para limpieza de anuncios, detección de contenido y títulos configurables.

## v0.48.0
- Añade el modelo nativo de perfiles de extracción por dominio, con selectores de contenido, título, capítulos, limpieza y siguiente capítulo.
- Valida los perfiles y selecciona la regla de dominio más específica, incluyendo subdominios.
- Incorpora pruebas para coincidencia de dominio, protección frente a dominios parecidos y validación de reglas.

## v0.47.0
- Permite elegir extracción de contenido web mediante selectores CSS o XPath.
- Guarda la modalidad elegida y conserva peticiones secuenciales con 1,2 segundos entre páginas.
- XPath se aplica a HTML estático con Jsoup; no ejecuta JavaScript ni elude autenticación o controles de acceso.

## v0.46.0
- Añade OCR local para PDF escaneados con el modelo latino integrado de ML Kit.
- El usuario inicia el reconocimiento manualmente; no se ejecuta automáticamente al abrir el PDF.
- Procesa página a página, hasta 250 páginas por operación y limita el resultado a 10 millones de caracteres.
- Guarda el texto reconocido en caché privada por SHA-256 del PDF para próximas aperturas sin conexión.
- El PDF original no se modifica. El OCR latino no garantiza reconocimiento de escrituras no latinas.


## v0.45.0
- Añade la acción contextual Atenuar para conservar texto coincidente con estilo visual discreto.
- El texto atenuado se conserva completo para lectura TTS.
- Los filtros siguen siendo reversibles y no modifican los archivos importados.


## v0.44.0
- Los filtros de acción Plegar conservan cada coincidencia como fragmento reversible e independiente.
- El lector muestra controles para desplegar u ocultar cada fragmento sin modificar el archivo original.
- La lectura TTS continúa incluyendo el texto completo de los fragmentos plegados.


## v0.44.0
- Los filtros con acción Plegar conservan el fragmento original y generan un marcador expandible dentro del lector.
- Tocar el marcador muestra el texto oculto; tocar de nuevo lo vuelve a plegar.
- Cada coincidencia tiene un identificador independiente; el texto fuente permanece disponible para deshacer.
- La lectura en voz alta usa el texto visible, por lo que no pronuncia los identificadores internos de los marcadores.
- Al cambiar de libro se restablece el estado visual de plegado.

## v0.43.0
- Permite editar reglas contextuales guardadas sin crear duplicados.
- Conserva ID, alcance global o por libro y sensibilidad a mayúsculas/minúsculas al editar.
- Añade control explícito para ignorar mayúsculas/minúsculas y cancelar la edición.


## v0.41.0
- Añade biblioteca local de reglas de filtros contextuales, persistidas entre sesiones.
- Permite guardar reglas globales o asociadas al ID de un libro, activar/desactivar y eliminar cada regla.
- Incluye vista previa conjunta de las reglas habilitadas que correspondan al libro abierto.
- Las reglas se guardan en las preferencias privadas de la aplicación; no requieren conexión ni modifican los archivos originales.

## v0.40.0
- Añade filtros contextuales por expresión regular con categoría y tres acciones: plegar mediante marcador, eliminar o sustituir.
- Incluye vista previa, contador de coincidencias y restauración del texto previo; el archivo original de la biblioteca no se modifica.
- Valida patrones vacíos y limita el tamaño del patrón y del texto procesado.
- Añade pruebas unitarias para las acciones, reglas desactivadas y expresiones regulares inválidas.

## v0.39.0
- Añade limpieza inteligente con vista previa y aplicación reversible: duplicados consecutivos, promociones, navegación/números de página y algunas marcas de agua conocidas.
- Reglas conservadoras en español, inglés y chino; los duplicados no consecutivos se conservan para evitar borrar motivos narrativos o diálogos repetidos.
- Las categorías se pueden activar/desactivar; el archivo fuente no se modifica y se puede deshacer la limpieza en memoria.
- Añade pruebas unitarias para duplicados, promociones, navegación y contenido multilingüe.

## v0.38.0
- Traducción EPUB consciente de bloques: cuando el motor conserva saltos de línea y coincide el número de bloques traducidos con los bloques originales, asigna cada línea al párrafo/encabezado/lista correspondiente.
- Conserva el árbol XHTML, enlaces, imágenes, IDs y marcado en línea.
- Si la traducción no conserva una segmentación compatible, usa la distribución proporcional anterior como alternativa segura.
- Añade pruebas para asignación por párrafos y fallback estructural.

## v0.37.0
- Mejora la exportación EPUB traducida: aplica la traducción sobre los nodos de texto del XHTML original, en vez de reconstruir el cuerpo como párrafos nuevos.
- Conserva la estructura y atributos de enlaces, imágenes, encabezados, párrafos, notas, identificadores y elementos en línea; también mantiene la posición original de los recursos dentro del capítulo.
- La traducción de un capítulo completo se distribuye proporcionalmente entre sus nodos de texto. Se conserva el marcado, pero la correspondencia exacta de cada palabra con negritas/cursivas no está garantizada.
- Añade una prueba de exportación EPUB que verifica enlaces, imágenes, elementos de formato, IDs y actualización del idioma.

## v0.36.0
- Mejora la segmentación de textos largos para ML Kit: prioriza párrafos, finales de frase y límites entre palabras.
- Conserva todos los espacios y saltos originales al unir los resultados; evita cortar pares sustitutos Unicode/emojis.
- Añade pruebas unitarias para reconstrucción exacta, límites de tamaño, párrafos y emojis.

## v0.35.0
- Añade exportación de EPUB traducido completo: traduce todos los capítulos y conserva el paquete, orden de lectura, navegación, hojas de estilo y recursos del archivo.
- El contenido de cada capítulo se reconstruye en párrafos; los estilos externos y recursos se conservan, pero no se garantiza mantener el formato HTML interno, enlaces o disposición exacta del original.
- Actualiza el idioma del paquete EPUB al idioma de destino; reemplaza el texto de cada capítulo sin modificar el archivo de origen.

## v0.34.0
- Añade vista bilingüe opcional para consultar el texto original junto a la traducción del documento o capítulo activo.
- La vista bilingüe no modifica el archivo original ni altera la caché de traducción.

## v0.33.0
- Permite traducir el capítulo EPUB seleccionado sin tener que traducir el libro completo.
- Conserva la traducción en caché local; para otros formatos mantiene la traducción del texto completo.

## v0.32.0
- Desplaza suavemente el lector para mantener visible el fragmento pronunciado por TTS.
- El seguimiento se activa únicamente durante la narración y respeta la posición cuando el fragmento permanece dentro de la zona visible.

## v0.31.0
- Resalta en el lector la palabra o fragmento que el motor TTS está pronunciando, cuando la voz instalada informa sus rangos de texto.
- El resaltado se limpia al detener o completar la narración; no requiere conexión ni descarga recursos.

## v0.30.0
- Conserva entre sesiones la velocidad y el tono elegidos para la lectura en voz alta.
- Recupera los valores guardados al iniciar, limitándolos a los rangos admitidos por el motor de Android.

# KronosRead

## v0.29.1
- Permite restaurar copias de seguridad válidas de bibliotecas vacías.

# KronosRead

## v0.29.0
- Añade restauración de copias ZIP exportadas por KronosRead v1.
- Recupera libros, metadatos, progreso de lectura y marcadores en una transacción de Room.
- Valida formato, identificadores, rutas internas, extensiones y límites de tamaño antes de importar.
- Evita rutas ZIP arbitrarias y elimina archivos restaurados si falla la operación.

# KronosRead

## v0.28.0
- Extrae portadas EPUB 2/3 declaradas en OPF y las guarda en almacenamiento privado de la aplicación.
- Muestra miniaturas de portada en tarjetas de la biblioteca con marcador alternativo cuando el EPUB no declara portada.
- Limita la extracción de imágenes a 10 MB y decodifica miniaturas a resolución acotada para reducir consumo de memoria.

# KronosRead

## v0.27.0
- Añade menú lateral para biblioteca, importación web, copia de seguridad, apariencia y acerca de.
- Añade acceso directo para continuar leyendo el libro abierto más recientemente.
- Reúne la apertura de libros en una única ruta para mantener el comportamiento consistente entre lista, cuadrícula y acceso rápido.

# KronosRead

**Tu imperio de lectura, offline y sin límites.**  
Por **Kronos Empire**.

KronosRead es un lector Android gratuito y offline-first.

## Funciones incluidas

- Proyecto Gradle con `androidApp` y `kronosread-shared`.
- Importación y lectura local de archivos TXT y DOCX (Word moderno).
- Importación de EPUB y extracción offline de capítulos XHTML/HTML.
- Importación de DOCX por selector Android y recepción directa mediante «Abrir con»/«Compartir».
- Recepción de archivos desde Android mediante «Abrir con» y «Compartir» para TXT, EPUB, PDF y DOCX.
- Diálogo con acciones «Abrir» (guardar y entrar al documento) y «Agregar» (guardar sin abrir).
- Biblioteca persistente mediante Room en `kronosread.db`.
- Guardado automático del progreso y restauración de posición.
- Marcadores persistentes por libro, navegación y eliminación.
- Búsqueda textual dentro del documento con recuento de coincidencias.
- Controles de tamaño de texto y tema claro/oscuro.
- Traducción local mediante ML Kit con selector de idioma de origen y destino.
- Modelos ML Kit descargados al primer uso; traducción sin conexión tras disponer de los modelos.
- Caché privada persistente de hasta 80 resultados recientes de traducción.
- Lectura en voz alta mediante el motor Android TextToSpeech instalado en el dispositivo.
- Controles de leer, pausar, continuar desde la posición aproximada, detener, velocidad y tono.
- Texto dividido en fragmentos para procesar libros largos sin superar límites habituales por solicitud.
- Importador web por lotes: hasta 50 URLs de capítulos, selector CSS o XPath configurable, peticiones secuenciales con espera de 1,2 segundos y límites de tamaño/tiempo por página.
- Exportación del contenido extraído a un EPUB 3 con índice de capítulos, añadido automáticamente a la biblioteca local.
- Limpieza básica de ruido web, restos HTML, líneas promocionales comunes y espacios repetidos.
- Sustitución global mediante expresiones regulares, con opción de ignorar mayúsculas/minúsculas y vista previa del número de coincidencias.
- Restauración del texto original y guardado del resultado como una copia TXT separada; el archivo fuente nunca se sobrescribe.
- Modo inmersivo de lectura: oculta barras del sistema y herramientas hasta salir del modo.
- Progreso de lectura PDF guardado por página y restaurado al volver al documento.
- Metadatos editables de biblioteca: título y autor opcional, con migración Room sin perder datos.
- Exportación de copia ZIP con archivos originales, metadatos, progreso y marcadores.
- Marcadores PDF que saltan directamente a la página guardada.
- Navegación por capítulos EPUB también disponible al abrir libros desde la cuadrícula.
- Filtro de luz cálida ajustable, persistente y superpuesto al área de lectura (incluido PDF).
- Temporizador de sueño para detener automáticamente la lectura en voz alta.
- GitHub Actions para generar el APK debug `KronosRead-debug`.

## Mejoras de lectura (v0.21.0)

- El modo inmersivo oculta las barras del sistema y simplifica la interfaz mientras lees; el botón «Salir inmersivo» restaura la vista normal.
- La luz cálida se ajusta desde Herramientas y conserva el nivel elegido entre sesiones. Es una superposición visual de la aplicación, no modifica el filtro de color global del sistema ni otras aplicaciones.

## Progreso PDF y EPUB (v0.22.0)

- En PDF se guarda la página actual, se restaura al volver a abrir el documento y los marcadores apuntan a páginas.
- La navegación por capítulos EPUB se conserva tanto en la vista de lista como en la cuadrícula.

## Metadatos de biblioteca (v0.23.0)

- Cada libro admite título y autor editables desde el menú de la tarjeta.
- Los metadatos se guardan localmente en Room. Editarlos no modifica el archivo importado ni altera su contenido.

## Copias de seguridad (v0.24.0)

- «Exportar copia de seguridad» crea un ZIP mediante el selector de documentos de Android.
- Incluye archivos originales y un manifiesto JSON con metadatos, progreso y marcadores.
- Si falta un archivo original, la exportación falla para evitar una copia incompleta. La restauración desde ZIP queda pendiente.

## Extracción y apertura de documentos (v0.25.0)

- EPUB, DOCX y TXT se extraen en segundo plano antes de mostrar el lector.
- Los PDF con capa de texto se convierten a texto plano mediante extracción local con PDFBox Android.
- Los PDF escaneados o sin capa de texto conservan el visor visual; se informa que requieren OCR para convertirse a texto.
- Se muestra un indicador mientras se prepara el contenido y errores legibles si no se puede extraer.

## Importación web automática (v0.26.0)

- El usuario introduce la URL principal del sitio y la URL del primer capítulo.
- KronosRead intenta seguir los enlaces `rel=next` o enlaces cuyo texto indique capítulo siguiente, limitándose al mismo dominio HTTPS.
- Antes de descargar, muestra una vista previa de los enlaces detectados; el usuario confirma la descarga del EPUB.
- La detección es heurística y depende de que el sitio exponga enlaces de navegación reconocibles; no equivale a toda la lógica de WebToEpub ni resuelve por sí sola sitios con paginación JavaScript, autenticación o botones sin enlaces HTML.

## Limitaciones conocidas

- EPUB se presenta como texto extraído; no conserva maquetación CSS, imágenes, tipografías incrustadas ni navegación avanzada del índice.
- Visor PDF offline con `PdfRenderer`: renderizado de páginas y navegación anterior/siguiente. No incluye OCR, selección de texto ni anotación PDF.
- DOC binario antiguo, reanudación persistente de lotes y reglas VIP/bloqueados configurables aún no están incluidos.
- La limpieza v0.7 es un conjunto básico de reglas; no ofrece todavía un pipeline configurable por etapas, categorías contextuales ni reglas persistentes por libro.
- La traducción opera sobre texto extraído TXT/EPUB; no traduce páginas PDF. La primera descarga del modelo requiere conexión y disponibilidad de Google Play services. No incluye detección automática ni traducción bilingüe sincronizada.
- La voz usa los motores y paquetes de voz disponibles en Android. No se incluye un modelo neuronal propio ni se garantiza que el paquete de voz instalado funcione completamente offline; hay que comprobar los datos de voz en Ajustes de texto a voz del dispositivo.
- Pausa/reanudación depende de los eventos de posición que reporte el motor TTS y puede reanudar desde una posición aproximada.
- La voz lee el texto extraído TXT/EPUB. Las páginas PDF renderizadas como imagen no se leen mediante OCR.
- El importador web requiere conexión, usa HTTPS y necesita acceso permitido por el sitio. Extrae contenido HTML estático con CSS o XPath; no ejecuta JavaScript, no inicia sesión ni sortea paywalls, CAPTCHA o controles de acceso. Los sitios pueden bloquear peticiones automatizadas.
- La búsqueda informa del número de coincidencias; todavía no ofrece resaltado ni navegación entre resultados.
- No se ha realizado una prueba física de instalación en un teléfono; la verificación de esta versión depende de GitHub Actions.

Estas funciones no se simulan ni se anuncian como terminadas.

## Biblioteca principal (v0.8.0)

- Listado local de libros importados.
- Contadores por formato EPUB, PDF, TXT y DOCX.
- Búsqueda por título, filtros por EPUB/PDF/TXT/DOCX y orden por fecha de importación.
- Tocar un libro abre directamente el lector.

## Biblioteca inteligente (v0.10.0)

- Favoritos persistentes por libro.
- Estados de lectura: Pendiente, Leyendo y Terminado.
- Colecciones personalizadas con filtros por colección.
- Organización contextual de cada libro sin saturar la pantalla principal.
- Migración Room 1→2 que conserva la biblioteca existente.

## Vistas de biblioteca (v0.11.0)

- Alternancia entre listado compacto y cuadrícula de dos columnas.
- Acciones de favorito y organización disponibles en ambas vistas.
- Cambio de vista sin modificar libros, colecciones ni progreso.

## Lector enfocado (v0.12.0)

- La página del libro ocupa el espacio principal.
- Herramientas avanzadas y marcadores se mantienen plegados inicialmente y se muestran bajo demanda.
- Acceso rápido a biblioteca, guardar progreso y crear marcador.
- Interlineado ampliado y ajustado al tamaño de letra.

## Temas y preferencias de lectura (v0.13.0)

- Temas Claro, Noche, Sepia, Papel y Alto contraste.
- Tema elegido persistente entre sesiones.
- Tamaño de letra persistente entre sesiones.

## Gestión y actividad de biblioteca (v0.14.0)

- Orden por última lectura, fecha de incorporación o título.
- Apertura de un libro actualiza su última lectura y lo marca como «Leyendo» si estaba pendiente.
- Eliminación con confirmación, borrando también progreso, marcadores y copia local.
- Migración Room 2→3 que conserva registros anteriores.

## Comodidad tipográfica (v0.15.0)

- Control de interlineado entre 1.2× y 2.0×.
- Alineación izquierda, justificada o centrada.
- Preferencias tipográficas persistentes entre sesiones.

## EPUB con orden de lectura correcto (v0.16.0)

- Lee `META-INF/container.xml` y el documento OPF.
- Recorre los capítulos XHTML/HTML siguiendo el orden declarado en el spine del EPUB.
- Usa orden alfabético de archivos como alternativa para EPUB sin estructura OPF legible.
- Mantiene el archivo original intacto. Sigue siendo un lector de texto extraído, no un renderizador CSS completo.

## Estabilidad del lector (v0.17.0)

- Al cambiar de libro, el lector detiene la lectura en voz alta anterior y limpia su estado asociado.
- Si un libro no tiene progreso guardado, comienza desde el principio y no hereda la posición de desplazamiento del libro anterior.
- Versión Android actualizada a 0.17.0.

## Lectura de DOCX (v0.18.0)

- Extrae texto de `word/document.xml` directamente desde el paquete DOCX ZIP, sin dependencias externas.
- Conserva párrafos, saltos de línea y tabulaciones básicas.
- No modifica el archivo original ni pretende conservar el diseño visual complejo de Word.

## Compatibilidad DOCX (v0.18.1)

- El filtro MIME de Android reconoce archivos `.docx` al compartirlos o abrirlos desde otras aplicaciones.
- La extracción sigue siendo de texto; no conserva la maquetación visual avanzada de Word.

## Importación externa sin abrir el lector (v0.18.2)

- Al recibir un archivo desde otra aplicación, se ofrecen «Abrir» y «Agregar en segundo plano».
- «Abrir» importa el archivo y entra directamente al lector.
- «Agregar en segundo plano» copia el archivo a la biblioteca privada, guarda su registro en Room y cierra la actividad para regresar a la aplicación anterior sin entrar al lector.
- Si la importación falla, se muestra el error y la actividad permanece disponible para corregirlo.

## Navegación por capítulos EPUB (v0.19.0)

- Extrae títulos de encabezados y metadatos de cada capítulo siguiendo el orden EPUB spine.
- Muestra un menú de capítulos en el lector para saltar directamente a su inicio.
- Los EPUB siguen siendo texto extraído; no se incorpora aún un motor de maquetación CSS.

## Temporizador de sueño para lectura en voz alta (v0.20.0)

- El lector permite programar la detención automática de la voz tras 15, 30, 45 o 60 minutos.
- Se puede cancelar o sustituir el temporizador antes de que expire.
- El temporizador usa el motor TTS del dispositivo y no necesita conexión.
- Al cerrar la pantalla del lector, se cancela el temporizador para evitar una tarea inesperada.

## Arquitectura

- `androidApp`: UI Compose, importación SAF, lectores TXT/EPUB/PDF/DOCX, Room, almacenamiento privado, adaptador Android TTS e importador web Jsoup.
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
- Versión Android: 0.20.0

## Licencia

Apache License 2.0. Las dependencias conservan sus licencias y avisos propios.
