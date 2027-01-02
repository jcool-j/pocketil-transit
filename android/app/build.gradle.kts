plugins { id("com.android.application") }

android {
    namespace = "io.github.jcool_j.pocketil.transittool"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.jcool_j.pocketil.transittool"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.2.0"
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

    // Missing release credentials leave the release variant unsigned. Never
    // silently substitute a debug certificate in a distributable build.
    signingConfigs {
        create("release") {
            val ksPath = System.getenv("TRANSIT_TOOL_KEYSTORE")
            if (!ksPath.isNullOrEmpty() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("TRANSIT_TOOL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("TRANSIT_TOOL_KEY_ALIAS")
                keyPassword = System.getenv("TRANSIT_TOOL_KEY_PASSWORD")
            }
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            val ksPath = System.getenv("TRANSIT_TOOL_KEYSTORE")
            signingConfig = if (!ksPath.isNullOrEmpty() && file(ksPath).exists())
                signingConfigs.getByName("release") else null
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
