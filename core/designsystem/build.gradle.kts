plugins {
    id("filewise.android.library.compose")
}

android {
    namespace = "com.lianglliu.filewise.core.designsystem"
}

dependencies {
    implementation(project(":core:common"))
    testImplementation(libs.junit)
}
