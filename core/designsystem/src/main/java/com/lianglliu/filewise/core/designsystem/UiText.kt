package com.lianglliu.filewise.core.designsystem

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

sealed interface UiText {
    data class DynamicString(val value: String) : UiText
    data class StringResource(@StringRes val resId: Int, val args: List<Any> = emptyList()) : UiText
    data class PluralResource(
        @PluralsRes val resId: Int,
        val quantity: Int,
        val args: List<Any> = listOf(quantity)
    ) : UiText

    @Composable
    fun asString(): String = when (this) {
        is DynamicString -> value
        is StringResource -> {
            val resolved = args.map { if (it is UiText) it.asString() else it }
            stringResource(resId, *resolved.toTypedArray())
        }
        is PluralResource -> {
            val resolved = args.map { if (it is UiText) it.asString() else it }
            pluralStringResource(resId, quantity, *resolved.toTypedArray())
        }
    }

    fun asString(context: Context): String = when (this) {
        is DynamicString -> value
        is StringResource -> {
            val resolved = args.map { if (it is UiText) it.asString(context) else it }
            context.getString(resId, *resolved.toTypedArray())
        }
        is PluralResource -> {
            val resolved = args.map { if (it is UiText) it.asString(context) else it }
            context.resources.getQuantityString(resId, quantity, *resolved.toTypedArray())
        }
    }
}
