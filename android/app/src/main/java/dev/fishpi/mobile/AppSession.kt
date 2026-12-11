package dev.fishpi.mobile

import dev.fishpi.mobile.data.FishPiUser

internal data class AppSession(val handle: Long, val slotId: String, val user: FishPiUser)
