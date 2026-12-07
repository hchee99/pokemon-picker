plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hchee.pokepicker"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hchee.pokepicker"
        minSdk = 29
        targetSdk = 34
        versionCode = 2
        versionName = "0.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

val sharedAssets = tasks.register<Sync>("copyPickerAssets") {
    from(rootProject.projectDir.parentFile) { include("index.html", "pokedex.json") }
    into(layout.buildDirectory.dir("generated/pickerAssets"))
}
android.sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/pickerAssets"))
tasks.named("preBuild") { dependsOn(sharedAssets) }

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
