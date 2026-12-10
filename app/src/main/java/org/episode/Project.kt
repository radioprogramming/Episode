package org.episode

import org.json.JSONObject

/** Immutable attributes snapshotted with each MAKE, including its immutable cover filename. */
data class Project(val title: String = "", val author: String = "", val cover: String = "") {
    fun json() = JSONObject().put("title", title).put("author", author).put("cover", cover)
    companion object {
        fun read(j: JSONObject?) = if(j == null) Project() else Project(j.optString("title"), j.optString("author"), j.optString("cover"))
    }
}
