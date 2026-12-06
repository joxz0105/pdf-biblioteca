# Fase 1 — Base y visor básico: Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que GitHub Actions compile un APK firmado de "PDF Biblioteca". La app abre un PDF (desde un selector de archivos o con "Abrir con" desde otra app) y lo muestra con desplazamiento vertical continuo, zoom con dos dedos y zoom con doble toque.

**Architecture:** Una sola Activity con Jetpack Compose. El paquete `viewer` contiene:
- Lógica pura y testeable en la JVM: `RenderMath` y `SizedLruCache`.
- `PdfSession`: envuelve el `PdfRenderer` del sistema en un único hilo de render.
- `ViewerViewModel`: dueño de la sesión y del caché de bitmaps.
- `ViewerScreen`: la UI con los gestos.

No hay herramientas de Android en la PC. Todo se compila y se prueba en GitHub Actions.

**Tech Stack:** Kotlin 2.1.0, AGP 8.7.3, Gradle 8.11.1 (instalado por `gradle/actions/setup-gradle`, sin wrapper), Compose BOM 2024.12.01, Material 3, JUnit 4.

Spec: `docs/superpowers/specs/2026-12-06-pdf-biblioteca-design.md`

## Global Constraints

- Paquete y applicationId: `app.pdfbiblioteca`. Nombre visible: `PDF Biblioteca`.
- `minSdk = 33`, `compileSdk = 35`, `targetSdk = 35`, JVM target 17.
- Versiones fijas, exactamente las de `gradle/libs.versions.toml` de la Tarea 1. No se actualizan.
- **No hay Gradle wrapper** (no se commitea `gradlew` ni `gradle-wrapper.jar`). CI usa `gradle` instalado por `gradle/actions/setup-gradle@v4` con `gradle-version: 8.11.1`.
- **Se compila en la PC** (GitHub Actions está bloqueado en esta cuenta por facturación). El SDK está en `D:\Android\sdk` y Gradle en `D:\Android\gradle-8.11.1`. Comando de verificación, desde Git Bash en la raíz del repo:
  `ANDROID_HOME='D:\Android\sdk' GRADLE_USER_HOME='D:\Android\gradle-home' /d/Android/gradle-8.11.1/bin/gradle testDebugUnitTest assembleRelease --console=plain`
  Si falla, se lee el error, se corrige y se repite hasta que salga verde. Después del commit se hace `git push` (como respaldo; el workflow de CI no corre). `local.properties`, `keystore/` y `keystore.properties` ya existen localmente y están en `.gitignore`.
- Donde un paso del plan diga "Push y verificar/confirmar" con `gh run watch`, ejecuta en su lugar el comando de verificación local y luego `git push`.
- Firma: el repositorio es **público**. La clave vive solo en los secretos de GitHub (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`). El paso "Preparar firma" del workflow crea `keystore/release.jks` y `keystore.properties` en CI; ambos están en `.gitignore`. **Nunca se commitea una clave ni una contraseña, y no se modifica el paso "Preparar firma".**
- Textos de UI en español.
- Material You: `dynamicLightColorScheme` / `dynamicDarkColorScheme` según el sistema.
- `PdfRenderer` solo se usa desde el hilo único de `PdfSession`.
- Commits pequeños, con mensaje en formato `tipo: descripción`. Todos terminan con la línea:
  `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`

## Estructura de archivos

```
.gitignore
settings.gradle.kts
build.gradle.kts
gradle.properties
gradle/libs.versions.toml
keystore.properties                      (ya existe)
keystore/release.jks                     (ya existe)
.github/workflows/build.yml
app/build.gradle.kts
app/proguard-rules.pro
app/src/main/AndroidManifest.xml
app/src/main/res/values/strings.xml
app/src/main/res/values/colors.xml
app/src/main/res/values/themes.xml
app/src/main/res/values-night/themes.xml
app/src/main/res/drawable/ic_launcher_foreground.xml
app/src/main/res/mipmap-anydpi/ic_launcher.xml
app/src/main/java/app/pdfbiblioteca/MainActivity.kt
app/src/main/java/app/pdfbiblioteca/ui/theme/Theme.kt
app/src/main/java/app/pdfbiblioteca/ui/HomeScreen.kt
app/src/main/java/app/pdfbiblioteca/viewer/RenderMath.kt
app/src/main/java/app/pdfbiblioteca/viewer/SizedLruCache.kt
app/src/main/java/app/pdfbiblioteca/viewer/PdfSession.kt
app/src/main/java/app/pdfbiblioteca/viewer/ViewerViewModel.kt
app/src/main/java/app/pdfbiblioteca/viewer/ViewerScreen.kt
app/src/test/java/app/pdfbiblioteca/viewer/RenderMathTest.kt
app/src/test/java/app/pdfbiblioteca/viewer/SizedLruCacheTest.kt
```

---

### Tarea 1: Proyecto, tema, CI y APK firmado

Entregable: un push a `main` deja CI en verde y publica un GitHub Release `build-N` con `app-release.apk`. La app instalada muestra "PDF Biblioteca".

**Files:**
- Create: todos los archivos de configuración de la lista, más `MainActivity.kt` (versión mínima) y `Theme.kt`.

**Interfaces:**
- Produces: `@Composable fun PdfBibliotecaTheme(content: @Composable () -> Unit)` en `app.pdfbiblioteca.ui.theme`.

- [ ] **Paso 1: `.gitignore`**

```
.gradle/
build/
app/build/
local.properties
.idea/
*.iml
.DS_Store
captures/
.cxx/
.kotlin/
```

- [ ] **Paso 2: `settings.gradle.kts`**

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "PDFBiblioteca"
include(":app")
```

- [ ] **Paso 3: `build.gradle.kts` (raíz)**

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
```

- [ ] **Paso 4: `gradle.properties`**

```properties
org.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8
android.useAndroidX=true
android.nonTransitiveRClass=true
kotlin.code.style=official
```

- [ ] **Paso 5: `gradle/libs.versions.toml`**

```toml
[versions]
agp = "8.7.3"
kotlin = "2.1.0"
coreKtx = "1.15.0"
activityCompose = "1.9.3"
lifecycle = "2.8.7"
composeBom = "2024.12.01"
coroutines = "1.9.0"
junit = "4.13.2"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-lifecycle-runtime-compose = { group = "androidx.lifecycle", name = "lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-compose-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3" }
kotlinx-coroutines-android = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-android", version.ref = "coroutines" }
junit = { group = "junit", name = "junit", version.ref = "junit" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
```

- [ ] **Paso 6: `app/build.gradle.kts`**

```kotlin
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val runNumber = System.getenv("GITHUB_RUN_NUMBER") ?: "1"

android {
    namespace = "app.pdfbiblioteca"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.pdfbiblioteca"
        minSdk = 33
        targetSdk = 35
        versionCode = runNumber.toInt()
        versionName = "0.1.$runNumber"
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file(keystoreProps.getProperty("storeFile", "keystore/release.jks"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
```

- [ ] **Paso 7: `app/proguard-rules.pro`**

```
# Sin reglas extra: PdfRenderer es parte del framework.
```

- [ ] **Paso 8: Recursos**

`app/src/main/res/values/strings.xml`:
```xml
<resources>
    <string name="app_name">PDF Biblioteca</string>
</resources>
```

`app/src/main/res/values/colors.xml`:
```xml
<resources>
    <color name="ic_launcher_background">#D32F2F</color>
</resources>
```

`app/src/main/res/values/themes.xml`:
```xml
<resources>
    <style name="Theme.PDFBiblioteca" parent="android:Theme.Material.Light.NoActionBar">
        <item name="android:windowBackground">@android:color/white</item>
    </style>
</resources>
```

`app/src/main/res/values-night/themes.xml`:
```xml
<resources>
    <style name="Theme.PDFBiblioteca" parent="android:Theme.Material.NoActionBar">
        <item name="android:windowBackground">@android:color/black</item>
    </style>
</resources>
```

`app/src/main/res/drawable/ic_launcher_foreground.xml`:
```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:fillColor="#FFFFFF" android:pathData="M38,30 L62,30 L72,40 L72,78 L38,78 Z" />
    <path android:fillColor="#8E1B1B" android:pathData="M62,30 L62,40 L72,40 Z" />
    <path android:fillColor="#D32F2F" android:pathData="M44,52 L66,52 L66,56 L44,56 Z M44,60 L66,60 L66,64 L44,64 Z M44,68 L58,68 L58,72 L44,72 Z" />
</vector>
```

`app/src/main/res/mipmap-anydpi/ic_launcher.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
```

- [ ] **Paso 9: `app/src/main/AndroidManifest.xml`**

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <application
        android:icon="@mipmap/ic_launcher"
        android:roundIcon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@style/Theme.PDFBiblioteca">

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:launchMode="singleTop">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

- [ ] **Paso 10: `ui/theme/Theme.kt`**

```kotlin
package app.pdfbiblioteca.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
fun PdfBibliotecaTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = scheme, content = content)
}
```

- [ ] **Paso 11: `MainActivity.kt` (versión mínima; la Tarea 4 la reemplaza)**

```kotlin
package app.pdfbiblioteca

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.pdfbiblioteca.ui.theme.PdfBibliotecaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PdfBibliotecaTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("PDF Biblioteca", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            }
        }
    }
}
```

- [ ] **Paso 12: `.github/workflows/build.yml`**

```yaml
name: Build

on:
  push:
    branches: [main]
  workflow_dispatch:

concurrency:
  group: build-${{ github.ref }}
  cancel-in-progress: true

permissions:
  contents: write

jobs:
  build:
    runs-on: ubuntu-latest
    timeout-minutes: 30
    steps:
      - uses: actions/checkout@v4

      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'

      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.11.1'

      - name: Pruebas y APK
        run: gradle testDebugUnitTest assembleRelease --stacktrace

      - name: Publicar APK
        uses: softprops/action-gh-release@v2
        with:
          tag_name: build-${{ github.run_number }}
          name: PDF Biblioteca build ${{ github.run_number }}
          body: "Commit ${{ github.sha }}"
          files: app/build/outputs/apk/release/app-release.apk
          make_latest: true
```

- [ ] **Paso 13: Push y verificación**

```powershell
git add -A
git commit -m "build: proyecto base, tema Material You y CI con APK firmado"
git push
gh run watch --exit-status
```
Esperado: el run termina en verde. Luego `gh release view --json assets` lista `app-release.apk`. Si falla, usa `gh run view --log-failed`, corrige y repite.

---

### Tarea 2: `RenderMath` y `SizedLruCache` (lógica pura, TDD)

**Files:**
- Create: `app/src/main/java/app/pdfbiblioteca/viewer/RenderMath.kt`
- Create: `app/src/main/java/app/pdfbiblioteca/viewer/SizedLruCache.kt`
- Test: `app/src/test/java/app/pdfbiblioteca/viewer/RenderMathTest.kt`
- Test: `app/src/test/java/app/pdfbiblioteca/viewer/SizedLruCacheTest.kt`

**Interfaces:**
- Produces:
  - `object RenderMath` con:
    - `MIN_SCALE = 1f`, `MAX_SCALE = 5f`, `MAX_BITMAP_PIXELS = 12_000_000L`
    - `zoomBucket(scale: Float): Int` → 1, 2 o 3
    - `prefetchRange(firstVisible: Int, lastVisible: Int, pageCount: Int, margin: Int = 2): IntRange`
    - `renderSize(pageWidth: Int, pageHeight: Int, targetWidthPx: Int): RenderSize`
    - `clampScale(scale: Float): Float`
    - `clampOffsetX(offsetX: Float, scale: Float, viewportWidth: Float): Float`
  - `data class RenderSize(val width: Int, val height: Int)`
  - `class SizedLruCache<K : Any, V : Any>(maxSize: Long, sizeOf: (V) -> Long)` con `get(key): V?`, `put(key, value)`, `containsKey(key): Boolean`, `trimTo(target: Long)`, `clear()`, `val size: Long`

- [ ] **Paso 1: Escribir las pruebas que fallan**

`RenderMathTest.kt`:
```kotlin
package app.pdfbiblioteca.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RenderMathTest {

    @Test fun zoomBucket_limites() {
        assertEquals(1, RenderMath.zoomBucket(1f))
        assertEquals(1, RenderMath.zoomBucket(1.25f))
        assertEquals(2, RenderMath.zoomBucket(1.3f))
        assertEquals(2, RenderMath.zoomBucket(2.25f))
        assertEquals(3, RenderMath.zoomBucket(2.3f))
        assertEquals(3, RenderMath.zoomBucket(5f))
    }

    @Test fun prefetchRange_casos() {
        assertEquals(0..3, RenderMath.prefetchRange(0, 1, 10))
        assertEquals(3..8, RenderMath.prefetchRange(5, 6, 10))
        assertEquals(6..9, RenderMath.prefetchRange(8, 9, 10))
        assertTrue(RenderMath.prefetchRange(0, 0, 0).isEmpty())
        assertTrue(RenderMath.prefetchRange(3, 2, 10).isEmpty())
    }

    @Test fun renderSize_cartaAncho1080() {
        assertEquals(RenderSize(1080, 1398), RenderMath.renderSize(612, 792, 1080))
    }

    @Test fun renderSize_respetaLimiteDePixeles() {
        val s = RenderMath.renderSize(612, 792, 10_000)
        assertTrue(s.width.toLong() * s.height <= RenderMath.MAX_BITMAP_PIXELS)
        val aspect = s.width.toDouble() / s.height
        assertTrue(abs(aspect - 612.0 / 792.0) < 0.01)
    }

    @Test fun clampScale_rango() {
        assertEquals(1f, RenderMath.clampScale(0.5f), 0f)
        assertEquals(5f, RenderMath.clampScale(10f), 0f)
        assertEquals(2f, RenderMath.clampScale(2f), 0f)
    }

    @Test fun clampOffsetX_rango() {
        assertEquals(-500f, RenderMath.clampOffsetX(-500f, 2f, 1000f), 0f)
        assertEquals(-1000f, RenderMath.clampOffsetX(-1500f, 2f, 1000f), 0f)
        assertEquals(0f, RenderMath.clampOffsetX(100f, 2f, 1000f), 0f)
        assertEquals(0f, RenderMath.clampOffsetX(-300f, 1f, 1000f), 0f)
    }
}
```

`SizedLruCacheTest.kt`:
```kotlin
package app.pdfbiblioteca.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SizedLruCacheTest {

    private fun cache(max: Long) = SizedLruCache<String, String>(max) { it.length.toLong() }

    @Test fun putYGet() {
        val c = cache(10)
        c.put("a", "123")
        assertEquals("123", c.get("a"))
        assertEquals(3L, c.size)
    }

    @Test fun expulsaElMenosUsado() {
        val c = cache(6)
        c.put("a", "111")
        c.put("b", "222")
        c.get("a")           // "a" pasa a ser el más reciente
        c.put("c", "333")    // tamaño 9 > 6: sale "b"
        assertTrue(c.containsKey("a"))
        assertFalse(c.containsKey("b"))
        assertTrue(c.containsKey("c"))
        assertEquals(6L, c.size)
    }

    @Test fun reemplazarAjustaTamano() {
        val c = cache(10)
        c.put("a", "12345")
        c.put("a", "12")
        assertEquals(2L, c.size)
    }

    @Test fun trimToYClear() {
        val c = cache(10)
        c.put("a", "111")
        c.put("b", "222")
        c.trimTo(3)
        assertNull(c.get("a"))
        assertEquals("222", c.get("b"))
        c.clear()
        assertEquals(0L, c.size)
        assertNull(c.get("b"))
    }
}
```

- [ ] **Paso 2: Push y confirmar que falla**

```powershell
git add app/src/test
git commit -m "test: pruebas de RenderMath y SizedLruCache"
git push
gh run watch --exit-status
```
Esperado: FALLA en la compilación de pruebas (`Unresolved reference: RenderMath` / `SizedLruCache`).

- [ ] **Paso 3: Implementar `RenderMath.kt`**

```kotlin
package app.pdfbiblioteca.viewer

import kotlin.math.sqrt

data class RenderSize(val width: Int, val height: Int)

object RenderMath {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 5f
    const val MAX_BITMAP_PIXELS = 12_000_000L

    /** Resolución de render según el zoom: 1x, 2x o 3x del ancho de pantalla. */
    fun zoomBucket(scale: Float): Int = when {
        scale <= 1.25f -> 1
        scale <= 2.25f -> 2
        else -> 3
    }

    /** Páginas visibles más [margin] a cada lado, dentro de [0, pageCount). */
    fun prefetchRange(firstVisible: Int, lastVisible: Int, pageCount: Int, margin: Int = 2): IntRange {
        if (pageCount <= 0 || lastVisible < firstVisible) return IntRange.EMPTY
        val start = (firstVisible - margin).coerceAtLeast(0)
        val end = (lastVisible + margin).coerceAtMost(pageCount - 1)
        return if (start > end) IntRange.EMPTY else start..end
    }

    /** Tamaño en píxeles para una página (en puntos PDF) con ancho objetivo, con tope de píxeles y misma proporción. */
    fun renderSize(pageWidth: Int, pageHeight: Int, targetWidthPx: Int): RenderSize {
        require(pageWidth > 0 && pageHeight > 0 && targetWidthPx > 0)
        var w = targetWidthPx.toLong()
        var h = (w * pageHeight + pageWidth / 2) / pageWidth
        if (w * h > MAX_BITMAP_PIXELS) {
            val factor = sqrt(MAX_BITMAP_PIXELS.toDouble() / (w * h))
            w = (w * factor).toLong()
            h = (h * factor).toLong()
        }
        return RenderSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
    }

    fun clampScale(scale: Float): Float = scale.coerceIn(MIN_SCALE, MAX_SCALE)

    /** Contenido escalado desde el borde izquierdo: el desplazamiento X válido es [ancho*(1-scale), 0]. */
    fun clampOffsetX(offsetX: Float, scale: Float, viewportWidth: Float): Float {
        val min = viewportWidth * (1f - scale)
        return offsetX.coerceIn(min, 0f)
    }
}
```

- [ ] **Paso 4: Implementar `SizedLruCache.kt`**

```kotlin
package app.pdfbiblioteca.viewer

/** LRU limitado por tamaño total (p. ej. bytes de bitmaps). Thread-safe. */
class SizedLruCache<K : Any, V : Any>(
    private val maxSize: Long,
    private val sizeOf: (V) -> Long,
) {
    private val map = LinkedHashMap<K, V>(16, 0.75f, true)

    var size: Long = 0
        private set

    @Synchronized fun get(key: K): V? = map[key]

    @Synchronized fun containsKey(key: K): Boolean = map.containsKey(key)

    @Synchronized fun put(key: K, value: V) {
        map.put(key, value)?.let { size -= sizeOf(it) }
        size += sizeOf(value)
        trimTo(maxSize)
    }

    @Synchronized fun trimTo(target: Long) {
        val it = map.entries.iterator()
        while (size > target && it.hasNext()) {
            val e = it.next()
            size -= sizeOf(e.value)
            it.remove()
        }
    }

    @Synchronized fun clear() {
        map.clear()
        size = 0
    }
}
```

- [ ] **Paso 5: Push y confirmar que pasa**

```powershell
git add app/src/main/java/app/pdfbiblioteca/viewer
git commit -m "feat: RenderMath y SizedLruCache"
git push
gh run watch --exit-status
```
Esperado: CI en verde con las 10 pruebas pasando.

---

### Tarea 3: `PdfSession` y `ViewerViewModel`

Solo usan el framework de Android, así que no tienen pruebas JVM. La verificación es que CI compile, más la prueba manual al final de la Tarea 4.

**Files:**
- Create: `app/src/main/java/app/pdfbiblioteca/viewer/PdfSession.kt`
- Create: `app/src/main/java/app/pdfbiblioteca/viewer/ViewerViewModel.kt`

**Interfaces:**
- Consumes: `RenderMath.renderSize`, `SizedLruCache` (Tarea 2).
- Produces:
  - `enum class OpenError { NotFound, PasswordProtected, Corrupt, Unknown }` con `val OpenError.userMessage: String`
  - `sealed interface OpenResult { data class Success(val session: PdfSession); data class Failure(val error: OpenError) }`
  - `data class PageSize(val width: Int, val height: Int)`
  - `class PdfSession : Closeable` con `val pageCount: Int`, `fun knownPageSize(index: Int): PageSize`, `suspend fun render(index: Int, targetWidthPx: Int): Bitmap`, `companion suspend fun open(context: Context, uri: Uri): OpenResult`
  - `class ViewerViewModel(app: Application) : AndroidViewModel` con `val state: StateFlow<ViewerState>`, `fun open(uri: Uri)`, `fun close()`, `fun cachedBitmap(index: Int, widthPx: Int): Bitmap?`, `suspend fun pageBitmap(index: Int, widthPx: Int): Bitmap?`
  - `sealed interface ViewerState { Idle; Loading; Ready(val session: PdfSession); Error(val error: OpenError) }`

- [ ] **Paso 1: `PdfSession.kt`**

```kotlin
package app.pdfbiblioteca.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

enum class OpenError { NotFound, PasswordProtected, Corrupt, Unknown }

val OpenError.userMessage: String
    get() = when (this) {
        OpenError.NotFound -> "No se encontró el archivo o no hay permiso para abrirlo."
        OpenError.PasswordProtected -> "Este PDF está protegido con contraseña. Aún no se pueden abrir PDFs protegidos."
        OpenError.Corrupt -> "No se puede abrir este PDF: el archivo está dañado o no es un PDF válido."
        OpenError.Unknown -> "Ocurrió un error inesperado al abrir el PDF."
    }

sealed interface OpenResult {
    data class Success(val session: PdfSession) : OpenResult
    data class Failure(val error: OpenError) : OpenResult
}

data class PageSize(val width: Int, val height: Int)

/** Un PDF abierto. Todo acceso a PdfRenderer ocurre en un único hilo dedicado. */
class PdfSession private constructor(
    private val fd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    private val executor: ExecutorService,
    private val defaultPageSize: PageSize,
) : Closeable {

    private val dispatcher = executor.asCoroutineDispatcher()
    val pageCount: Int = renderer.pageCount
    private val sizes = arrayOfNulls<PageSize>(pageCount).also { it[0] = defaultPageSize }

    @Volatile private var closed = false

    /** Tamaño conocido de la página; si aún no se ha renderizado, el de la primera página. */
    fun knownPageSize(index: Int): PageSize = sizes[index] ?: defaultPageSize

    suspend fun render(index: Int, targetWidthPx: Int): Bitmap = withContext(dispatcher) {
        check(!closed) { "Sesión cerrada" }
        renderer.openPage(index).use { page ->
            sizes[index] = PageSize(page.width, page.height)
            val rs = RenderMath.renderSize(page.width, page.height, targetWidthPx)
            val bmp = Bitmap.createBitmap(rs.width, rs.height, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        executor.execute {
            runCatching { renderer.close() }
            runCatching { fd.close() }
        }
        executor.shutdown()
    }

    companion object {
        suspend fun open(context: Context, uri: Uri): OpenResult = withContext(Dispatchers.IO) {
            val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "pdf-render") }
            val fd = try {
                context.contentResolver.openFileDescriptor(uri, "r")
            } catch (e: FileNotFoundException) {
                null
            } catch (e: SecurityException) {
                null
            }
            if (fd == null) {
                executor.shutdown()
                return@withContext OpenResult.Failure(OpenError.NotFound)
            }
            val result = withContext(executor.asCoroutineDispatcher()) {
                try {
                    val renderer = PdfRenderer(fd)
                    if (renderer.pageCount == 0) {
                        renderer.close()
                        fd.close()
                        OpenResult.Failure(OpenError.Corrupt)
                    } else {
                        val first = renderer.openPage(0).use { PageSize(it.width, it.height) }
                        OpenResult.Success(PdfSession(fd, renderer, executor, first))
                    }
                } catch (e: SecurityException) {
                    runCatching { fd.close() }
                    OpenResult.Failure(OpenError.PasswordProtected)
                } catch (e: IOException) {
                    runCatching { fd.close() }
                    OpenResult.Failure(OpenError.Corrupt)
                } catch (e: Exception) {
                    runCatching { fd.close() }
                    OpenResult.Failure(OpenError.Unknown)
                }
            }
            if (result is OpenResult.Failure) executor.shutdown()
            result
        }
    }
}
```

- [ ] **Paso 2: `ViewerViewModel.kt`**

```kotlin
package app.pdfbiblioteca.viewer

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ViewerState {
    data object Idle : ViewerState
    data object Loading : ViewerState
    data class Ready(val session: PdfSession) : ViewerState
    data class Error(val error: OpenError) : ViewerState
}

private data class PageKey(val index: Int, val widthPx: Int)

class ViewerViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow<ViewerState>(ViewerState.Idle)
    val state: StateFlow<ViewerState> = _state.asStateFlow()

    private val cache = SizedLruCache<PageKey, Bitmap>(Runtime.getRuntime().maxMemory() / 4) {
        it.allocationByteCount.toLong()
    }

    private var currentUri: Uri? = null
    private var openJob: Job? = null

    @Suppress("DEPRECATION")
    private val memoryCallbacks = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) {
            if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) cache.clear()
            else cache.trimTo(cache.size / 2)
        }
        override fun onConfigurationChanged(newConfig: Configuration) = Unit
        override fun onLowMemory() = cache.clear()
    }

    init {
        app.registerComponentCallbacks(memoryCallbacks)
    }

    fun open(uri: Uri) {
        if (uri == currentUri) return
        closeCurrent()
        currentUri = uri
        _state.value = ViewerState.Loading
        openJob = viewModelScope.launch {
            val result = withContext(NonCancellable) { PdfSession.open(getApplication(), uri) }
            if (!isActive || currentUri != uri) {
                (result as? OpenResult.Success)?.session?.close()
                return@launch
            }
            _state.value = when (result) {
                is OpenResult.Success -> ViewerState.Ready(result.session)
                is OpenResult.Failure -> ViewerState.Error(result.error)
            }
        }
    }

    fun close() {
        closeCurrent()
        _state.value = ViewerState.Idle
    }

    fun cachedBitmap(index: Int, widthPx: Int): Bitmap? = cache.get(PageKey(index, widthPx))

    suspend fun pageBitmap(index: Int, widthPx: Int): Bitmap? {
        val key = PageKey(index, widthPx)
        cache.get(key)?.let { return it }
        val session = (state.value as? ViewerState.Ready)?.session ?: return null
        return try {
            session.render(index, widthPx).also { cache.put(key, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun closeCurrent() {
        openJob?.cancel()
        openJob = null
        currentUri = null
        (state.value as? ViewerState.Ready)?.session?.close()
        cache.clear()
    }

    override fun onCleared() {
        closeCurrent()
        getApplication<Application>().unregisterComponentCallbacks(memoryCallbacks)
    }
}
```

- [ ] **Paso 3: Push y verificar que compila**

```powershell
git add app/src/main/java/app/pdfbiblioteca/viewer
git commit -m "feat: PdfSession con hilo de render y ViewerViewModel con caché"
git push
gh run watch --exit-status
```
Esperado: CI en verde.

---

### Tarea 4: Pantallas del visor e inicio, y "Abrir con"

**Files:**
- Create: `app/src/main/java/app/pdfbiblioteca/viewer/ViewerScreen.kt`
- Create: `app/src/main/java/app/pdfbiblioteca/ui/HomeScreen.kt`
- Modify: `app/src/main/java/app/pdfbiblioteca/MainActivity.kt` (reemplazo completo)
- Modify: `app/src/main/AndroidManifest.xml` (agregar `intent-filter` VIEW)

**Interfaces:**
- Consumes: `ViewerViewModel`, `ViewerState`, `PdfSession`, `OpenError.userMessage`, `RenderMath` (Tareas 2 y 3); `PdfBibliotecaTheme` (Tarea 1).
- Produces: `@Composable fun ViewerScreen(uri: Uri, onBack: () -> Unit)`, `@Composable fun HomeScreen(onOpen: (Uri) -> Unit)`.

- [ ] **Paso 1: `ViewerScreen.kt`**

Gestos:
- El controlador propio lee los eventos en `PointerEventPass.Initial`, antes que `LazyColumn`.
- Con 2 o más dedos hace zoom y desplazamiento, y consume el evento.
- Con 1 dedo, solo cuando hay zoom y el movimiento es más horizontal que vertical, desplaza en X y consume.
- En cualquier otro caso no consume nada y `LazyColumn` hace el scroll vertical.
- El zoom se aplica con `graphicsLayer` (origen arriba a la izquierda). El ancla vertical se ajusta con `listState.dispatchRawDelta`.

```kotlin
package app.pdfbiblioteca.viewer

import android.app.Application
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

@Composable
fun ViewerScreen(uri: Uri, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val vm: ViewerViewModel = viewModel { ViewerViewModel(app) }
    LaunchedEffect(uri) { vm.open(uri) }
    val back = {
        vm.close()
        onBack()
    }
    BackHandler(onBack = back)

    val state by vm.state.collectAsStateWithLifecycle()
    when (val s = state) {
        ViewerState.Idle, ViewerState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is ViewerState.Error -> ErrorView(s.error, back)
        is ViewerState.Ready -> PdfPages(vm, s.session)
    }
}

@Composable
private fun ErrorView(error: OpenError, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(error.userMessage, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onBack) { Text("Volver") }
    }
}

@Composable
private fun PdfPages(vm: ViewerViewModel, session: PdfSession) {
    val listState = remember(session) { LazyListState() }
    var scale by remember(session) { mutableFloatStateOf(1f) }
    var offsetX by remember(session) { mutableFloatStateOf(0f) }
    val bucket by remember(session) { derivedStateOf { RenderMath.zoomBucket(scale) } }
    val bars = WindowInsets.systemBars.asPaddingValues()

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        val viewportWidthPx = constraints.maxWidth
        val viewportW = viewportWidthPx.toFloat()
        val renderWidth = viewportWidthPx * bucket

        fun applyZoom(zoom: Float, centroid: Offset, pan: Offset) {
            val old = scale
            val new = RenderMath.clampScale(old * zoom)
            val actual = new / old
            offsetX = RenderMath.clampOffsetX(centroid.x - (centroid.x - offsetX) * actual + pan.x, new, viewportW)
            val dy = centroid.y / old - centroid.y / new - pan.y / new
            scale = new
            listState.dispatchRawDelta(dy)
        }

        LaunchedEffect(session, viewportWidthPx) {
            snapshotFlow {
                val items = listState.layoutInfo.visibleItemsInfo
                (items.firstOrNull()?.index ?: 0) to (items.lastOrNull()?.index ?: 0)
            }
                .distinctUntilChanged()
                .collectLatest { (first, last) ->
                    for (i in RenderMath.prefetchRange(first, last, session.pageCount)) {
                        if (i < first || i > last) vm.pageBitmap(i, viewportWidthPx)
                    }
                }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(session, viewportWidthPx) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.count { it.pressed }
                            if (pressed >= 2) {
                                applyZoom(event.calculateZoom(), event.calculateCentroid(useCurrent = true), event.calculatePan())
                                event.changes.forEach { it.consume() }
                            } else if (scale > 1f) {
                                val pan = event.calculatePan()
                                if (abs(pan.x) > abs(pan.y)) {
                                    offsetX = RenderMath.clampOffsetX(offsetX + pan.x, scale, viewportW)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(session, viewportWidthPx) {
                    detectTapGestures(onDoubleTap = { pos ->
                        val target = if (scale > 1f) 1f else 2.5f
                        applyZoom(target / scale, pos, Offset.Zero)
                    })
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                    transformOrigin = TransformOrigin(0f, 0f)
                },
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(
                top = bars.calculateTopPadding() + 8.dp,
                bottom = bars.calculateBottomPadding() + 8.dp,
            ),
        ) {
            items(count = session.pageCount, key = { it }) { index ->
                PageItem(vm, session, index, renderWidth)
            }
        }

        val currentPage by remember(session) { derivedStateOf { listState.firstVisibleItemIndex + 1 } }
        Text(
            text = "$currentPage / ${session.pageCount}",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun PageItem(vm: ViewerViewModel, session: PdfSession, index: Int, renderWidth: Int) {
    var bitmap by remember(session, index) { mutableStateOf(vm.cachedBitmap(index, renderWidth)) }
    LaunchedEffect(session, index, renderWidth) {
        vm.pageBitmap(index, renderWidth)?.let { bitmap = it }
    }
    val bmp = bitmap
    val aspect = if (bmp != null) {
        bmp.width.toFloat() / bmp.height
    } else {
        val s = session.knownPageSize(index)
        s.width.toFloat() / s.height
    }
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .background(Color.White)
    ) {
        if (bmp != null) {
            val image = remember(bmp) { bmp.asImageBitmap() }
            Image(
                bitmap = image,
                contentDescription = "Página ${index + 1}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
```

- [ ] **Paso 2: `ui/HomeScreen.kt`**

```kotlin
package app.pdfbiblioteca.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun HomeScreen(onOpen: (Uri) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpen(uri)
    }
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("PDF Biblioteca", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(16.dp))
            Text(
                "La biblioteca llega en la próxima fase. Por ahora puedes abrir un PDF:",
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = { picker.launch(arrayOf("application/pdf")) }) {
                Text("Abrir un PDF")
            }
        }
    }
}
```

- [ ] **Paso 3: `MainActivity.kt` (reemplazo completo)**

```kotlin
package app.pdfbiblioteca

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pdfbiblioteca.ui.HomeScreen
import app.pdfbiblioteca.ui.theme.PdfBibliotecaTheme
import app.pdfbiblioteca.viewer.ViewerScreen

class MainActivity : ComponentActivity() {

    private var openUri by mutableStateOf<Uri?>(null)
    private var openedFromOtherApp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState != null) {
            openUri = savedInstanceState.getParcelable(KEY_URI, Uri::class.java)
            openedFromOtherApp = savedInstanceState.getBoolean(KEY_EXTERNAL)
        } else {
            handleIntent(intent)
        }
        setContent {
            PdfBibliotecaTheme {
                val uri = openUri
                if (uri == null) {
                    HomeScreen(onOpen = { picked ->
                        runCatching {
                            contentResolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        openedFromOtherApp = false
                        openUri = picked
                    })
                } else {
                    ViewerScreen(uri = uri, onBack = {
                        if (openedFromOtherApp) finish() else openUri = null
                    })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let {
                openedFromOtherApp = true
                openUri = it
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(KEY_URI, openUri)
        outState.putBoolean(KEY_EXTERNAL, openedFromOtherApp)
    }

    private companion object {
        const val KEY_URI = "open_uri"
        const val KEY_EXTERNAL = "opened_external"
    }
}
```

- [ ] **Paso 4: Manifest: agregar "Abrir con" para PDFs**

Dentro de `<activity android:name=".MainActivity" ...>`, después del `intent-filter` LAUNCHER, agregar:

```xml
            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="content" />
                <data android:scheme="file" />
                <data android:mimeType="application/pdf" />
            </intent-filter>
```

- [ ] **Paso 5: Push y verificar**

```powershell
git add -A
git commit -m "feat: visor con zoom y desplazamiento, pantalla de inicio y Abrir con"
git push
gh run watch --exit-status
```
Esperado: CI en verde y un Release nuevo con el APK.

- [ ] **Paso 6: Prueba manual en el dispositivo (la hace el usuario)**

Lista de verificación que el orquestador entrega junto con el link del Release:
1. Instalar el APK y abrir "PDF Biblioteca": el ícono rojo con una hoja y la pantalla de inicio salen con los colores del fondo de pantalla.
2. "Abrir un PDF" → elegir un PDF: se ve la primera página en menos de ~0,3 s.
3. El desplazamiento vertical es fluido y el indicador "N / total" se actualiza.
4. Pellizcar para hacer zoom: el punto entre los dedos se queda fijo y la página se vuelve nítida al soltar.
5. Con zoom, deslizar horizontalmente con un dedo para recorrer la página.
6. Doble toque: acerca a 2,5×; otro doble toque vuelve a 1×.
7. Desde la app Archivos o WhatsApp, abrir un PDF → "PDF Biblioteca" aparece en "Abrir con"; Atrás vuelve a esa app.
8. Abrir un archivo dañado o protegido con contraseña: aparece el mensaje en español y la app no se cierra.
9. Girar el teléfono con un PDF abierto: sigue abierto.
