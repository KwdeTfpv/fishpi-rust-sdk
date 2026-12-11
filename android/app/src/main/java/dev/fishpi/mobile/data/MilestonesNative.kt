package dev.fishpi.mobile.data

import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object MilestonesNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun timeline(owner: Long, page: Int): String
    external fun event(owner: Long, id: String): String
    external fun submissions(owner: Long, status: String, page: Int): String
    external fun submission(owner: Long, id: String): String
    external fun submit(
        owner: Long,
        key: String,
        title: String,
        date: String,
        endDate: String,
        markdown: String,
        link: String,
        mediaUrl: String,
        mediaType: String,
        mediaCaption: String,
    ): String
}

internal data class MilestoneMedia(val url: String, val kind: String, val caption: String)

internal data class MilestoneEvent(
    val id: String,
    val title: String,
    val date: String,
    val endDate: String?,
    val link: String,
    val media: MilestoneMedia?,
    val content: String,
    val contentHtml: String,
)

internal data class MilestonePage(val rows: List<MilestoneEvent>, val page: Int, val hasMore: Boolean)

internal data class MilestoneSubmission(
    val event: MilestoneEvent,
    val content: String,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
)

internal data class MilestoneReceipt(val id: String, val status: String, val createdAt: Long, val updatedAt: Long)

internal data class MilestoneSubmissionPage(
    val rows: List<MilestoneSubmission>,
    val page: Int,
    val hasMore: Boolean,
)

private fun JSONObject.milestoneMedia(): MilestoneMedia? {
    val value = optJSONObject("media") ?: return null
    return MilestoneMedia(value.getString("url"), value.getString("kind"), value.optString("caption"))
}

private fun JSONObject.milestoneEvent(): MilestoneEvent = MilestoneEvent(
    getString("id"),
    getString("title"),
    getString("date"),
    if (isNull("endDate")) null else getString("endDate"),
    optString("link"),
    milestoneMedia(),
    optString("content"),
    optString("contentHtml"),
)

private fun JSONObject.milestoneSubmission(): MilestoneSubmission = MilestoneSubmission(
    milestoneEvent(),
    optString("content"),
    getString("status"),
    getLong("createdAt"),
    getLong("updatedAt"),
)

private fun JSONObject.milestonePage(): MilestonePage = MilestonePage(
    getJSONArray("rows").mapObjects { it.milestoneEvent() },
    getInt("page"),
    getBoolean("hasMore"),
)

private fun JSONObject.milestoneSubmissionPage(): MilestoneSubmissionPage = MilestoneSubmissionPage(
    getJSONArray("rows").mapObjects { it.milestoneSubmission() },
    getInt("page"),
    getBoolean("hasMore"),
)

internal class MilestonesAccount(private val handle: Long) {
    suspend fun timeline(page: Int): MilestonePage = withContext(Dispatchers.IO) {
        accountData(MilestonesNative.timeline(handle, page)).milestonePage()
    }

    suspend fun event(id: String): MilestoneEvent = withContext(Dispatchers.IO) {
        accountData(MilestonesNative.event(handle, id)).milestoneEvent()
    }

    suspend fun submissions(status: String?, page: Int): MilestoneSubmissionPage = withContext(Dispatchers.IO) {
        accountData(MilestonesNative.submissions(handle, status.orEmpty(), page)).milestoneSubmissionPage()
    }

    suspend fun submission(id: String): MilestoneSubmission = withContext(Dispatchers.IO) {
        accountData(MilestonesNative.submission(handle, id)).milestoneSubmission()
    }

    suspend fun submit(
        key: String,
        title: String,
        date: String,
        endDate: String,
        markdown: String,
        link: String,
        mediaUrl: String,
        mediaType: String,
        mediaCaption: String,
    ): MilestoneReceipt = withContext(Dispatchers.IO) {
        accountData(
            MilestonesNative.submit(
                handle, key, title, date, endDate, markdown, link, mediaUrl, mediaType, mediaCaption,
            ),
        ).run { MilestoneReceipt(getString("id"), getString("status"), getLong("createdAt"), getLong("updatedAt")) }
    }
}
