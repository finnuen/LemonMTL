package lemon.mtl.domain

/**
 * Where the pages a user ticked land when the page drawer's Move acts on them
 * (1.186). Plain lists of ids: the order of a chapter and nothing else, so the
 * three moves are JVM-tested without a view model, a scene or a bitmap.
 */
object PageOrder {

    /**
     * Every id in [ids] one step in the direction of [delta] (±1).
     *
     * The move walks in the direction of travel, so a page it just moved is
     * not visited again, and it only swaps a ticked page with a neighbour that
     * is not itself moving. A run therefore shifts together, and a page with
     * nowhere to go (the first, moving up) stays put while the others move -
     * ticking it as well must not freeze the rest.
     */
    fun step(order: List<String>, ids: Set<String>, delta: Int): List<String> {
        if (ids.isEmpty() || delta == 0) return order
        val list = order.toMutableList()
        val indices = if (delta < 0) order.indices else order.indices.reversed()
        for (i in indices) {
            val j = i + delta
            if (j !in list.indices) continue
            if (list[i] !in ids || list[j] in ids) continue
            list.add(j, list.removeAt(i))
        }
        return list
    }

    /**
     * Every id in [ids] gathered at [index], keeping their order: the first of
     * them lands there and the rest follow. The pages in between stay as they
     * were, which is what "move these three to 2" means, and what
     * [step] keeps for a run that is already together.
     */
    fun to(order: List<String>, ids: Set<String>, index: Int): List<String> {
        if (ids.isEmpty()) return order
        val moving = order.filter { it in ids }
        if (moving.isEmpty()) return order
        val rest = order.filterNot { it in ids }
        return rest.toMutableList().also { it.addAll(index.coerceIn(0, rest.size), moving) }
    }
}
