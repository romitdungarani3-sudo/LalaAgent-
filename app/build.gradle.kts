plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.romit.lala"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.romit.lala"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "2.0"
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
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
}
EOF 
cat << 'EOF' > app/src/main/res/drawable/ic_lala_launcher.xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://android.com"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#0A84FF"
        android:pathData="M0,0h108v108h-108z"/>
    <path
        android:fillColor="#5E5CE6"
        android:pathData="M54,14A40,40 0,1 1,14 54A40,40 0,0 1,54 14Z"/>
    <path
        android:fillColor="#FFFFFF"
        android:pathData="M42,36h8v28h18v8H42V36z"/>
</vector>
