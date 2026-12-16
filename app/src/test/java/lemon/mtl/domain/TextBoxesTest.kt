package lemon.mtl.domain

import lemon.mtl.model.Box
import org.junit.Assert.assertEquals
import org.junit.Test

class TextBoxesTest {

    @Test
    fun `a box that is the union of two sentences is dropped`() {
        val first = Box(0f, 0f, 100f, 50f)
        val second = Box(0f, 50f, 100f, 100f)
        val union = Box(0f, 0f, 100f, 100f)
        assertEquals(setOf(2), unionBoxIndices(listOf(first, second, union)))
    }

    @Test
    fun `a piece that sits a few pixels outside the union still counts`() {
        // The 18.jpg case: the big box is 267x184 at (129,885); the left piece
        // starts 2 px to its left and the right piece ends 1 px past it, so the
        // containment is about 94 %, not 100 %.
        val left = Box(126f, 888f, 213f, 1074f)
        val right = Box(241f, 884f, 397f, 1044f)
        val union = Box(129f, 885f, 396f, 1069f)
        assertEquals(setOf(2), unionBoxIndices(listOf(left, right, union)))
    }

    @Test
    fun `a bubble box drawn around one text box is the duplicate`() {
        // 07.jpg, all three square balloons: the model returns a box hugging the
        // lettering and another on the balloon, a hundred percent around it. The
        // container is what gets dropped, whatever its position in the list.
        val text = Box(139.1f, 566.2f, 250.2f, 730.2f)
        val bubble = Box(72.6f, 496.3f, 311.9f, 794.8f)
        assertEquals(setOf(1), singleContainerIndices(listOf(text, bubble)))
        assertEquals(setOf(0), singleContainerIndices(listOf(bubble, text)))
        val tall = Box(320.5f, 1192.7f, 491.6f, 1466.8f)
        val tallText = Box(374.0f, 1224.1f, 445.1f, 1434.5f)
        assertEquals(setOf(0), singleContainerIndices(listOf(tall, tallText)))
    }

    @Test
    fun `a container holding two pieces is left to the union rule`() {
        // 07.jpg's third balloon: one box over two real ones. The union rule
        // keeps the pieces and drops the box around them; this rule must not
        // ask for it as well, and must not drop a piece.
        val left = Box(914.6f, 1178.7f, 998.4f, 1281.4f)
        val right = Box(820.1f, 1238.3f, 906.3f, 1315.1f)
        val around = Box(818.2f, 1178.0f, 1000.7f, 1318.0f)
        val boxes = listOf(around, left, right)
        assertEquals(setOf(0), unionBoxIndices(boxes))
        assertEquals(emptySet<Int>(), singleContainerIndices(boxes))
    }

    @Test
    fun `of two nearly identical boxes the outer one goes`() {
        // NMS normally merges these; when it does not, the outer is the
        // duplicate and the inner hugs the lettering.
        val outer = Box(0f, 0f, 100f, 100f)
        val nearlyTheSame = Box(5f, 5f, 95f, 95f)
        assertEquals(setOf(0), singleContainerIndices(listOf(outer, nearlyTheSame)))
    }

    @Test
    fun `a box that merely overlaps another is not a container`() {
        val a = Box(0f, 0f, 100f, 100f)
        val b = Box(80f, 80f, 160f, 160f)
        assertEquals(emptySet<Int>(), singleContainerIndices(listOf(a, b)))
    }

    @Test
    fun `a large box that merely contains two small ones keeps everyone`() {
        val left = Box(10f, 10f, 30f, 30f)
        val right = Box(70f, 70f, 90f, 90f)
        val container = Box(0f, 0f, 100f, 100f)
        assertEquals(emptySet<Int>(), unionBoxIndices(listOf(left, right, container)))
    }

    @Test
    fun `a lower coverage removes a looser combined box`() {
        // The two pieces leave a margin inside the outer box: their union fills
        // 80x80 of the 100x100 box, 64 %. The default 75 % keeps the outer box;
        // lowering the slider to 60 % removes it.
        val left = Box(10f, 10f, 40f, 90f)
        val right = Box(60f, 10f, 90f, 90f)
        val outer = Box(0f, 0f, 100f, 100f)
        val boxes = listOf(left, right, outer)
        assertEquals(emptySet<Int>(), unionBoxIndices(boxes))
        assertEquals(setOf(2), unionBoxIndices(boxes, 0.60f))
        assertEquals(emptySet<Int>(), unionBoxIndices(boxes, 0.65f))
    }

    @Test
    fun `coverage is clamped to the slider range`() {
        val left = Box(10f, 10f, 40f, 90f)
        val right = Box(60f, 10f, 90f, 90f)
        val outer = Box(0f, 0f, 100f, 100f)
        // 64 % is removed at the 50 % minimum and kept at the 95 % maximum.
        assertEquals(setOf(2), unionBoxIndices(listOf(left, right, outer), 0.1f))
        assertEquals(emptySet<Int>(), unionBoxIndices(listOf(left, right, outer), 1.0f))
    }

    @Test
    fun `two boxes alone are never a union`() {
        val first = Box(0f, 0f, 100f, 50f)
        val second = Box(0f, 50f, 100f, 100f)
        assertEquals(emptySet<Int>(), unionBoxIndices(listOf(first, second)))
    }
}
