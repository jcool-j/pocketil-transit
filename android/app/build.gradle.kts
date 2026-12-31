plugins { id("com.android.application") }

android {
    namespace = "io.github.jcool_j.pocketil.transittool"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.jcool_j.pocketil.transittool"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java", "../../core/src")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}
