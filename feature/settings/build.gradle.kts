plugins {
    id("filewise.android.feature")
}

android {
    namespace = "com.lianglliu.filewise.feature.settings"
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:domain"))
    implementation(libs.androidx.appcompat)
}
