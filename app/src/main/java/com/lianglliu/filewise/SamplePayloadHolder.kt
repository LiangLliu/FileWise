package com.lianglliu.filewise

/**
 * 进程内示例/剪贴板内容桥。
 *
 * Intent extra 受 Binder 事务 ~1MB 上限约束，直接携带大文本会在
 * startActivity 时抛 TransactionTooLargeException；改走进程内存单例，
 * ViewerActivity 在 onCreate 时消费一次。
 *
 * 进程死亡后载荷丢失（示例与剪贴板均为会话级数据，可接受）。
 */
object SamplePayloadHolder {

    data class SamplePayload(
        val title: String,
        val content: String,
        val isJson: Boolean
    )

    @Volatile
    private var pending: SamplePayload? = null

    fun publish(payload: SamplePayload) {
        pending = payload
    }

    /** 仅在 Activity 首次创建时调用一次；配置旋转等重建复用 Activity 字段中的副本。 */
    fun consume(): SamplePayload? = pending.also { pending = null }
}
