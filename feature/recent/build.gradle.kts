plugins {
    id("filewise.android.feature")
}

android {
    namespace = "com.lianglliu.filewise.feature.recent"
}

dependencies {
    implementation(project(":core:data"))
}
