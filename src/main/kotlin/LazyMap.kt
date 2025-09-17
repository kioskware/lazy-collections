package kioskware.collections.lazy

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * A thread-safe lazy map implementation where values can be initialized lazily on first access.
 * Values are computed exactly once using the provided initializer function.
 */
class LazyMap<K, V> : MutableMap<K, V> {
    private val lock = ReentrantReadWriteLock()
    private val initializedValues = ConcurrentHashMap<K, V>()
    private val lazyInitializers = ConcurrentHashMap<K, () -> V>()
    
    override val size: Int
        get() = lock.read { initializedValues.size + lazyInitializers.size }
    
    override fun isEmpty(): Boolean = lock.read { 
        initializedValues.isEmpty() && lazyInitializers.isEmpty() 
    }
    
    override fun containsKey(key: K): Boolean = lock.read {
        initializedValues.containsKey(key) || lazyInitializers.containsKey(key)
    }
    
    override fun containsValue(value: V): Boolean = lock.read {
        if (initializedValues.containsValue(value)) return true

        // Check if any lazy initializer would produce this value
        // Note: This requires computing all lazy values, which breaks laziness
        // This is unavoidable for correctness of the Map contract
        lazyInitializers.forEach { (key, initializer) ->
            val computedValue = getOrCompute(key)
            if (computedValue == value) return true
        }
        false
    }
    
    override fun get(key: K): V? = lock.read {
        when {
            initializedValues.containsKey(key) -> initializedValues[key]
            lazyInitializers.containsKey(key) -> getOrCompute(key)
            else -> null
        }
    }
    
    private fun getOrCompute(key: K): V? {
        return lock.write {
            // Double-check pattern
            if (initializedValues.containsKey(key)) {
                initializedValues[key]
            } else {
                lazyInitializers[key]?.let { initializer ->
                    val value = initializer()
                    initializedValues[key] = value
                    lazyInitializers.remove(key)
                    value
                }
            }
        }
    }
    
    /**
     * Puts a lazy initializer that will be called only once on first access to the key.
     */
    fun put(key: K, initializer: () -> V): V? {
        return lock.write {
            val previousValue = remove(key) // Remove any existing value/initializer
            lazyInitializers[key] = initializer
            previousValue
        }
    }
    
    override fun put(key: K, value: V): V? {
        return lock.write {
            val previousValue = remove(key) // Remove any existing value/initializer
            initializedValues[key] = value
            previousValue
        }
    }
    
    override fun remove(key: K): V? {
        return lock.write {
            val existingValue = initializedValues.remove(key)
            val existingInitializer = lazyInitializers.remove(key)
            
            existingValue ?: existingInitializer?.let { it() }
        }
    }
    
    override fun putAll(from: Map<out K, V>) {
        lock.write {
            from.forEach { (key, value) -> put(key, value) }
        }
    }
    
    override fun clear() {
        lock.write {
            initializedValues.clear()
            lazyInitializers.clear()
        }
    }
    
    override val keys: MutableSet<K> = object : MutableSet<K> {
        override val size: Int get() = this@LazyMap.size
        override fun isEmpty(): Boolean = this@LazyMap.isEmpty()
        override fun iterator(): MutableIterator<K> = KeyIterator()
        override fun contains(element: K): Boolean = containsKey(element)
        override fun containsAll(elements: Collection<K>): Boolean = 
            elements.all { contains(it) }
        override fun add(element: K): Boolean = throw UnsupportedOperationException()
        override fun remove(element: K): Boolean = this@LazyMap.remove(element) != null
        override fun addAll(elements: Collection<K>): Boolean = throw UnsupportedOperationException()
        override fun removeAll(elements: Collection<K>): Boolean {
            var modified = false
            elements.forEach { if (remove(it)) modified = true }
            return modified
        }
        override fun retainAll(elements: Collection<K>): Boolean {
            val keysToRemove = lock.read {
                (initializedValues.keys + lazyInitializers.keys).filterNot { it in elements }
            }
            return keysToRemove.map { remove(it) }.any { it != null }
        }
        override fun clear() = this@LazyMap.clear()
    }
    
    override val values: MutableCollection<V> = object : MutableCollection<V> {
        override val size: Int get() = this@LazyMap.size
        override fun isEmpty(): Boolean = this@LazyMap.isEmpty()
        override fun iterator(): MutableIterator<V> = ValueIterator()
        override fun contains(element: V): Boolean = containsValue(element)
        override fun containsAll(elements: Collection<V>): Boolean = 
            elements.all { contains(it) }
        override fun add(element: V): Boolean = throw UnsupportedOperationException()
        override fun remove(element: V): Boolean {
            val keyToRemove = lock.read {
                entries.find { it.value == element }?.key
            }
            return keyToRemove?.let { this@LazyMap.remove(it) != null } ?: false
        }
        override fun addAll(elements: Collection<V>): Boolean = throw UnsupportedOperationException()
        override fun removeAll(elements: Collection<V>): Boolean {
            var modified = false
            elements.forEach { if (remove(it)) modified = true }
            return modified
        }
        override fun retainAll(elements: Collection<V>): Boolean {
            val keysToRemove = mutableListOf<K>()
            lock.read {
                entries.forEach { entry ->
                    if (entry.value !in elements) {
                        keysToRemove.add(entry.key)
                    }
                }
            }
            return keysToRemove.map { this@LazyMap.remove(it) }.any { it != null }
        }
        override fun clear() = this@LazyMap.clear()
    }
    
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> = object : MutableSet<MutableMap.MutableEntry<K, V>> {
        override val size: Int get() = this@LazyMap.size
        override fun isEmpty(): Boolean = this@LazyMap.isEmpty()
        override fun iterator(): MutableIterator<MutableMap.MutableEntry<K, V>> = EntryIterator()
        override fun contains(element: MutableMap.MutableEntry<K, V>): Boolean {
            val value = get(element.key)
            return value != null && value == element.value
        }
        override fun containsAll(elements: Collection<MutableMap.MutableEntry<K, V>>): Boolean =
            elements.all { contains(it) }
        override fun add(element: MutableMap.MutableEntry<K, V>): Boolean = throw UnsupportedOperationException()
        override fun remove(element: MutableMap.MutableEntry<K, V>): Boolean {
            val currentValue = get(element.key)
            return if (currentValue == element.value) {
                this@LazyMap.remove(element.key) != null
            } else false
        }
        override fun addAll(elements: Collection<MutableMap.MutableEntry<K, V>>): Boolean = throw UnsupportedOperationException()
        override fun removeAll(elements: Collection<MutableMap.MutableEntry<K, V>>): Boolean {
            var modified = false
            elements.forEach { if (remove(it)) modified = true }
            return modified
        }
        override fun retainAll(elements: Collection<MutableMap.MutableEntry<K, V>>): Boolean {
            val keysToRemove = mutableListOf<K>()
            lock.read {
                for (entry in this) {
                    if (entry !in elements) {
                        keysToRemove.add(entry.key)
                    }
                }
            }
            return keysToRemove.map { this@LazyMap.remove(it) }.any { it != null }
        }
        override fun clear() = this@LazyMap.clear()
    }
    
    private fun getAllKeys(): Set<K> = lock.read {
        initializedValues.keys + lazyInitializers.keys
    }
    
    private inner class KeyIterator : MutableIterator<K> {
        private val keys = getAllKeys().toMutableList()
        private var currentIndex = 0
        private var lastReturned: K? = null
        
        override fun hasNext(): Boolean = currentIndex < keys.size
        
        override fun next(): K {
            if (!hasNext()) throw NoSuchElementException()
            val key = keys[currentIndex++]
            lastReturned = key
            return key
        }
        
        override fun remove() {
            val key = lastReturned ?: throw IllegalStateException()
            this@LazyMap.remove(key)
            keys.remove(key)
            currentIndex--
            lastReturned = null
        }
    }
    
    private inner class ValueIterator : MutableIterator<V> {
        private val entryIterator = EntryIterator()
        
        override fun hasNext(): Boolean = entryIterator.hasNext()
        override fun next(): V = entryIterator.next().value
        override fun remove() = entryIterator.remove()
    }
    
    private inner class EntryIterator : MutableIterator<MutableMap.MutableEntry<K, V>> {
        private val keys = getAllKeys().toMutableList()
        private var currentIndex = 0
        private var lastReturned: K? = null
        
        override fun hasNext(): Boolean = currentIndex < keys.size
        
        override fun next(): MutableMap.MutableEntry<K, V> {
            if (!hasNext()) throw NoSuchElementException()
            val key = keys[currentIndex++]
            lastReturned = key
            val value = get(key)!! // We know it exists
            return object : MutableMap.MutableEntry<K, V> {
                override val key: K = key
                override val value: V = value
                override fun setValue(newValue: V): V {
                    return this@LazyMap.put(key, newValue) ?: value
                }
                override fun equals(other: Any?): Boolean {
                    if (other !is Map.Entry<*, *>) return false
                    return key == other.key && value == other.value
                }
                override fun hashCode(): Int = key.hashCode() xor value.hashCode()
                override fun toString(): String = "$key=$value"
            }
        }
        
        override fun remove() {
            val key = lastReturned ?: throw IllegalStateException()
            this@LazyMap.remove(key)
            keys.remove(key)
            currentIndex--
            lastReturned = null
        }
    }
}

/**
 * Creates a [LazyMap] with the given key-initializer pairs.
 */
fun <K, V> lazyMapOf(vararg pairs: Pair<K, () -> V>): LazyMap<K, V> {
    val map = LazyMap<K, V>()
    pairs.forEach { (key, initializer) ->
        map.put(key, initializer)
    }
    return map
}