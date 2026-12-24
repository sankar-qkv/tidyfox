package app.tidyfox.analyzers.group

import kotlin.math.sqrt

/**
 * Groups vectors that point the same way: average-linkage agglomerative
 * clustering, stopped where the closest two groups are less alike than a
 * given similarity.
 *
 * The average similarity of two groups of unit vectors is the dot product
 * of their sums divided by both sizes, so no table of every pair is needed:
 * memory grows with the number of files, not its square. The
 * nearest-neighbour chain finds the same groups as always merging the
 * closest pair, in quadratic time.
 */
internal object Clustering {

    /** [pin] is the index of the fixed group this one grew from, or null. */
    class Cluster(val members: List<Int>, val pin: Int?)

    private class Node(val sum: FloatArray, val members: MutableList<Int>, var pin: Int?)

    /**
     * [pinned] groups start out joined and are never joined to each other;
     * other vectors may still join them. Stops early, with what it has, if
     * [shouldStop] says so.
     */
    fun cluster(
        vectors: List<FloatArray>,
        minSimilarity: Float,
        pinned: List<List<Int>> = emptyList(),
        shouldStop: () -> Boolean = { false },
    ): List<Cluster> {
        val active = startingNodes(vectors, pinned)
        val done = ArrayList<Node>()
        val chain = ArrayList<Node>()
        while (active.isNotEmpty() && !shouldStop()) {
            if (chain.isEmpty()) chain += active.first()
            val tip = chain.last()
            val previous = chain.getOrNull(chain.size - 2)
            // On a tie the previous node wins, or the chain could go round in circles.
            var nearest = previous
            var best = previous?.let { similarity(tip, it) } ?: NEVER
            for (other in active) {
                if (other === tip || other === previous) continue
                val similarity = similarity(tip, other)
                if (similarity > best) {
                    best = similarity
                    nearest = other
                }
            }
            when {
                // Later merges only average, so nothing will ever be close enough to this one.
                nearest == null || best < minSimilarity -> {
                    chain.removeAt(chain.lastIndex)
                    active.remove(tip)
                    done += tip
                }
                nearest === previous -> {
                    chain.removeAt(chain.lastIndex)
                    chain.removeAt(chain.lastIndex)
                    active.remove(tip)
                    merge(into = nearest, from = tip)
                }
                else -> chain += nearest
            }
        }
        return (done + active).map { Cluster(it.members, it.pin) }
    }

    private fun startingNodes(vectors: List<FloatArray>, pinned: List<List<Int>>): MutableSet<Node> {
        val nodes = LinkedHashSet<Node>()
        val taken = HashSet<Int>()
        pinned.forEachIndexed { pin, members ->
            val free = members.filter { taken.add(it) }
            if (free.isNotEmpty()) {
                val node = Node(vectors[free.first()].copyOf(), mutableListOf(free.first()), pin)
                free.drop(1).forEach { merge(node, Node(vectors[it], mutableListOf(it), null)) }
                nodes += node
            }
        }
        vectors.indices.filter { it !in taken }.forEach { nodes += Node(vectors[it].copyOf(), mutableListOf(it), null) }
        return nodes
    }

    private fun merge(into: Node, from: Node) {
        for (i in into.sum.indices) into.sum[i] += from.sum[i]
        into.members += from.members
        into.pin = into.pin ?: from.pin
    }

    private fun similarity(a: Node, b: Node): Float =
        if (a.pin != null && b.pin != null) NEVER else dot(a.sum, b.sum) / (a.members.size.toFloat() * b.members.size)

    private const val NEVER = -2f
}

fun dot(a: FloatArray, b: FloatArray): Float {
    var sum = 0f
    for (i in a.indices) sum += a[i] * b[i]
    return sum
}

/**
 * Every vector scaled to length one, minus what they all share, and scaled
 * again. The model places all text in one narrow cone, where any two files
 * look alike; taking out the library's average leaves what sets each apart.
 */
internal fun centred(vectors: List<FloatArray>): List<FloatArray> {
    if (vectors.isEmpty()) return emptyList()
    val unit = vectors.map(::normalized)
    val mean = FloatArray(unit.first().size)
    for (vector in unit) for (i in mean.indices) mean[i] += vector[i] / unit.size
    return unit.map { vector -> normalized(FloatArray(mean.size) { vector[it] - mean[it] }) }
}

private fun normalized(vector: FloatArray): FloatArray {
    val length = sqrt(dot(vector, vector))
    return if (length < 1e-6f) vector else FloatArray(vector.size) { vector[it] / length }
}
