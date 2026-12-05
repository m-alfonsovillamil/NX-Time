# App Android: lo que hay que saber antes de tocarla

Kotlin y Compose. El código está en `src/main` (no hay carpeta `app/`).

## Compilar y probar

- Las tareas llevan sabor: `testDevDebugUnitTest`, `assembleDevDebug`, `lintDevDebug`. `dev` apunta a `10.0.2.2:8080` y su paquete acaba en `.dev`.
- JDK 21 (Robolectric también). Si el repositorio está en una carpeta sincronizada o con espacios, compilar el release en un worktree fuera de ella: es lo que hace `scripts/dev/publicar-app.sh`.
- Con `build/` bloqueado se borra lo que diga el error (`intermediates`, `generated`, `tmp`, `kotlin`, `test-results`, `reports`), **nunca `outputs`**.
- Los nombres de los tests van sin tildes ni eñes (ver `gradle.properties`).
- Subir el BOM de Compose puede pedir un `compileSdk` más alto: lo dice `checkDevDebugAarMetadata` al montar el APK, no el compilador. Las versiones menores se escriben `release(37) { minorApiLevel = 1 }`, y el plugin descarga la plataforma.
- Robolectric baja su runtime de Maven Central y a veces da 429 en el CI: esperar ~10 min y `gh run rerun <id> --failed`.
- Robolectric no dibuja: no ve si algo se solapa o se sale. Lo que se ve se mira en el emulador.
- `enableAccessibilityChecks` en Robolectric dejó pasar una caja de 10 dp sin etiqueta: para accesibilidad, `python scripts/dev/ui.py accesibilidad` en el emulador, comprobando antes el título de la pantalla.
- La versión debug arranca en 4-5 s: para medir rendimiento, release.
- Un cambio de rutas o de DTO va en el mismo PR que el backend y la web.

## Publicar

- `versionCode` y `versionName` en `build.gradle.kts`. `scripts/dev/publicar-app.sh` prepara AAB, APK y `mapping.txt`, pero **no publica**: publicar es con permiso explícito (`docs/DESPLIEGUE.md`).
- El certificado tiene que ser el de `assetlinks.json`, y el `mapping.txt` se guarda: sin él no se descifra un cierre de Sentry.
- Retirar versiones viejas: ADR 064.
- Ensayar un cambio de paquete exige añadir sus clientes a `google-services.json`.

## Emulador

- Manejarlo por el árbol de accesibilidad, nunca por coordenadas fijas: `scripts/dev/ui.py` (bash) o `scripts/dev/ui.ps1` (PowerShell).
- Un texto repetido: coger el último. `tocar` casa también lo que **contiene** el texto («Se pagan» coge la frase «Se pagan.») y su índice empieza en 0: después de tocar, leer la pantalla. Los `Switch` se pulsan por el borde derecho. `adb shell input text` solo admite ASCII (con tildes falla en silencio). El teclado se cierra con `keyevent 4`; dentro de un diálogo, `keyevent 66`.
- `textos` quita repetidos y lee también lo escrito en un formulario: comprobar que se ha salido de la pantalla.
- Firma distinta o versión anterior: desinstalar antes (`adb uninstall com.nxtime.app.dev`).
- Widget: mantener pulsado el escritorio → Widgets → buscar → `adb shell input draganddrop`.
- Antes de creerse un fallo, comprobar que el guion hizo lo que dice.

## Código

- **Glance (widget):** el estado se lee DENTRO de `provideContent`; fuera, una sesión viva enseña el estado viejo.
- **`EstadoVacio` nunca dentro de un `item {}`:** se desplaza por su cuenta y, dentro de un `LazyColumn`, cierra la app al dibujarse. Va fuera de la lista, con `return@ListaConRecarga`. Los tests no lo ven (Robolectric no dibuja): se abre la pantalla vacía en el emulador.
- Lo que falla al pulsar dentro de un diálogo se enseña **dentro** (`ErrorEnDialogo`), y al cerrarlo se olvida: el banner de la pantalla queda tapado por el diálogo.
- aapt2 expande las entidades XML de `strings.xml`: el nombre del producto es `&marca;`.
- Limpiar imports por nombre borra `getValue` y `setValue` (los usa `by remember`).
- `ApiErrorParser.mensajeDeRed` lo traduce todo a «no hay conexión» y oculta la causa: mirar el logcat.
- Cada authority nueva, en `Permisos.kt` con su caso en `PermisosTest`.
- El error de una acción va **fijo encima de la lista** (un `item` del `LazyColumn`, o lo primero de una `Column` con `verticalScroll`, deja de verse al bajar; con `ListaConRecarga(error, onReintentar)` sale solo), y su «Reintentar» recarga: si solo esconde el error, lo que rechazó el servidor sigue en pantalla como pendiente.

## Línea visual (ADR 057)

- La fuente de los colores es `Color.kt`. Después: `npm run tokens` en la web, y `Marca.java` y las plantillas de correo (`MarcaTest` los compara).
- Formas 8/16/20/28/36 dp. **Sora** solo en titulares y cifras. El degradado se pinta una vez en `NxTimeTheme`, con `Scaffold` transparentes. Tarjetas marfil (nunca blancas) con `elevacionDeTarjeta()`; petróleo solo en gestión.
- **No tocar `ColoresJornada`:** el color del botón dice el estado de la jornada y se ve de lejos.
- Definir los cinco `surfaceContainer*`: si no, `Card` o `Switch` cogen el morado base. Pasar `containerColor` explícito.
- Un botón tonal directamente sobre el fondo se pierde si `secondaryContainer` se parece a él: solo se ve en la app. Los pares de contraste están comprobados uno a uno; el más justo es `tertiary` sobre el final del degradado (4,84:1).
