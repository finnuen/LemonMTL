package lemon.mtl.model

import lemon.mtl.domain.NaturalOrder
import java.io.File

/** One project group folder under `Projects/<group>` (1.480). */
data class ProjectGroup(
    val folder: File,
    val name: String,
    val translated: Boolean,
    val createdAt: Long,
    val lastUsedAt: Long,
    val projectIds: List<String>,
    /** Sum of pages of the contained projects, used by page-count sorts. */
    val pages: Int,
)

/** Project-list sort applied to groups: groups use total pages for page sorts. */
fun ProjectSort.sortedGroups(groups: List<ProjectGroup>): List<ProjectGroup> = when (this) {
    ProjectSort.NEWEST -> groups.sortedByDescending { it.createdAt }
    ProjectSort.OLDEST -> groups.sortedBy { it.createdAt }
    ProjectSort.LAST_OPEN -> groups.sortedByDescending {
        if (it.lastUsedAt > 0) it.lastUsedAt else it.createdAt
    }
    ProjectSort.NAME_ASC -> groups.sortedBy { NaturalOrder.key(it.name) }
    ProjectSort.NAME_DESC -> groups.sortedByDescending { NaturalOrder.key(it.name) }
    ProjectSort.PAGES_DESC -> groups.sortedWith(
        compareByDescending<ProjectGroup> { it.pages }.thenBy { NaturalOrder.key(it.name) },
    )
    ProjectSort.PAGES_ASC -> groups.sortedWith(
        compareBy<ProjectGroup> { it.pages }.thenBy { NaturalOrder.key(it.name) },
    )
    ProjectSort.TRANSLATED_FIRST -> groups.sortedWith(
        compareByDescending<ProjectGroup> { it.translated }.thenByDescending { it.createdAt },
    )
    ProjectSort.TRANSLATED_LAST -> groups.sortedWith(
        compareBy<ProjectGroup> { it.translated }.thenByDescending { it.createdAt },
    )
}
