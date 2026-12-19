plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.xianqi.music"
    compileSdk = libs.versions.compileSdk.get().toInt()
    defaultConfig {
        applicationId = "com.xianqi.music"
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 4
        versionName = "0.4.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = libs.versions.minSdk.get().toInt()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    // AndroidX supplies these classes on Android. Keep the CPF variants on native targets.
    implementation(project(":ui")) {
        exclude(group = "org.jetbrains.androidx.lifecycle", module = "lifecycle-common")
        exclude(group = "org.jetbrains.androidx.lifecycle", module = "lifecycle-common-jvm")
    }
    implementation(libs.activity)
    implementation(libs.android.core)
    implementation(libs.android.coroutines)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    androidTestImplementation(libs.android.runner)
    androidTestImplementation(libs.junit)
}
