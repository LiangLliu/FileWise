plugins {
    id("filewise.jvm.library")
}

dependencies {
    // DispatcherProvider 等公开 API 暴露 kotlinx.coroutines 类型；消费者需要能针对该 API 编译
    api(libs.kotlinx.coroutines.core)
}
