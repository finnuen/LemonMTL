package lemon.mtl.data

/**
 * File names stored inside a project are bare names (`<pageId>.jpg`), never
 * paths. Checking them at the boundary stops a hand-edited or imported scene
 * from pointing outside its project folder.
 */
object SceneFiles {
    fun isSafe(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." &&
            !name.contains('/') && !name.contains('\\')

    /**
     * The largest page a scene may claim. A page is rendered into a bitmap of
     * `width x height` ARGB, so a scene asking for 60,000 px would allocate
     * ~14 GB before anything is drawn. Every imported page is capped at 3,000 by
     * `ImportRepository`, and a scan that big is already generous; anything past
     * this is a corrupt or hostile file, not a page.
     */
    const val MAX_PAGE_EDGE = 6000

    fun clampEdge(value: Int): Int = value.coerceIn(1, MAX_PAGE_EDGE)
}
