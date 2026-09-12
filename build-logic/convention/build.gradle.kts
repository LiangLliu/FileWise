plugins {
    `kotlin-dsl`
}

group = "com.lianglliu.filewise.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("jvmLibrary") {
            id = "filewise.jvm.library"
            implementationClass = "com.lianglliu.filewise.JvmLibraryConventionPlugin"
        }
        register("androidApplication") {
            id = "filewise.android.application"
            implementationClass = "com.lianglliu.filewise.AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = "filewise.android.library"
            implementationClass = "com.lianglliu.filewise.AndroidLibraryConventionPlugin"
        }
        register("androidLibraryCompose") {
            id = "filewise.android.library.compose"
            implementationClass = "com.lianglliu.filewise.AndroidLibraryComposeConventionPlugin"
        }
        register("androidFeature") {
            id = "filewise.android.feature"
            implementationClass = "com.lianglliu.filewise.AndroidFeatureConventionPlugin"
        }
    }
}
