/*
 * El bloque 'plugins' define las "herramientas" que usa el proyecto.
 */

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // Desde AGP 9 el propio plugin de Android compila Kotlin: el plugin
    // `org.jetbrains.kotlin.android` ya no se aplica (y aplicarlo es un error).
    id("com.android.application")
    // El compilador de Compose. Desde Kotlin 2.0 va como plugin propio
    // y toma la versión del propio Kotlin, así que ya no hay que
    // emparejar a mano Kotlin <-> compilador de Compose.
    id("org.jetbrains.kotlin.plugin.compose")
    // Push (Fase B5, ADR 028). Necesita google-services.json en este
    // directorio, con las DOS variantes (com.nxtime.app y com.nxtime.app.dev):
    // si falta una, el build de esa variante falla. El fichero se versiona a
    // propósito: no es secreto (va dentro del APK), y sin él nadie que clone
    // el repositorio podría compilar.
    id("com.google.gms.google-services")
}

/*
 * `android { kotlinOptions { jvmTarget = "17" } }` quedó obsoleto en
 * Kotlin 2.2. El destino de la JVM se declara ahora aquí, en la
 * extensión de Kotlin y con un tipo en vez de una cadena suelta.
 */
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

/*
 * La marca (plan P): el paquete y el dominio de la web, una sola vez. El nombre
 * que se ve está en `res/values/strings.xml` (la entidad `&marca;`). Los tres
 * los cambia `scripts/dev/cambiar-nombre.py`, y `scripts/dev/comprobar-marca.py`
 * avisa en el CI si el nombre o el dominio aparecen escritos en otro sitio.
 *
 * 🚨 El paquete es para siempre en cuanto la app esté en Google Play: con otro,
 * es otra app (ver docs/CAMBIO-DE-NOMBRE.md).
 */
val marcaPaquete = "com.nxtime.app"
val marcaHostWeb = "nxtime-web.com"
// El que enseña Ajustes en «Código fuente». GitHub redirige el nombre viejo.
val marcaRepositorio = "github.com/m-alfonsovillamil/NX-Time"

/*
 * El bloque 'android' es la configuración principal de la app.
 */

android {
    namespace = "com.nxtime.app"
    // 37.1 y no 37 a secas: Compose 1.13 (BOM 2026.11) no deja compilar
    // contra menos. `targetSdk` no cambia, así que el comportamiento tampoco.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = marcaPaquete
        minSdk = 24
        targetSdk = 36
        /*
         * Sube en CADA APK que se entrega. No es burocracia: Sentry agrupa
         * los fallos por release (`APPLICATION_ID@VERSION_NAME+VERSION_CODE`),
         * así que dos APK distintos con el mismo número mezclarían sus
         * errores y no habría forma de saber cuál los produjo.
         *
         * 2 = piloto del 12/09/2026: recuperación de contraseña, CV en
         * candidaturas, nombre y apellidos, Ajustes, huella y recordatorio.
         * 3 = 17/09/2026: calendario sin depender del idioma, confirmar el fin
         * de jornada, panel de gestión en secciones y con contadores, añadir
         * una pausa a posteriori y descargar mis datos (RGPD).
         * 4 = 17/09/2026: pedir el borrado de mis datos (RGPD) y la bandeja de
         * borrados para RRHH/ADMIN, con el registro de solicitudes recibidas
         * fuera de la app.
         * 5 = 17/09/2026: filtros por periodo en Historial y por estado, año y
         * tipo en Ausencias; tarjetas de inicio que se abren con el gráfico de
         * horas por día; aviso al gestor al trabajar en festivo o con una
         * ausencia aprobada; y varios proyectos por persona: elegir proyecto al
         * iniciar jornada, cambiarlo durante el día y repartir las horas.
         * 6 = 19/09/2026: lo que salió de la auditoría. Cerrar sesión ahora la
         * cierra también en el servidor (antes el refresh token seguía
         * valiendo 30 días), la huella ya no vuelve a saltar al girar el
         * móvil, y el saldo de vacaciones enseña los días pedidos y sin
         * aprobar, que ya descuentan de los disponibles.
         * 9 = 28/09/2026: la tarjeta de analítica del panel de empresa enlaza a
         * la analítica completa de la web («Ver el detalle», ADR 026 y W7), y
         * el texto de asignar proyecto dice la regla de verdad (ADR 017: se
         * puede estar en varios a la vez, no dos veces en el mismo).
         * 16 = 12/10/2026: registrar una empresa con una cuenta de Google o de
         * Microsoft también desde la app (ADR 044), sin contraseña ni código.
         * 17 = 12/10/2026: los tokens de la sesión se guardan cifrados con una
         * clave del almacén de claves de Android (ver CifradoDeLaSesion).
         * 18 = 17/10/2026: el registro pide aceptar las condiciones y el
         * contrato de encargo, y la empresa espera la aprobación del operador
         * (ADR 046); información legal en Ajustes; sin tráfico en claro fuera
         * del sabor dev y la tarjeta del kiosco sin capturas (plan J).
         */
        versionCode = 28
        versionName = "1.27"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // El dominio de la web: App Links (el `intent-filter` de MainActivity
        // con `${hostWeb}`) y los enlaces que la app reconoce como suyos.
        manifestPlaceholders["hostWeb"] = marcaHostWeb
        buildConfigField("String", "HOST_WEB", "\"$marcaHostWeb\"")
        buildConfigField("String", "REPOSITORIO", "\"$marcaRepositorio\"")

        /*
         * DSN de Sentry (paso 5 del piloto). Se lee igual que la URL de
         * producción: de ~/.gradle/gradle.properties, fuera del
         * repositorio. Vacío -- en el CI o en otra máquina -- la app no
         * inicializa Sentry y no envía nada (ver NxTimeApplication).
         */
        buildConfigField(
            "String", "SENTRY_DSN",
            "\"${project.findProperty("nxtime.sentry.dsn") as String? ?: ""}\""
        )
    }

    /*
     * Firma del APK de release (piloto, 09/2026).
     *
     * Sin esto el APK de release salía SIN FIRMAR y Android se niega a
     * instalarlo, así que la app nunca se había podido usar fuera del
     * emulador. El keystore y su contraseña NO están en el repositorio, que
     * es público: se leen de `~/.gradle/gradle.properties` (ver
     * docs/DESPLIEGUE.md). Si faltan -- en el CI o en otra máquina -- el
     * release sigue compilando, pero sin firmar: el CI solo construye debug
     * y no tiene por qué conocer la clave.
     *
     * Perder el keystore o la contraseña significa no poder volver a
     * actualizar la app nunca, ni con el mismo código.
     */
    val firmaRelease = (project.findProperty("nxtime.release.storeFile") as String?)?.let { ruta ->
        signingConfigs.create("release") {
            storeFile = file(ruta)
            storePassword = project.property("nxtime.release.storePassword") as String
            keyAlias = project.property("nxtime.release.keyAlias") as String
            keyPassword = project.property("nxtime.release.keyPassword") as String
        }
    }

    buildTypes {
        release {
            // Se activa la minificación (Fase 11): hasta ahora estaba a
            // false y proguard-rules.pro ni siquiera existía, aunque se
            // referenciaba aquí. Reduce el APK y ofusca el código.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = firmaRelease
        }
    }

    /*
     * Sabores de compilación (Fase 11): la URL del backend deja de estar
     * escrita a fuego en RetrofitClient.kt y pasa a BuildConfig.
     *
     *  - dev:  el emulador contra el backend local. 10.0.2.2 es la
     *          dirección con la que el emulador de Android ve el
     *          "localhost" del ordenador anfitrión; "localhost" a secas
     *          sería el propio emulador.
     *  - prod: el backend desplegado, por HTTPS.
     *
     * La URL de producción se lee de una propiedad de Gradle para no
     * fijarla en el repositorio; si no está, se usa un marcador evidente
     * en vez de una URL falsa que parezca buena.
     */
    flavorDimensions += "entorno"

    productFlavors {
        create("dev") {
            dimension = "entorno"
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            buildConfigField("String", "BASE_URL", "\"http://10.0.2.2:8080/\"")
            // La web de desarrollo (Vite) vista desde el emulador.
            buildConfigField("String", "WEB_URL", "\"http://10.0.2.2:5173/\"")
        }
        create("prod") {
            dimension = "entorno"
            val urlProduccion = (project.findProperty("nxtime.prod.url") as String?)
                ?: "https://CONFIGURA-nxtime.prod.url.invalid/"
            buildConfigField("String", "BASE_URL", "\"$urlProduccion\"")
            // La web es pública (no es un secreto como la URL del backend):
            // a ella enlazan las pantallas que en el móvil no caben (ADR 026).
            buildConfigField("String", "WEB_URL", "\"https://$marcaHostWeb/\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17

        /*
         * El "desugaring" permite usar java.time (Instant, LocalDate...)
         * por debajo de Android 8. Con minSdk 24 NO es opcional: sin
         * esto, cualquier pantalla que formatee una fecha reventaría en
         * los móviles más antiguos que la app dice soportar.
         */
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        // Necesario para los buildConfigField de los flavors: desde el
        // plugin de Android 8 hay que pedirlo explícitamente.
        buildConfig = true
    }

    /*
     * Lint no estaba configurado y el CI solo compilaba, así que nadie
     * veía sus avisos. Ahora rompe la compilación: es la red que detecta
     * textos sin traducir o contrastes malos sin tener que abrir la app.
     */
    lint {
        warningsAsErrors = false
        abortOnError = true
        checkReleaseBuilds = false
    }

    /*
     * Los tests de interfaz corren en la JVM con Robolectric (ver más abajo)
     * y necesitan los recursos de verdad: sin esto, `stringResource` no
     * encuentra ni un texto y la pantalla no se puede buscar por lo que dice.
     */
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Robolectric toca por dentro los descriptores de fichero del
                // JDK, y desde Java 17 ese paquete no se deja usar sin pedirlo:
                // sin esto, en Windows cada test muere antes de empezar con
                // «Failed to interact with raw FileDescriptor internals».
                it.jvmArgs("--add-opens=java.base/jdk.internal.access=ALL-UNNAMED")
            }
        }
    }
}

/*
 * El bloque 'dependencies' define todas las librerías que la app necesita para funcionar.
 */

dependencies {

    /*
     * Esta es la librería que hace funcionar el "desugaring"
     */
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    /*
     * Dependencias de Retrofit:
     */
    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("com.squareup.retrofit2:converter-gson:3.0.0")
    // Retrofit 3 arrastra OkHttp 4.12: la 5 se declara, para que no dependa
    // de que logging-interceptor la suba por su cuenta. OkHttp 5.5 es lo que
    // obliga a compilar contra Android 37.
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("com.squareup.okhttp3:logging-interceptor:5.5.1")

    /*
     * Gson, declarado a propósito aunque converter-gson ya lo arrastre.
     *
     * ApiErrorParser usa Gson directamente para leer el "detail" del
     * ProblemDetail, y una dependencia que se usa en el código propio
     * debe declararse: la versión transitiva de converter-gson 2.9.0 es
     * la 2.8.5, anterior a `JsonParser.parseString` (2.8.6), así que
     * heredarla en silencio hacía que ese fichero no compilara.
     */
    implementation("com.google.code.gson:gson:2.15.0")

    /*
     * Jetpack Compose. El BOM fija de una vez las versiones de todas las
     * librerías de Compose que sean compatibles entre sí, por eso las de
     * abajo van sin número.
     */
    /*
     * Hasta octubre de 2026 esto estaba clavado en el BOM 2025.11.00, el
     * último que compilaba contra `compileSdk 36` con AGP 8.x: del 2025.12
     * en adelante Compose exige AGP 9.1+ y compileSdk 37. Hecha esa
     * migración (Gradle 9, AGP 9.4, compileSdk 37), el BOM vuelve a poder
     * seguir al día.
     */
    val composeBom = platform("androidx.compose:compose-bom:2026.11.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    testImplementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    /*
     * NavigationSuiteScaffold: una sola declaración de destinos que se
     * pinta como barra inferior en móvil y como raíl lateral en tablet o
     * plegable, sin escribir dos layouts. Va en el BOM, así que sin
     * número de versión.
     */
    implementation("androidx.compose.material3:material3-adaptive-navigation-suite")
    debugImplementation("androidx.compose.ui:ui-tooling")

    /*
     * Pestañas del navegador dentro de la app, para entrar con Google o con
     * Microsoft (ADR 036). No un WebView: Google lo rechaza, y en la pestaña
     * la persona ve la dirección de la página en la que escribe su contraseña.
     */
    implementation("androidx.browser:browser:1.10.0")
    // La actividad vacía en la que `createComposeRule` monta la pantalla de
    // un test. Solo en debug: no llega al APK que se publica.
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Estas tres se quedan deliberadamente por debajo de su última
    // versión: lifecycle 2.10+, activity 1.12+ y navigation 2.10 piden
    // AGP 9.1, igual que el BOM de arriba.
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    // collectAsStateWithLifecycle: deja de recolectar el StateFlow
    // cuando la pantalla no está visible.
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    /*
     * Dependencias base de Android.
     *
     * AppCompat ya no está: con la reescritura en Compose, MainActivity
     * hereda de ComponentActivity y el tema de arranque cuelga del de la
     * plataforma, así que nada del proyecto la usaba ya.
     */
    implementation("androidx.core:core-ktx:1.19.1")

    /*
     * Sentry (paso 5 del piloto): los cierres de la app, con la misma
     * versión que el SDK del backend.
     *
     * "-core" y no "sentry-android": este último arrastra la integración
     * nativa (NDK), dos librerías .so que subían el APK de 2,5 a 6,2 MB
     * para capturar cierres de un código nativo que la app no tiene.
     */
    implementation("io.sentry:sentry-android-core:8.66.0")

    /*
     * Entrar con huella (paso 6).
     *
     * 🚨 `BiometricPrompt` exige una `FragmentActivity`, y MainActivity
     * heredaba de `ComponentActivity` porque AppCompat se quitó a
     * propósito. No es una vuelta atrás: `FragmentActivity` vive en
     * androidx.fragment -- que esta librería ya arrastra -- y **extiende
     * ComponentActivity**, así que `setContent`, el edge-to-edge y el
     * grafo de navegación siguen funcionando igual. Lo que NO se
     * recupera es AppCompat.
     *
     * Se usa la de androidx y no la `android.hardware.biometrics` de la
     * plataforma porque esta última llega en API 28 y el mínimo aquí es
     * 24: androidx cubre ese hueco con el diálogo antiguo.
     */
    implementation("androidx.biometric:biometric:1.1.0")

    /*
     * 🚨 androidx.fragment, explícito y nuevo. biometric 1.1.0 arrastra la
     * 1.2.5, y con ella MainActivity (una FragmentActivity) rechaza los
     * códigos de petición de los lanzadores de Compose
     * (rememberLauncherForActivityResult): "Can only use lower 16 bits for
     * requestCode", y la app SE CERRABA al pedir el permiso de notificaciones.
     * Lo destapó la Fase B5 al probar el push en el emulador, pero el mismo
     * lanzador era el del recordatorio de fichar, que llevaba cerrándose igual
     * desde que se escribió. Desde la 1.3.0, FragmentActivity usa el registro
     * de resultados moderno y no tiene ese límite.
     */
    implementation("androidx.fragment:fragment-ktx:1.9.1")

    /*
     * Recordatorio de fichar (paso 7).
     *
     * WorkManager y no AlarmManager: el aviso no necesita puntualidad al
     * segundo -- si llega cinco minutos tarde da igual --, y a cambio
     * sobrevive a reinicios del móvil y respeta la batería. AlarmManager
     * exacto pediría permiso aparte desde Android 12 para una precisión
     * que aquí no aporta nada.
     */
    implementation("androidx.work:work-runtime-ktx:2.12.0")

    /*
     * El widget de la jornada (plan P12) con Glance: se escribe en Compose y
     * Glance lo traduce a las RemoteViews que pide la pantalla de inicio. Sin
     * código nativo (comprobar-16kb.py lo vigila en cada release).
     */
    implementation("androidx.glance:glance-appwidget:1.1.1")

    // Push (Fase B5): solo mensajería. Ni Analytics ni nada más de Firebase:
    // la consola lo ofrece, y medir a la plantilla pediría su consentimiento.
    implementation(platform("com.google.firebase:firebase-bom:35.2.0"))
    implementation("com.google.firebase:firebase-messaging")

    // La tarjeta del kiosco (ADR 033): el QR se dibuja aquí a partir de su
    // código, con el núcleo de ZXing, el mismo que usa el backend. Sin cámara
    // ni lector: la app solo lo ENSEÑA, lo lee la tablet. Apache 2.0.
    implementation("com.google.zxing:core:3.5.4")

    /*
     * NO se añade androidx.security:security-crypto. Llegó a estar aquí
     * "para cifrar el almacén de sesión", pero **nada lo usaba**: una
     * dependencia que no se llama no cifra nada, y su comentario prometía
     * una protección inexistente. Si algún día se cifra de verdad, entra
     * con el código que la use, no antes.
     */

    /*
     * Tests unitarios (JVM, sin emulador). JUnit 4 y no 5 porque es lo
     * que trae de serie el plugin de Android; JUnit 5 necesitaría un
     * plugin de terceros para tan poca ganancia aquí.
     */
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito.kotlin:mockito-kotlin:6.4.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    // Turbine: para afirmar sobre lo que va emitiendo un StateFlow.
    testImplementation("app.cash.turbine:turbine:1.2.1")
    testImplementation("androidx.arch.core:core-testing:2.2.0")

    /*
     * Tests de interfaz sin emulador (octubre de 2026).
     *
     * Hasta aquí la interfaz no la cubría ningún test: los de arriba prueban
     * los ViewModel, y que la pantalla enseñe lo que el ViewModel dice se
     * comprobaba a mano en el emulador. Así se escapó la 1.11, que se quedaba
     * en «Mi jornada» con la sesión caducada.
     *
     * Robolectric y no `androidTest`: corre en la JVM, dentro del
     * `testDevDebugUnitTest` que el CI ya ejecuta, sin levantar un emulador
     * en cada PR. A cambio no pinta de verdad (no vale para ver si algo se
     * solapa); para eso siguen estando las capturas.
     */
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    // En la app, WorkManager lo arranca androidx.startup al crearse el
    // proceso; en un test de Robolectric no hay tal arranque, y cerrar la
    // sesión (que cancela el recordatorio de fichar) lo encontraba sin iniciar.
    testImplementation("androidx.work:work-testing:2.12.0")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}