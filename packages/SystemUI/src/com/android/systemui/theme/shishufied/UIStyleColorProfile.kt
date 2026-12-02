package com.android.systemui.theme.shishufied

enum class UIStyleColorProfile(val value: Int) {
    DISABLED(0),
    LIGHT_ONLY(1),
    DARK_ONLY(2),
    BOTH(3);

    fun usesUIStyleIn(uiStyleIsNightMode: Boolean): Boolean = when (this) {
        LIGHT_ONLY -> !uiStyleIsNightMode
        DARK_ONLY -> uiStyleIsNightMode
        BOTH -> true
        DISABLED -> false
    }

    companion object {
        fun fromValue(value: Int): UIStyleColorProfile =
            entries.find { it.value == value } ?: DISABLED
    }
}
