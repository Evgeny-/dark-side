plugins {
    id("com.android.application")
}

// Only the release workflow has the signing key. Everyone else can build and install the debug
// version, which Gradle signs with a key it makes on your computer.
val signingKey = providers.environmentVariable("SIGNING_KEY_FILE").orNull

android {
    namespace = "io.evgeny.darkside"
    compileSdk = 36
    enableKotlin = false    // The code is Java, so the Kotlin library would be dead weight.

    defaultConfig {
        applicationId = "io.evgeny.darkside"
        minSdk = 33
        targetSdk = 36
        versionCode = 24
        versionName = "0.24"
    }

    if (signingKey != null) {
        val password = providers.environmentVariable("SIGNING_PASSWORD").get()
        signingConfigs.create("release") {
            storeFile = file(signingKey)
            storePassword = password
            keyAlias = "dark-side"
            keyPassword = password
        }
    }

    buildTypes {
        debug {
            // Installs next to the released app instead of clashing with it.
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.maxHeapSize = "2g" }
    }
}

dependencies {
    // Only for tests: the app itself uses no libraries.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
}
