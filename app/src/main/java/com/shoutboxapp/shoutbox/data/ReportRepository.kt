package com.shoutboxapp.shoutbox.data

import com.shoutboxapp.shoutbox.data.remote.v2.Empty
import com.shoutboxapp.shoutbox.data.remote.v2.Operations
import com.shoutboxapp.shoutbox.data.remote.v2.ReportReason
import com.shoutboxapp.shoutbox.data.remote.v2.ReportRequest
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import javax.inject.Inject
import javax.inject.Singleton

/** Most characters a report's note may have (wire-format.md "Reports"). */
const val MAX_REPORT_DETAILS = 500

/**
 * Reports an offensive message or user to the operator (wire-format.md "Reports"; Google Play requires it).
 * Nothing is stored on the phone: blocking afterwards is a separate choice ([BlockRepository]).
 */
@Singleton
class ReportRepository @Inject constructor(private val client: V2Client) {
    /** Reports [userId], for [messageId] or (null) as a user. A blank [details] is left out. */
    suspend fun report(userId: String, messageId: String?, reason: ReportReason, details: String): V2Result<Empty> =
        client.call(
            Operations.report,
            ReportRequest(userId, messageId, reason.wire, details.trim().take(MAX_REPORT_DETAILS).ifEmpty { null }),
        )
}
