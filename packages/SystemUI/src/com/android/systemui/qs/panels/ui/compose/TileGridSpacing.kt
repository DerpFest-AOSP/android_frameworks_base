package com.android.systemui.qs.panels.ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.Dp
import com.android.systemui.res.R

/** Number of columns the default tile margins are designed for. */
private const val BASE_SPACING_COLUMNS = 4

/** Scales the grid gaps down proportionally for grids denser than [BASE_SPACING_COLUMNS]. */
private fun spacingScale(columns: Int): Float =
    (BASE_SPACING_COLUMNS.toFloat() / columns.coerceAtLeast(1)).coerceAtMost(1f)

/** Horizontal gap between QS tiles, shared by QQS and QS so tiles don't shift on expansion. */
@Composable
@ReadOnlyComposable
fun qsTileColumnSpacing(columns: Int): Dp =
    dimensionResource(R.dimen.qs_tile_margin_horizontal) * spacingScale(columns)

/** Vertical gap between QS tile rows. Classic tiles use the same gap in both directions. */
@Composable
@ReadOnlyComposable
fun qsTileRowSpacing(columns: Int, classicStyle: Boolean): Dp =
    if (classicStyle) {
        qsTileColumnSpacing(columns)
    } else {
        dimensionResource(R.dimen.qs_tile_margin_vertical) * spacingScale(columns)
    }
