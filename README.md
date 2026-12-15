# KronosRead

**Tu imperio de lectura, offline y sin límites.**  
Por **Kronos Empire**.

KronosRead es un lector Android gratuito y offline-first. La versión 0.2.0 incorpora persistencia local con Room para biblioteca, progreso y marcadores.

## Incluido en v0.2.0

- Proyecto Gradle con `androidApp` y `kronosread-shared`.
- Importación y lectura local de archivos TXT.
- Base de datos Room `kronosread.db`.
- Biblioteca persistente: título, ruta privada e instante de importación.
- Guardado manual del progreso de desplazamiento.
- Restauración de la posición guardada al volver a abrir un libro.
- Marcadores persistentes por libro y navegación a su posición.
- Alternancia de tema claro/oscuro.
- GitHub Actions para generar el APK debug `KronosRead-debug`.

## Alcance técnico

Room 2.8.5 está integrado en el host Android en esta fase para mantener estable el APK mientras se prepara la abstracción multiplataforma. Los modelos de dominio compartidos continúan en `kronosread-shared`. La migración de la base de datos a `commonMain` se abordará cuando estén configurados y probados los procesadores KSP para todos los targets KMP.

## Aún no incluido

PDF, EPUB, DOC/DOCX, traducción, TTS, extracción web y motores de limpieza/filtros. No se muestran como terminados ni se simulan.

## Compilar con GitHub Actions

1. Abre **Actions** en el repositorio.
2. Espera la ejecución **KronosRead Android Build** en la rama principal o en el pull request.
3. Descarga el artefacto **KronosRead-debug**.
4. Extrae el ZIP del artefacto e instala el APK en Android.

## Arquitectura

- `androidApp`: UI Compose, importación SAF, Room y almacenamiento local.
- `kronosread-shared`: modelos y lógica Kotlin Multiplatform.
- `.github/workflows/build.yml`: compilación remota del APK.

## Identidad técnica

- Namespace / applicationId: `com.kronosempire.kronosread`
- Módulo compartido: `kronosread-shared`
- Base de datos: `kronosread.db`
- Room: 2.8.5
- Kotlin: 2.2.21
- KSP: 2.2.21-2.0.4

## Licencia

Apache License 2.0. Las dependencias conservan sus licencias y avisos propios.
