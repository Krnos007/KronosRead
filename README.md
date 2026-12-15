# KronosRead

**Tu imperio de lectura, offline y sin límites.**  
Por **Kronos Empire**.

KronosRead es un lector Android gratuito y offline-first. Esta primera entrega `0.1.0` establece la estructura Kotlin Multiplatform y una aplicación Android inicial.

## Incluido en v0.1.0

- Proyecto Gradle con `androidApp` y `kronosread-shared`.
- Identidad visual y paquete `com.kronosempire.kronosread`.
- Importación de archivos de texto mediante el selector de documentos Android.
- Copia privada local de los archivos importados.
- Biblioteca local básica y apertura de TXT sin conexión.
- Alternancia de tema claro/oscuro.
- Workflow de GitHub Actions que genera un APK debug y lo publica como artefacto `KronosRead-debug`.

## Aún no incluido

PDF, EPUB, DOC/DOCX, base de datos Room, marcadores persistentes, progreso real de lectura, traducción, TTS, extracción web y motores de limpieza/filtros. No se muestran como terminados ni se simulan.

## Compilar en GitHub desde un teléfono

1. Crea un repositorio llamado `KronosRead` en GitHub.
2. Sube el contenido de este proyecto a la rama `main` (puedes extraer el ZIP y usar la web de GitHub para cargar los archivos).
3. Abre la pestaña **Actions** del repositorio y espera a que termine **KronosRead Android Build**.
4. Entra en la ejecución completada y descarga el artefacto **KronosRead-debug**.
5. Extrae el artefacto ZIP y abre el APK en Android. Es posible que Android solicite autorizar la instalación desde esa fuente.

## Compilación local

Requiere JDK 17, Android SDK con plataforma 36 y Gradle 8.13:

```bash
gradle --no-daemon :androidApp:assembleDebug
```

## Arquitectura

- `androidApp`: host Android, UI Compose, importación mediante Storage Access Framework y almacenamiento local inicial.
- `kronosread-shared`: núcleo Kotlin Multiplatform para modelos y lógica compartida.
- `.github/workflows/build.yml`: compilación remota del APK debug.

## Identidad técnica

- Namespace / applicationId: `com.kronosempire.kronosread`
- Módulo compartido: `kronosread-shared`
- Aplicación Android: `androidApp`
- Base de datos prevista: `kronosread.db` (se incorporará al integrar Room).

## Licencia

Este repositorio se distribuye bajo Apache License 2.0. Las dependencias y futuros modelos de IA deben conservar sus licencias y avisos propios; revisa sus términos antes de redistribuirlos.

## Actualizar el repositorio subiendo un ZIP desde el teléfono

El workflow `Import KronosRead source ZIP` permite actualizar el código sin descomprimirlo manualmente:

1. Sube un archivo `.zip` a la **raíz** del repositorio GitHub (por ejemplo, `KronosRead-Source-v0.1.0.zip`).
2. En la pestaña **Actions**, abre `Import KronosRead source ZIP`.
3. Cuando termine, el workflow habrá extraído el contenido, sobrescrito los archivos coincidentes, eliminado el ZIP y creado un commit automático.
4. Ese commit activa `KronosRead Android Build`, que intenta compilar el APK y publica el artefacto `KronosRead-debug`.

Los ZIP generados por este proyecto incluyen una carpeta exterior `KronosRead/`; el importador la elimina al extraer para colocar el contenido directamente en la raíz del repositorio. También admite ZIP sin esa carpeta exterior. Por seguridad rechaza rutas que intenten salir del repositorio y enlaces simbólicos.

**Importante:** el importador sobrescribe/añade los archivos incluidos en el ZIP, pero no elimina archivos antiguos que no estén incluidos. Sube siempre un paquete completo del proyecto. La primera vez, comprueba que en **Settings → Actions → General → Workflow permissions** esté permitido que los workflows lean y escriban en el repositorio; el workflow también declara `contents: write`.
