package com.obsidian.tvbrowser.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFavoritesLayoutTest {

    private fun sampleFavorites(count: Int): List<Favorite> =
        (1..count).map { i -> Favorite("id-$i", "Site $i", "https://site$i.example.com") }

    @Test
    fun fourFavorites_fitInSingleRowWithoutOverflow() {
        val slice = HomeFavoritesLayout.computeSlice(
            favorites = sampleFavorites(4),
            availableWidthDp = 860f,
            availableHeightDp = 180f
        )

        assertEquals(4, slice.columns)
        assertEquals(2, slice.rows)
        assertEquals(4, slice.visibleFavorites.size)
        assertFalse(slice.hasOverflow)
        assertEquals(0, slice.overflowCount)
    }

    @Test
    fun sixToEightFavorites_wrapIntoSecondRowWithoutOverflow() {
        val favs = sampleFavorites(7)
        val slice = HomeFavoritesLayout.computeSlice(
            favorites = favs,
            availableWidthDp = 860f,
            availableHeightDp = 180f
        )

        assertEquals(4, slice.columns)
        assertEquals(2, slice.rows)
        assertEquals(7, slice.visibleFavorites.size)
        assertFalse(slice.hasOverflow)
        assertEquals(0, slice.overflowCount)
    }

    @Test
    fun moreFavoritesThanScreenCapacity_reservesLastSlotForOverflowArrow() {
        val favs = sampleFavorites(10)
        val slice = HomeFavoritesLayout.computeSlice(
            favorites = favs,
            availableWidthDp = 860f,
            availableHeightDp = 180f
        )

        assertEquals(4, slice.columns)
        assertEquals(2, slice.rows)
        // 4 * 2 = 8 total slots -> 7 favorites + 1 overflow arrow card
        assertEquals(7, slice.visibleFavorites.size)
        assertTrue(slice.hasOverflow)
        assertEquals(3, slice.overflowCount)
    }
}
