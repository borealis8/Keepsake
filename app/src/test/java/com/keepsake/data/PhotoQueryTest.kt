package com.keepsake.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoQueryTest {

    private val photos = listOf(
        PhotoRef("content://folder/1", "IMG_2031.JPG"),
        PhotoRef("content://folder/2", "harbour-at-dawn.jpg"),
        PhotoRef("content://folder/3", "Harbour-2.jpg"),
        PhotoRef("content://folder/4", "wedding.png"),
    )

    @Test
    fun blankQueryReturnsEveryPhoto() {
        assertEquals(photos, PhotoQuery.filter(photos, ""))
        assertEquals(photos, PhotoQuery.filter(photos, "   "))
    }

    @Test
    fun matchIgnoresCase() {
        val names = PhotoQuery.filter(photos, "harbour").map { it.name }
        assertEquals(listOf("harbour-at-dawn.jpg", "Harbour-2.jpg"), names)
    }

    @Test
    fun queryIsTrimmedBeforeMatching() {
        assertEquals(listOf("IMG_2031.JPG"), PhotoQuery.filter(photos, "  img_2031 ").map { it.name })
    }

    @Test
    fun noMatchReturnsEmptyList() {
        assertEquals(emptyList<PhotoRef>(), PhotoQuery.filter(photos, "moon"))
    }

    @Test
    fun matchCanBeMidName() {
        assertEquals(listOf("wedding.png"), PhotoQuery.filter(photos, "ddin").map { it.name })
    }
}
