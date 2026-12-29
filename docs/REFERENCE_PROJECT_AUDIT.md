# Auditoría de referencias externas — KronosRead

Fecha de revisión: 2026-12-28

## Objetivo

Comparar ideas funcionales y patrones técnicos de HeavenlyNovel, LNReader, NoveLA y MiruTime para detectar carencias y mejorar KronosRead sin copiar código ni incorporar funciones que compliquen innecesariamente la experiencia de lectura.

KronosRead mantiene su identidad y arquitectura Kotlin Multiplatform + Compose Multiplatform, offline-first y lectura como prioridad.

## Estado de los proyectos consultados

| Proyecto | Observación | Licencia / implicación |
|---|---|---|
| HeavenlyNovel | Referencia funcional para traducción, lector y descarga de novelas; ya revisada en conversaciones previas. | Revisar licencia de cualquier componente antes de reutilizarlo. |
| LNReader | Proyecto Android de código abierto; lector personalizable, tipografías, fuentes externas y tareas nativas en segundo plano. | MIT; no implica que debamos portar su arquitectura React Native/TypeScript. |
| NoveLA | Implementa traducción paralela, múltiples proveedores, prompts por novela, Lua, descargas por dominio, migración y backup granular. | GPL-3.0. Usar como referencia de comportamiento; no copiar código a KronosRead sin decisión legal expresa. |
| MiruTime | Sucesor indicado por el README de NoveLA; desarrollo activo y arquitectura Kotlin modular con Room, WorkManager, traducción/descarga persistentes y pruebas de límites arquitectónicos. | GPL-3.0. Referencia técnica/funcional, no fuente para copiar implementación. |

Enlaces:
- LNReader: https://github.com/lnreader/lnreader
- NoveLA: https://github.com/HnDK0/NoveLA
- MiruTime: https://github.com/HnDK0/MiruTime
- HeavenlyNovel: https://github.com/darknappy/HeavenlyNovel
- WebToEpub: https://github.com/dteviot/WebToEpub

## Hallazgos aprovechables

### 1. Traducción

- Configuración por libro: proveedor, idioma de origen/destino, activar/desactivar y prompt específico.
- Configuración por fuente/plugin cuando corresponda, con precedencia explícita y visible: libro > fuente > global.
- Modos original, traducido y paralelo; TTS debe poder elegir voz para cada idioma.
- Cola independiente de traducción, con persistencia por capítulo y estados pendiente, en cola, traduciendo, completado, fallido, pausado y esperando cuota/red.
- Procesar únicamente capítulos seleccionados, rango inclusivo, pendientes o fallidos; nunca traducir todo el libro automáticamente sin autorización.
- Cuotas separadas por proveedor/modelo: RPM, TPM, RPD, intervalo mínimo, zona/instante de reinicio, contador y estimación. No codificar cuotas universales.
- Espera, pausa y reanudación de cola al alcanzar límites; respetar Retry-After y backoff cuando el proveedor los informe.
- Caché de traducción identificada por hash del texto, idiomas, proveedor/modelo, prompt y versión de pipeline.
- Mantener original y traducción separados; nunca reemplazar la fuente.

### 2. Descargas y fuentes web

- Cola persistente, independiente por dominio; limitar concurrencia dentro de cada dominio y permitir concurrencia controlada entre dominios.
- Pausar, reanudar, cancelar, reintentar y recuperar tras cierre del proceso o reinicio.
- Persistir progreso y errores por capítulo; saltar capítulos ya descargados y detectar capítulos nuevos o modificados.
- Descargar capítulos seleccionados o rangos; mostrar cantidad, progreso y resultados parciales.
- Respetar demoras por fuente, límites de peticiones y Retry-After; no eludir CAPTCHA, autenticación, paywalls ni controles de acceso.
- Perfiles de extracción versionados, exportables/importables y con validación; fallback heurístico con vista previa.
- Migración de una novela entre fuentes: conservar metadatos, progreso, notas, marcadores y traducciones cuando la correspondencia de capítulos pueda verificarse. Si no es segura, informar y pedir confirmación.
- Evitar duplicados mediante URL canónica, identificador de fuente y huella de contenido; no fusionar capítulos solo por título.

### 3. Lector y TTS

- Mantener lectura como pantalla principal, con controles contextuales discretos.
- Tipografías importables, OpenDyslexic opcional, color de texto, espaciado de letras, interlineado, márgenes y fondos configurables.
- Modo paralelo configurable: párrafo original seguido de traducción o columnas/paneles, con selección de voz por idioma.
- Mini reproductor persistente y accesible; reproducción de fondo, auriculares/Bluetooth, temporizador, velocidad/tono, voz elegida, resaltado de palabra y seguimiento de párrafo.
- TTS debe consumir traducciones guardadas sin requerir conexión ni volver a llamar al proveedor.

### 4. Biblioteca, respaldo y formatos

- Backup automático opcional, rotación, restauración selectiva y fusión sin duplicados.
- Incluir progreso, marcadores, notas, preferencias por libro, reglas de limpieza y traducciones si el usuario lo elige.
- Importación incremental y límites por formato; evitar lecturas completas de archivos grandes cuando se pueda procesar por streaming/páginas.
- Añadir pruebas de round-trip de backup, colisiones de rutas, restauración parcial y compatibilidad entre versiones.

### 5. Calidad y seguridad

- Pruebas de límites de arquitectura y dependencias entre módulos.
- Pruebas de recuperación tras interrupción, idempotencia, doble encolado y cancelación.
- Errores por fuente con diagnóstico útil y datos sensibles redactados.
- Validar URLs, redirecciones, dominios, archivos importados, rutas y scripts externos.
- Si se estudia Lua u otro sistema de plugins, debe existir sandbox, permisos mínimos, límites de CPU/memoria/red, versionado, validación y mecanismo de desactivación. No incorporar plugins ejecutables como simple descarga de scripts sin ese diseño.

## Brechas detectadas en KronosRead

1. La v0.52.0 añade evaluación pura de cuotas y selección de capítulos, pero todavía no implementa UI, perfiles de proveedor/modelo ni contador persistente.
2. La traducción actual se apoya principalmente en ML Kit y caché local; faltan backends remotos intercambiables y almacenamiento seguro de credenciales.
3. Las descargas web ya tienen perfiles, selección de capítulos y reintentos básicos, pero aún necesitan cola persistente, pausa/reanudación/cancelación y recuperación real del proceso.
4. El TTS tiene velocidad, tono, resaltado y seguimiento, pero debe integrarse formalmente con el contenido traducido y la selección de voz por idioma.
5. La migración entre fuentes, detección de cambios y respaldo granular avanzado siguen pendientes.
6. Hace falta ampliar pruebas de rendimiento/memoria, seguridad de perfiles web, recuperación de tareas y arquitectura.

## Orden de implementación recomendado

### Fase A — Traducción fiable
1. Perfiles de proveedor/modelo con configuración independiente por libro y proveedor.
2. Almacenamiento seguro de claves mediante Android Keystore; nunca incluir claves comunes en APK o repositorio.
3. Contador persistente RPM/TPM/RPD y reinicio configurable por proveedor.
4. Cola Room/WorkManager para traducción por capítulos, con pausa, reanudación, cancelación, reintentos y estados.
5. UI de selección de capítulo/rango/pendientes/fallidos y vista del consumo de cuota.
6. Integración de traducción remota sin romper ML Kit offline.

### Fase B — Descargas robustas
1. Cola persistente Room/WorkManager y estados recuperables.
2. Cola por dominio, límites y control de concurrencia.
3. Selección de capítulos, reintentos, pausa/reanudación/cancelación.
4. Detección de nuevos/cambiados y deduplicación segura.
5. Exportación/importación de perfiles y diagnóstico de fuentes.

### Fase C — Lector y voz
1. TTS para original/traducción/ambos y voz por idioma.
2. Mini reproductor y control de reproducción de fondo.
3. Tipografías importables y mejoras de legibilidad.
4. Caché de audio opcional solo si su coste y almacenamiento lo justifican.

### Fase D — Integridad de biblioteca
1. Backup automático opcional, rotación y restauración granular.
2. Migración de fuente con conciliación de capítulos.
3. Pruebas de archivos grandes, memoria, seguridad y arquitectura.

## Reglas para no desviar KronosRead

- No convertir la biblioteca en un dashboard saturado.
- No hacer que la traducción automática consuma toda la cuota sin límites configurables.
- No añadir plugins ejecutables hasta diseñar y probar un sandbox.
- No incorporar bypass de CAPTCHA, paywall o autenticación.
- No copiar código GPL-3.0 a la base prevista Apache-2.0.
- Cada función debe tener pruebas, manejo de errores y una ruta de recuperación.
- Cada versión debe pasar CI: pruebas unitarias, compilación APK y publicación de artefacto antes de declararse instalable.
