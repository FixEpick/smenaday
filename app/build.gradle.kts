import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.detekt)
}

android {
    namespace = "com.smenaday.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.smenaday.app"
        minSdk = 26
        targetSdk = 37
        // versionName: CI передаёт VERSION_NAME (из git-тега), локально — из gradle.properties.
        // versionCode: всегда из APP_VERSION_CODE в gradle.properties — единый источник
        // для локальных и CI-сборок (важно для обновлений через встроенный загрузчик).
        versionCode = (project.findProperty("APP_VERSION_CODE") as String).toInt()
        versionName = System.getenv("VERSION_NAME")
            ?: (project.findProperty("APP_VERSION_NAME") as String)

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH")
                ?: (project.findProperty("KEYSTORE_PATH") as String?)
                ?: "release.keystore"
            storeFile = file(keystorePath)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
                ?: (project.findProperty("KEYSTORE_PASSWORD") as String?)
            keyAlias = System.getenv("KEY_ALIAS")
                ?: (project.findProperty("KEY_ALIAS") as String?)
            keyPassword = System.getenv("KEY_PASSWORD")
                ?: (project.findProperty("KEY_PASSWORD") as String?)
        }
    }

    // Локальная release-сборка без секретов CI подписывается debug-ключом.
    // В CI (env/props заданы) используется полноценный release-keystore.
    val hasReleaseSigning = listOf("KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD").all { name ->
        !System.getenv(name).isNullOrBlank() ||
            !(project.findProperty(name) as String?).isNullOrBlank()
    }

    flavorDimensions += "channel"
    productFlavors {
        create("stable") {
            dimension = "channel"
            // applicationId = com.smenaday.app (из defaultConfig)
            // versionNameSuffix НЕ добавляем — versionName уже содержит полную строку
        }
        create("beta") {
            dimension = "channel"
            applicationIdSuffix = ".beta" // → com.smenaday.app.beta
            // versionNameSuffix НЕ добавляем — для беты versionName уже "1.0.0-beta.1"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            optimization {
                enable = true
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("androidTest") {
            // Схемы Room для MigrationTestHelper.
            assets.directories.add("$projectDir/schemas")
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
    // Baseline фиксирует текущие замечания; новые — блокируют сборку.
    baseline = file("$projectDir/detekt-baseline.xml")
    buildUponDefaultConfig = true
    config.setFrom(files("$projectDir/detekt.yml"))
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.workmanager)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.zxing.core)
    implementation(libs.gms.code.scanner)
    implementation(libs.nanohttpd)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}