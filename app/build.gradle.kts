import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun signingSecret(name: String): String? = System.getenv(name) ?: localProperties.getProperty(name)

val releaseKeystore = signingSecret("NETSTAR_ADAPT_KEYSTORE")
val releaseStorePassword = signingSecret("NETSTAR_ADAPT_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingSecret("NETSTAR_ADAPT_KEY_ALIAS")
val releaseKeyPassword = signingSecret("NETSTAR_ADAPT_KEY_PASSWORD")

val releaseSigningValues = mapOf(
    "NETSTAR_ADAPT_KEYSTORE" to releaseKeystore,
    "NETSTAR_ADAPT_KEYSTORE_PASSWORD" to releaseStorePassword,
    "NETSTAR_ADAPT_KEY_ALIAS" to releaseKeyAlias,
    "NETSTAR_ADAPT_KEY_PASSWORD" to releaseKeyPassword,
)
val missingReleaseSigning = releaseSigningValues.filterValues { it.isNullOrBlank() }.keys
val releaseRequested = gradle.startParameter.taskNames.any {
    val name = it.lowercase()
    name.contains("release") || name.contains("assemble") || name.contains("build") ||
        name.contains("install") || name.contains("bundle")
}

if (releaseRequested && missingReleaseSigning.isNotEmpty()) {
    throw GradleException(
        "NetStar Adapt release signing is not configured. Set these values in environment variables or local.properties: " +
            missingReleaseSigning.joinToString(", ")
    )
}
if (releaseRequested && !file(releaseKeystore!!).exists()) {
    throw GradleException(
        "NetStar Adapt release keystore not found: ${file(releaseKeystore).absolutePath}. " +
            "Set NETSTAR_ADAPT_KEYSTORE to the path of the keystore file."
    )
}

android {
    namespace = "com.netstar.adapt"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.netstar.adapt"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "1.1.2-rc2"
    }

    signingConfigs {
        if (missingReleaseSigning.isEmpty()) {
            create("release") {
                storeFile = file(releaseKeystore!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
        // Debug builds also use the release key, so no build falls back to the debug key.
        debug {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}
