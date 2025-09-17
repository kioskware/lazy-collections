package kioskware.collections.lazy

import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * A thread-safe lazy list implementation where elements can be initialized lazily on first access.
 */
class LazyList<T> : MutableList<T> {
    private val lock = ReentrantReadWriteLock()
    private val initializedValues = mutableMapOf<Int, T>()
    private val lazyInitializers = mutableMapOf<Int, () -> T>()
    private var listSize = 0
    
    override val size: Int
        get() = lock.read { listSize }
    
    override fun contains(element: T): Boolean {
        // Fast path for already-initialized values
        lock.read { if (initializedValues.containsValue(element)) return true }
        // Snapshot size and probe values without holding a read lock to avoid lock upgrade
        val sizeSnapshot = size
        for (i in 0 until sizeSnapshot) {
            if (get(i) == element) return true
        }
        return false
    }
    
    override fun containsAll(elements: Collection<T>): Boolean =
        elements.all { contains(it) }
    
    override fun get(index: Int): T {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException("Index: $index, Size: $size")
        return getOrCompute(index)!!
    }
    
    private fun getOrCompute(index: Int): T? = lock.write {
        when {
            initializedValues.containsKey(index) -> initializedValues[index]
            lazyInitializers.containsKey(index) -> {
                val initializer = lazyInitializers[index]!!
                val value = initializer()
                initializedValues[index] = value
                lazyInitializers.remove(index)
                value
            }
            else -> null
        }
    }
    
    override fun indexOf(element: T): Int {
        val sizeSnapshot = size
        for (i in 0 until sizeSnapshot) {
            if (get(i) == element) return i
        }
        return -1
    }
    
    override fun lastIndexOf(element: T): Int {
        val sizeSnapshot = size
        for (i in sizeSnapshot - 1 downTo 0) {
            if (get(i) == element) return i
        }
        return -1
    }
    
    override fun isEmpty(): Boolean = size == 0
    
    override fun iterator(): MutableIterator<T> = listIterator()
    
    override fun listIterator(): MutableListIterator<T> = listIterator(0)
    
    override fun listIterator(index: Int): MutableListIterator<T> {
        if (index < 0 || index > size) throw IndexOutOfBoundsException()
        return LazyListIterator(index)
    }
    
    override fun subList(fromIndex: Int, toIndex: Int): MutableList<T> {
        if (fromIndex < 0 || toIndex > size || fromIndex > toIndex) {
            throw IndexOutOfBoundsException()
        }
        return SubList(fromIndex, toIndex)
    }
    
    override fun add(element: T): Boolean {
        lock.write {
            initializedValues[listSize] = element
            listSize++
        }
        return true
    }
    
    fun add(initializer: () -> T): Boolean {
        lock.write {
            lazyInitializers[listSize] = initializer
            listSize++
        }
        return true
    }
    
    override fun add(index: Int, element: T) {
        if (index < 0 || index > size) throw IndexOutOfBoundsException()
        lock.write {
            shiftElementsRight(index)
            initializedValues[index] = element
            listSize++
        }
    }
    
    fun add(index: Int, initializer: () -> T) {
        if (index < 0 || index > size) throw IndexOutOfBoundsException()
        lock.write {
            shiftElementsRight(index)
            lazyInitializers[index] = initializer
            listSize++
        }
    }
    
    private fun shiftElementsRight(fromIndex: Int) {
        val newInitialized = mutableMapOf<Int, T>()
        val newLazy = mutableMapOf<Int, () -> T>()
        
        initializedValues.forEach { (i, value) ->
            if (i >= fromIndex) {
                newInitialized[i + 1] = value
            } else {
                newInitialized[i] = value
            }
        }
        
        lazyInitializers.forEach { (i, initializer) ->
            if (i >= fromIndex) {
                newLazy[i + 1] = initializer
            } else {
                newLazy[i] = initializer
            }
        }
        
        initializedValues.clear()
        lazyInitializers.clear()
        initializedValues.putAll(newInitialized)
        lazyInitializers.putAll(newLazy)
    }
    
    private fun shiftElementsLeft(fromIndex: Int) {
        val newInitialized = mutableMapOf<Int, T>()
        val newLazy = mutableMapOf<Int, () -> T>()
        
        initializedValues.forEach { (i, value) ->
            when {
                i < fromIndex -> newInitialized[i] = value
                i > fromIndex -> newInitialized[i - 1] = value
            }
        }
        
        lazyInitializers.forEach { (i, initializer) ->
            when {
                i < fromIndex -> newLazy[i] = initializer
                i > fromIndex -> newLazy[i - 1] = initializer
            }
        }
        
        initializedValues.clear()
        lazyInitializers.clear()
        initializedValues.putAll(newInitialized)
        lazyInitializers.putAll(newLazy)
    }
    
    override fun addAll(elements: Collection<T>): Boolean {
        if (elements.isEmpty()) return false
        lock.write {
            elements.forEach { add(it) }
        }
        return true
    }
    
    override fun addAll(index: Int, elements: Collection<T>): Boolean {
        if (elements.isEmpty()) return false
        if (index < 0 || index > size) throw IndexOutOfBoundsException()
        
        lock.write {
            elements.forEachIndexed { i, element ->
                add(index + i, element)
            }
        }
        return true
    }
    
    override fun clear() {
        lock.write {
            initializedValues.clear()
            lazyInitializers.clear()
            listSize = 0
        }
    }
    
    override fun remove(element: T): Boolean {
        val index = indexOf(element)
        return if (index >= 0) {
            removeAt(index)
            true
        } else false
    }
    
    override fun removeAll(elements: Collection<T>): Boolean {
        var modified = false
        elements.forEach {
            if (remove(it)) modified = true
        }
        return modified
    }
    
    override fun removeAt(index: Int): T {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException()
        
        return lock.write {
            val removedValue = getOrCompute(index)!!
            shiftElementsLeft(index)
            listSize--
            removedValue
        }
    }
    
    override fun retainAll(elements: Collection<T>): Boolean {
        var modified = false
        lock.write {
            for (i in size - 1 downTo 0) {
                if (getOrCompute(i) !in elements) {
                    removeAt(i)
                    modified = true
                }
            }
        }
        return modified
    }
    
    override fun set(index: Int, element: T): T {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException()
        
        return lock.write {
            val oldValue = getOrCompute(index)!!
            initializedValues[index] = element
            lazyInitializers.remove(index)
            oldValue
        }
    }
    
    fun set(index: Int, initializer: () -> T): T {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException()
        
        return lock.write {
            val oldValue = getOrCompute(index)!!
            initializedValues.remove(index)
            lazyInitializers[index] = initializer
            oldValue
        }
    }
    
    private inner class LazyListIterator(private var cursor: Int) : MutableListIterator<T> {
        private var lastRet = -1
        
        override fun hasNext(): Boolean = cursor < size
        override fun hasPrevious(): Boolean = cursor > 0
        override fun nextIndex(): Int = cursor
        override fun previousIndex(): Int = cursor - 1
        
        override fun next(): T {
            if (!hasNext()) throw NoSuchElementException()
            lastRet = cursor++
            return get(lastRet)
        }
        
        override fun previous(): T {
            if (!hasPrevious()) throw NoSuchElementException()
            lastRet = --cursor
            return get(lastRet)
        }
        
        override fun add(element: T) {
            this@LazyList.add(cursor++, element)
            lastRet = -1
        }
        
        override fun remove() {
            if (lastRet < 0) throw IllegalStateException()
            this@LazyList.removeAt(lastRet)
            if (lastRet < cursor) cursor--
            lastRet = -1
        }
        
        override fun set(element: T) {
            if (lastRet < 0) throw IllegalStateException()
            this@LazyList.set(lastRet, element)
        }
    }
    
    private inner class SubList(
        private val fromIndex: Int,
        private val toIndex: Int
    ) : MutableList<T> {
        override val size: Int get() = toIndex - fromIndex
        
        override fun contains(element: T): Boolean {
            for (i in fromIndex until toIndex) {
                if (this@LazyList.get(i) == element) return true
            }
            return false
        }
        
        override fun containsAll(elements: Collection<T>): Boolean =
            elements.all { contains(it) }
        
        override fun get(index: Int): T {
            if (index < 0 || index >= size) throw IndexOutOfBoundsException()
            return this@LazyList.get(fromIndex + index)
        }
        
        override fun indexOf(element: T): Int {
            for (i in fromIndex until toIndex) {
                if (this@LazyList.get(i) == element) return i - fromIndex
            }
            return -1
        }
        
        override fun lastIndexOf(element: T): Int {
            for (i in toIndex - 1 downTo fromIndex) {
                if (this@LazyList.get(i) == element) return i - fromIndex
            }
            return -1
        }
        
        override fun isEmpty(): Boolean = size == 0
        
        override fun iterator(): MutableIterator<T> = listIterator()
        override fun listIterator(): MutableListIterator<T> = listIterator(0)
        override fun listIterator(index: Int): MutableListIterator<T> {
            if (index < 0 || index > size) throw IndexOutOfBoundsException()
            return this@LazyList.listIterator(fromIndex + index)
        }
        
        override fun subList(fromIndex: Int, toIndex: Int): MutableList<T> {
            if (fromIndex < 0 || toIndex > size || fromIndex > toIndex) {
                throw IndexOutOfBoundsException()
            }
            return this@LazyList.subList(this.fromIndex + fromIndex, this.fromIndex + toIndex)
        }
        
        override fun add(element: T): Boolean {
            this@LazyList.add(toIndex, element)
            return true
        }
        
        override fun add(index: Int, element: T) {
            if (index < 0 || index > size) throw IndexOutOfBoundsException()
            this@LazyList.add(fromIndex + index, element)
        }
        
        override fun addAll(elements: Collection<T>): Boolean = addAll(size, elements)
        
        override fun addAll(index: Int, elements: Collection<T>): Boolean {
            if (index < 0 || index > size) throw IndexOutOfBoundsException()
            return this@LazyList.addAll(fromIndex + index, elements)
        }
        
        override fun clear() {
            for (i in toIndex - 1 downTo fromIndex) {
                this@LazyList.removeAt(i)
            }
        }
        
        override fun remove(element: T): Boolean {
            val index = indexOf(element)
            return if (index >= 0) {
                removeAt(index)
                true
            } else false
        }
        
        override fun removeAll(elements: Collection<T>): Boolean {
            var modified = false
            elements.forEach {
                if (remove(it)) modified = true
            }
            return modified
        }
        
        override fun removeAt(index: Int): T {
            if (index < 0 || index >= size) throw IndexOutOfBoundsException()
            return this@LazyList.removeAt(fromIndex + index)
        }
        
        override fun retainAll(elements: Collection<T>): Boolean {
            var modified = false
            for (i in size - 1 downTo 0) {
                if (get(i) !in elements) {
                    removeAt(i)
                    modified = true
                }
            }
            return modified
        }
        
        override fun set(index: Int, element: T): T {
            if (index < 0 || index >= size) throw IndexOutOfBoundsException()
            return this@LazyList.set(fromIndex + index, element)
        }
    }
}

/**
 * Creates a [LazyList] with the given initializers.
 */
fun <T> lazyListOf(vararg initializers: () -> T): LazyList<T> {
    val list = LazyList<T>()
    initializers.forEach { initializer ->
        list.add(initializer)
    }
    return list
}