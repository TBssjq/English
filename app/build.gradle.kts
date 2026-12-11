import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// 读取本地 keystore.properties（不提交，见 .gitignore）；
// 文件不存在时 release 保持未签名，不影响 debug 构建
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties()
if (keystorePropsFile.exists()) {
    keystorePropsFile.inputStream().use { stream -> keystoreProps.load(stream) }
}
val ksStoreFile: String? = keystoreProps.getProperty("storeFile")
val ksStorePassword: String? = keystoreProps.getProperty("storePassword")
val ksKeyAlias: String? = keystoreProps.getProperty("keyAlias")
val ksKeyPassword: String? = keystoreProps.getProperty("keyPassword")

// Gitee Release 附件限制 100 MB。默认保留真机与模拟器双 ABI；
// 构建 Gitee 包时传 -PreleaseAbiFilters=arm64-v8a，只打真机架构。
val configuredAbiFilters = (findProperty("releaseAbiFilters") as? String)
    ?.split(",")
    ?.map { it.trim() }
    ?.filter { it.isNotEmpty() }
    ?: listOf("arm64-v8a", "x86_64")

// Gitee 附件小于 100 MB 时可选启用 legacy JNI 打包，允许压缩 .so。
// 普通构建保持 extractNativeLibs=false 与未压缩原生库。
val legacyJniPackaging = findProperty("releaseLegacyJni") == "true"

android {
    namespace = "com.ssjq.english"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    // llama.cpp 由 NDK 现场编译，版本与 local.properties 指向的 SDK 侧 NDK 保持一致
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.ssjq.english"
        minSdk = 29
        targetSdk = 36
        versionCode = 8
        versionName = "3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 发布包同时包含真机 arm64-v8a 与模拟器 x86_64；
        // 两者均为 64 位，避免只装到模拟器架构。
        ndk {
            abiFilters += configuredAbiFilters
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        // 仅当 keystore.properties 存在时创建 release 签名配置
        if (keystorePropsFile.exists() && ksStoreFile != null) {
            create("release") {
                storeFile = file(ksStoreFile)
                storePassword = ksStorePassword
                keyAlias = ksKeyAlias
                keyPassword = ksKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    packaging {
        jniLibs.useLegacyPackaging = legacyJniPackaging
    }

    compileOptions {
        // backdrop 1.0.0 的字节码是 Java 21(class major 65)，编译级别不得低于 21
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
    }

    // 依赖库带了大量语言资源；应用界面只用中文和英文，
    // 合并资源时过滤掉其他语言，避免随 APK 一起打包
    androidResources {
        localeFilters += listOf("en", "zh")
    }
}

// backdrop 源码使用了 context parameters（Kotlin 2.2 实验特性）
kotlin {
    compilerOptions {
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.okhttp)
    implementation(libs.gson)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
