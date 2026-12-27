import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.ysy.fivegswitch"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.tool.dualsim5g"
        minSdk = 30
        targetSdk = 37
        versionCode = 64
        versionName = "1.7.4"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("release") {
            val keystoreProps = Properties().apply {
                val f = rootProject.file("keystore.properties")
                if (f.exists()) f.inputStream().use { load(it) }
            }
            fun required(key: String): String {
                val value = keystoreProps.getProperty(key)
                return if (value.isNullOrBlank()) {
                    throw GradleException("缺少签名配置 $key：请在项目根目录创建 keystore.properties（见 README「本地签名配置」）")
                } else value
            }
            storeFile = rootProject.file(required("storeFile"))
            storePassword = required("storePassword")
            keyAlias = required("keyAlias")
            keyPassword = required("keyPassword")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".dbg"
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/**"
            excludes += "/kotlin/**"
            excludes += "/DebugProbesKt.bin"
        }
        jniLibs {
            useLegacyPackaging = false
        }
        dex {
            useLegacyPackaging = true
        }
    }
    androidResources {
        localeFilters += listOf("zh-rCN", "zh-rTW", "zh-rHK")
    }
    bundle {
        language {
            enableSplit = false
        }
    }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")

    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.runtime:runtime")

    // miuix（HyperOS 风格组件库）：核心 UI；squircle 由 miuix-ui 传递包含
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.5-rc06")
    // miuix-glass：官方玻璃表面组件（GlassNavigationBar）；传递引入 miuix-blur / miuix-material
    implementation("top.yukonga.miuix.kmp:miuix-glass-android:0.9.5-rc06")
    // lucide 线性图标（全应用唯一图标来源）
    implementation("com.composables:icons-lucide-cmp-android:2.2.1")
}
