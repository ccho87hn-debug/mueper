import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.mueper.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mueper.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
    // 서명 키(android/keystore/mueper.jks)는 저장소에 올리지 않는다. ./make-keystore.sh 로 한 번 만들고,
    // 비밀번호는 keystore/keystore.properties(로컬) 또는 환경변수 MUEPER_KS_PASS(GitHub Actions)에서 읽는다.
    // 키가 있으면 debug/release를 같은 키로 서명해 새 APK를 기존 앱 위에 덮어 설치할 수 있다.
    val ks = rootProject.file("keystore/mueper.jks")
    val ksProps = Properties().apply {
        val f = rootProject.file("keystore/keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val ksPass: String? = ksProps.getProperty("password") ?: System.getenv("MUEPER_KS_PASS")
    if (ks.exists() && !ksPass.isNullOrEmpty()) {
        signingConfigs {
            create("mueper") {
                storeFile = ks
                storePassword = ksPass
                keyAlias = "mueper"
                keyPassword = ksPass
            }
        }
        buildTypes {
            getByName("debug") { signingConfig = signingConfigs.getByName("mueper") }
            getByName("release") { signingConfig = signingConfigs.getByName("mueper") }
        }
    } else {
        buildTypes {
            // 키가 없으면 release도 설치 가능하도록 debug 키로 서명 (이 경우 덮어 설치는 같은 PC의 빌드끼리만 가능)
            getByName("release") { signingConfig = signingConfigs.getByName("debug") }
        }
    }
    buildFeatures { compose = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.systemProperty("roborazzi.test.record", "true") }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    val media3 = "1.6.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")

    val camerax = "1.4.2"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // 화면 스크린샷 테스트 (JVM에서 Compose를 이미지로 그림, 앱 APK에는 들어가지 않음)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.15.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.45.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.45.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("io.coil-kt:coil-compose:2.7.0")
}
