plugins {
    id("filewise.android.feature")
}

android {
    namespace = "com.lianglliu.filewise.feature.settings"
}

dependencies {
    implementation(project(":core:data"))
    implementation(libs.androidx.appcompat)
}
