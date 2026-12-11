package dev.fishpi.mobile.data

import org.json.JSONArray
import org.json.JSONObject

internal inline fun <T> JSONArray?.mapObjects(transform: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    return List(length()) { index -> transform(getJSONObject(index)) }
}
