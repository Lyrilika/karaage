package app.karaage.wallpaper.render

class DisplayList {
    private val pool = ArrayList<Op>()
    var size = 0
        private set

    operator fun get(index: Int): Op = pool[index]

    fun add(kind: OpKind): Op {
        if (size == pool.size) pool.add(Op())
        return pool[size++].also { it.reset(kind) }
    }

    fun removeLast() {
        size--
    }

    fun clear() {
        size = 0
    }

    fun trade(o: DisplayList, index: Int) {
        val mine = pool[index]
        pool[index] = o.pool[index]
        o.pool[index] = mine
    }

    fun dropBefore(index: Int) {
        if (index <= 0) return
        for (i in index until size) {
            val moved = pool[i - index]
            pool[i - index] = pool[i]
            pool[i] = moved
        }
        size -= index
    }

    fun commonPrefix(o: DisplayList): Int {
        val limit = minOf(size, o.size)
        var i = 0
        while (i < limit && pool[i].matches(o.pool[i])) i++
        return i
    }

    fun matches(o: DisplayList): Boolean = size == o.size && commonPrefix(o) == size

    fun everyPooled(block: (Op) -> Unit) {
        for (op in pool) {
            block(op)
            op.nested?.everyPooled(block)
        }
    }
}
