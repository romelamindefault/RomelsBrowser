package com.obsidian.tvbrowser.model

import kotlin.math.max

data class HomeFavoritesSlice(
    val columns: Int,
    val rows: Int,
    val visibleFavorites: List<Favorite>,
    val hasOverflow: Boolean,
    val overflowCount: Int
)

object HomeFavoritesLayout {

    fun computeSlice(
        favorites: List<Favorite>,
        availableWidthDp: Float,
        availableHeightDp: Float,
        minCardWidthDp: Float = 185f,
        cardHeightDp: Float = 66f,
        hGapDp: Float = 12f,
        vGapDp: Float = 12f
    ): HomeFavoritesSlice {
        val columns = ((availableWidthDp + hGapDp) / (minCardWidthDp + hGapDp))
            .toInt()
            .coerceIn(2, 5)
        val rows = ((availableHeightDp + vGapDp) / (cardHeightDp + vGapDp))
            .toInt()
            .coerceIn(1, 3)

        val capacity = columns * rows
        if (favorites.size <= capacity) {
            return HomeFavoritesSlice(
                columns = columns,
                rows = rows,
                visibleFavorites = favorites,
                hasOverflow = false,
                overflowCount = 0
            )
        }

        val visibleCount = max(1, capacity - 1)
        val visible = favorites.take(visibleCount)
        return HomeFavoritesSlice(
            columns = columns,
            rows = rows,
            visibleFavorites = visible,
            hasOverflow = true,
            overflowCount = favorites.size - visible.size
        )
    }
}
