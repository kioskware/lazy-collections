package kioskware.collections.lazy

import kotlin.test.*

class LazyMapTest {
    @Test
    fun `size reflects initialized and lazy entries`() {
        val map = LazyMap<String, Int>()
        assertEquals(0, map.size)
        map.put("a") { 1 }
        map["b"] = 2
        map.put("c") { 3 }
        assertEquals(3, map.size)
        assertTrue(map.containsKey("a"))
        assertTrue(map.containsKey("b"))
        assertTrue(map.containsKey("c"))
    }

    @Test
    fun `get computes initializer once per key`() {
        var calls = 0
        val map = LazyMap<String, Int>()
        map.put("x") { calls++; 42 }
        assertEquals(0, calls)
        assertEquals(42, map["x"])
        assertEquals(1, calls)
        assertEquals(42, map.get("x"))
        assertEquals(1, calls)
    }

    @Test
    fun `containsValue triggers evaluation and finds value`() {
        var aCalls = 0
        var bCalls = 0
        val map = LazyMap<String, Int>()
        map.put("a") { aCalls++; 1 }
        map.put("b") { bCalls++; 2 }
        assertTrue(map.containsValue(2))
        assertTrue(aCalls >= 0) // may or may not have been evaluated depending on iteration order
        assertTrue(bCalls >= 1)
        // After containsValue, value should be initialized for the found key
        assertEquals(2, map["b"]) // no extra call
        assertEquals(1, bCalls)
    }

    @Test
    fun `put overrides existing lazy initializer or value`() {
        val map = LazyMap<String, Int>()
        map.put("k") { 1 }
        val prev = map.put("k", 2)
        // previous was a lazy initializer, remove() returns computed value
        assertEquals(1, prev)
        assertEquals(2, map["k"])
    }

    @Test
    fun `keys and values views reflect content and support remove`() {
        val map = lazyMapOf(
            "a" to { 1 },
            "b" to { 2 },
            "c" to { 3 }
        )
        // values.contains triggers evaluation
        assertTrue(map.values.contains(2))
        assertEquals(2, map["b"]) // initialized
        // Remove by value
        assertTrue(map.values.remove(2))
        assertFalse(map.containsKey("b"))
        assertEquals(setOf("a", "c"), map.keys.toSet())
    }

    @Test
    fun `entries iterator and setValue update value`() {
        val map = lazyMapOf("x" to { 10 })
        val it = map.entries.iterator()
        assertTrue(it.hasNext())
        val entry = it.next()
        assertEquals("x", entry.key)
        assertEquals(10, entry.value)
        val prev = entry.setValue(20)
        assertEquals(10, prev)
        assertEquals(20, map["x"])
    }

    @Test
    fun `retainAll and clear work`() {
        val map = LazyMap<String, Int>()
        map["a"] = 1
        map.put("b") { 2 }
        map["c"] = 3
        // Keep only a and c
        val removedFromKeys = map.keys.retainAll(setOf("a", "c"))
        assertTrue(removedFromKeys)
        assertEquals(setOf("a", "c"), map.keys.toSet())
        map.clear()
        assertTrue(map.isEmpty())
    }
}

