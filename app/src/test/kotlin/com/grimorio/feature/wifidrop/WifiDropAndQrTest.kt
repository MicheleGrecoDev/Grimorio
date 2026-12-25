package com.grimorio.feature.wifidrop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiDropAndQrTest {

    @Test
    fun `generates valid square QR code matrix with intact 7x7 corner finder patterns`() {
        val matrix = QrCodeGenerator.encode("http://192.168.1.42:8080")
        // 24 bytes fits in Version 2-L (25x25 modules)
        assertEquals(25, matrix.size)
        assertTrue(matrix.all { it.size == 25 })

        // Verify top-left 7x7 finder outer ring & 3x3 center dark modules
        for (i in 0..6) {
            assertTrue(matrix[0][i])
            assertTrue(matrix[6][i])
            assertTrue(matrix[i][0])
            assertTrue(matrix[i][6])
        }
        assertTrue(matrix[3][3])
        // Always-dark module at (8, size - 8)
        assertTrue(matrix[25 - 8][8])
    }

    @Test
    fun `sanitizes uploaded filenames and traversal folder paths safely`() {
        assertEquals("Berserk Vol. 01.cbz", WifiDropServer.sanitizeFileName("../secret/Berserk Vol. 01.cbz"))
        assertEquals("Manga/Berserk", WifiDropServer.sanitizeFolderPath("../../Manga//Berserk/.hidden/.."))
        val params = WifiDropServer.parseQueryParams("name=One%20Piece.cbz&folder=Manga%2FShonen")
        assertEquals("One Piece.cbz", params["name"])
        assertEquals("Manga/Shonen", params["folder"])
    }
}
