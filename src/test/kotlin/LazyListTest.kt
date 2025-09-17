package kioskware.collections.lazy

import kotlin.test.*

class LazyListTest {
    @Test
    fun `size reflects initialized and lazy elements`() {
        val list = LazyList<Int>()
        assertEquals(0, list.size)
        list.add { 1 }
        list.add(2)
        list.add { 3 }
        assertEquals(3, list.size)
    }

    @Test
    fun `get computes initializer once`() {
        var calls = 0
        val list = LazyList<Int>()
        list.add { calls++; 10 }
        assertEquals(0, calls)
        assertEquals(10, list[0])
        assertEquals(1, calls)
        // second access doesn't call initializer again
        assertEquals(10, list.get(0))
        assertEquals(1, calls)
    }

    @Test
    fun `contains triggers computation and finds element`() {
        var calls = 0
        val list = LazyList<Int>()
        list.add { calls++; 42 }
        assertTrue(list.contains(42))
        assertEquals(1, calls)
        // Now initializedValues should contain it
        assertTrue(list.contains(42))
        assertEquals(1, calls)
    }

    @Test
    fun `add and remove at indexes shift elements correctly`() {
        val list = LazyList<String>()
        list.add("a")
        list.add { "b" }
        list.add("c")
        list.add(1, "x") // list: a, x, b, c
        assertEquals(listOf("a", "x", "b", "c"), (0 until list.size).map { list[it] })
        val removed = list.removeAt(2) // removes "b" (computes it)
        assertEquals("b", removed)
        assertEquals(listOf("a", "x", "c"), (0 until list.size).map { list[it] })
    }

    @Test
    fun `set with element replaces computed value`() {
        val list = LazyList<Int>()
        list.add { 5 }
        val old = list.set(0, 9)
        assertEquals(5, old)
        assertEquals(9, list[0])
    }

    @Test
    fun `set with initializer replaces value`() {
        val list = LazyList<Int>()
        list.add(7)
        val old = list.set(0) { 11 }
        assertEquals(7, old)
        assertEquals(11, list[0])
    }

    @Test
    fun `iterator iterates all and supports remove`() {
        val list = lazyListOf({ 1 }, { 2 }, { 3 })
        val it = list.iterator()
        val seen = mutableListOf<Int>()
        while (it.hasNext()) {
            val v = it.next()
            seen.add(v)
            if (v == 2) it.remove()
        }
        assertEquals(listOf(1, 2, 3), seen)
        assertEquals(listOf(1, 3), (0 until list.size).map { list[it] })
    }

    @Test
    fun `subList reflects a window of the list`() {
        val list = lazyListOf({ 1 }, { 2 }, { 3 }, { 4 })
        val sub = list.subList(1, 3)
        assertEquals(2, sub.size)
        assertEquals(2, sub[0])
        assertEquals(3, sub[1])
        sub.add(5)
        assertEquals(listOf(1, 2, 3, 5, 4), (0 until list.size).map { list[it] })
    }

    @Test
    fun `retainAll keeps only specified elements`() {
        val list = lazyListOf({ 1 }, { 2 }, { 3 }, { 4 })
        val modified = list.retainAll(setOf(2, 4))
        assertTrue(modified)
        assertEquals(listOf(2, 4), (0 until list.size).map { list[it] })
    }

    @Test
    fun `indexOf and lastIndexOf work with lazy`() {
        val list = LazyList<Int>()
        list.add { 1 }
        list.add { 2 }
        list.add { 1 }
        assertEquals(0, list.indexOf(1))
        assertEquals(2, list.lastIndexOf(1))
    }

    @Test
    fun `invalid indices throw`() {
        val list = LazyList<Int>()
        assertFailsWith<IndexOutOfBoundsException> { list[0] }
        assertFailsWith<IndexOutOfBoundsException> { list.add(-1, 1) }
        assertFailsWith<IndexOutOfBoundsException> { list.add(1, 1) }
    }
}

