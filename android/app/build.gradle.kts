plugins { id("com.android.application") }

android {
    namespace = "io.github.jcool_j.pocketil.transittool"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.jcool_j.pocketil.transittool"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets {
        getByName("main") {
            assets.srcDir("../../shared/assets")
            java.srcDirs("src/main/java", "../../core/src")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Release signing comes from the environment, the same way the PocketIL app
    // does it. Without it the release build falls back to the debug key so a
    // local build never breaks.
    signingConfigs {
        create("release") {
            val ksPath = System.getenv("POCKETIL_KEYSTORE")
            if (!ksPath.isNullOrEmpty() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("POCKETIL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("POCKETIL_KEY_ALIAS") ?: "pocketil"
                keyPassword = System.getenv("POCKETIL_KEY_PASSWORD")
            }
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            val ksPath = System.getenv("POCKETIL_KEYSTORE")
            signingConfig = if (!ksPath.isNullOrEmpty() && file(ksPath).exists())
                signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
}

dependencies {
    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}
