package dev.lciszewski27.whereismymoney.domain.model

import kotlinx.serialization.Serializable

/**
 * A contributor to the Where Is My Money project.
 * Loaded from a bundled JSON resource so the About screen works with no
 * network at all.
 *
 * The avatar is a **bundled drawable**, referenced by name in
 * [imageDrawable] — not a remote URL. [imageUrl] is kept only so an older
 * bundled JSON can still decode; it is intentionally unused and nothing in
 * the app fetches it.
 */
@Serializable
data class Contributor(
    val name: String,
    val imageUrl: String = "",
    /** Resource name (e.g. "contributor_lciszewski27"), empty = initials. */
    val imageDrawable: String = "",
    val role: String = "Contributor",
    val githubUrl: String = ""
)