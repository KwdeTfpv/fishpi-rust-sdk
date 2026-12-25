package dev.fishpi.mobile.feature.profile

import dev.fishpi.mobile.data.*

internal data class MemberPage<T>(val rows: List<T> = emptyList(), val next: Int? = 1, val loading: Boolean = false, val error: String? = null, val denied: Boolean = false)
internal data class ProfileState(
    val user: MemberIdentity? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val canAdmin: Boolean = false,
    val adminError: String? = null,
    val selfCardBackground: String = "",
    val cardBackgroundError: String? = null,
    val followingCount: Long? = null,
    val followersCount: Long? = null,
    val followingCountError: String? = null,
    val followersCountError: String? = null,
    val following: Boolean? = null,
    val followBusy: Boolean = false,
    val followError: String? = null,
    val posts: MemberPage<MemberPost> = MemberPage(),
    val moons: MemberPage<MoonRow> = MemberPage(),
    val medals: MemberPage<ProfileMedal> = MemberPage(),
    val transferOpen: Boolean = false,
) {
    val cardBackground: String get() = user?.cardBg.orEmpty().ifBlank { selfCardBackground }
    val summaryError: String? get() {
        if (user == null) return error
        return listOfNotNull(
            error, followingCountError, followersCountError, adminError,
            cardBackgroundError.takeIf { cardBackground.isBlank() },
        ).takeIf { it.isNotEmpty() }?.joinToString("\n")
    }
}
