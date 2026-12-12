package com.maticcm.openwebuiclient.ui

import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.*
import org.junit.Test

class AnchorPositionTest {
    @Test fun menusStayInBoundsAndOpenTowardsFreeSpace() {
        var pivot = TransformOrigin.Center
        val provider = AnchorPosition(12, 2) { pivot = it }
        for (window in listOf(IntSize(320, 420), IntSize(900, 380), IntSize(1400, 900))) {
            for (direction in LayoutDirection.entries) {
                for (left in listOf(0, window.width / 2, window.width - 48)) {
                    for (top in listOf(0, window.height / 2, window.height - 48)) {
                        val anchor = IntRect(left, top, left + 48, top + 48)
                        val size = IntSize(252, 150)
                        val offset = provider.calculatePosition(anchor, window, direction, size)
                        assertTrue(offset.x >= 12 && offset.x + size.width <= window.width - 12)
                        assertTrue(offset.y >= 12 && offset.y + size.height <= window.height - 12)
                        assertTrue(pivot.pivotFractionX in 0f..1f)
                        if (top == 0) assertEquals(0f, pivot.pivotFractionY)
                        if (top == window.height - 48) assertEquals(1f, pivot.pivotFractionY)
                    }
                }
            }
        }
    }
}
