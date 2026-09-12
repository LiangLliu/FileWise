plugins {
    id("filewise.android.feature")
}

android {
    namespace = "com.lianglliu.filewise.feature.viewer"
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:domain"))
    testImplementation(libs.mockito.core)
    testImplementation(libs.mockito.kotlin)
}
