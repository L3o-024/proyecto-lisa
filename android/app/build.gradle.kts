import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Los .md de las personalidades son los mismos de la web (carpeta personalidades/ del repo).
// Se copian dentro de la app al compilar, así hay una sola copia para editar.
abstract class CopiarPersonalidades : DefaultTask() {
    @get:InputDirectory abstract val origen: DirectoryProperty
    @get:OutputDirectory abstract val destino: DirectoryProperty

    @TaskAction
    fun copiar() {
        val salida = destino.get().asFile.resolve("personalidades")
        salida.deleteRecursively()
        origen.get().asFile.copyRecursively(salida)
    }
}

val copiarPersonalidades = tasks.register<CopiarPersonalidades>("copiarPersonalidades") {
    origen.set(rootProject.layout.projectDirectory.dir("../personalidades"))
}

// La clave de firma viene de variables de entorno (secretos de GitHub). Nunca va en el repo.
val rutaClave: String? = System.getenv("LISA_KEYSTORE")

android {
    namespace = "io.github.l3o024.lisa"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "io.github.l3o024.lisa"
        minSdk = 31
        targetSdk = 37
        // En GitHub Actions cada compilación sube el número, así la nueva se instala encima
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    signingConfigs {
        if (rutaClave != null) {
            create("lisa") {
                storeFile = file(rutaClave)
                storePassword = System.getenv("LISA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("LISA_KEY_ALIAS")
                keyPassword = System.getenv("LISA_KEY_PASSWORD")
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (rutaClave != null) signingConfig = signingConfigs.getByName("lisa")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("roborazzi.test.record", "true") }
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

androidComponents {
    onVariants { variante ->
        variante.sources.assets?.addGeneratedSourceDirectory(copiarPersonalidades, CopiarPersonalidades::destino)
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    testImplementation("junit:junit:4.13.2")
    // Pantallas simuladas en la compu (sin celular), con capturas para revisarlas
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.82.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.82.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    // org.json de Android no anda en las pruebas de la compu: se usa la original
    testImplementation("org.json:json:20261213")
}
