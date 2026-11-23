/*
 * SPDX-FileCopyrightText: The Resurrected Remix Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.shared.model

/**
 * Look of a quick settings tile, stored in [android.provider.Settings.System.QS_TILE_STYLE].
 *
 * Card tiles use [NEON], [BENTO], [BLUEPRINT], [DUO], and [SOFT]. [SHAPES] keeps the icon grid
 * (one column each, label underneath) and morphs the badge. [STOCK] is the existing card tile.
 * The classic circular panel ignores this setting.
 */
enum class QsTileStyle(val value: Int) {
    STOCK(0),
    NEON(1),
    BENTO(2),
    BLUEPRINT(3),
    DUO(4),
    SOFT(5),
    SHAPES(6);

    companion object {
        fun of(value: Int): QsTileStyle = entries.firstOrNull { it.value == value } ?: STOCK
    }
}
