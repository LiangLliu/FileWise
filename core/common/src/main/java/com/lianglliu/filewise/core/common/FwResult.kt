package com.lianglliu.filewise.core.common

sealed interface FwResult<out T> {
    data class Success<out T>(val data: T) : FwResult<T>
    data class Failure(val error: FwError) : FwResult<Nothing>

    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure

    fun getOrNull(): T? = when (this) {
        is Success -> data
        is Failure -> null
    }

    fun errorOrNull(): FwError? = when (this) {
        is Success -> null
        is Failure -> error
    }
}

inline fun <T, R> FwResult<T>.map(transform: (T) -> R): FwResult<R> = when (this) {
    is FwResult.Success -> FwResult.Success(transform(data))
    is FwResult.Failure -> this
}
