group = "com.tablemi.flutter_bluetooth_basic"
version = "1.0"

buildscript {
    repositories {
        google()
        mavenCentral()
    }

    dependencies {
        classpath("com.android.tools.build:gradle:7.4.2")
    }
}

rootProject.allprojects {
    repositories {
        google()
        mavenCentral()
    }
}

plugins {
    id("com.android.library")
}

android {
    namespace = "com.tablemi.flutter_bluetooth_basic"
    compileSdk = 31

    defaultConfig {
        minSdk = 21
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    lint {
        disable.addAll(listOf("InvalidPackage"))
    }
}

dependencies {
    implementation(files("libs/gprintersdkv2.jar"))
}