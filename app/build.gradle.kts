import java.util.Properties

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
}

val storeFilePath: String? = keystoreProperties.getProperty("storeFile") ?: System.getenv("KEYSTORE_PATH")
val storePasswordVal: String? = keystoreProperties.getProperty("storePassword") ?: System.getenv("KEYSTORE_PASSWORD")
val keyAliasVal: String? = keystoreProperties.getProperty("keyAlias") ?: System.getenv("KEY_ALIAS")
val keyPasswordVal: String? = keystoreProperties.getProperty("keyPassword") ?: System.getenv("KEY_PASSWORD")

plugins {
    id("filewise.android.application")
}

android {
    namespace = "com.lianglliu.filewise"

    // F-Droid / 侧载渠道不分语言资源包，保证多语言 APK 完整（docs/02 §1.1）
    bundle {
        language {
            enableSplit = false
        }
    }

    
    signingConfigs {
        if (!storeFilePath.isNullOrBlank() && rootProject.file(storeFilePath).exists()) {
            create("release") {
                storeFile = rootProject.file(storeFilePath)
                storePassword = storePasswordVal
                keyAlias = keyAliasVal
                keyPassword = keyPasswordVal
            }
        }
    }

    buildTypes {
        release {
            val releaseSigning = signingConfigs.findByName("release")
            if (releaseSigning != null) {
                signingConfig = releaseSigning
            }
        }
    }

    defaultConfig {
        applicationId = "com.lianglliu.filewise"
        versionCode = 1
        versionName = "1.0.0"
    }
}

dependencies {
    implementation(project(":feature:recent"))
    implementation(project(":feature:viewer"))
    implementation(project(":feature:settings"))
    implementation(project(":core:data"))
    implementation(project(":core:domain"))
    implementation(project(":core:model"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:common"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.profileinstaller)
    testImplementation(libs.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
