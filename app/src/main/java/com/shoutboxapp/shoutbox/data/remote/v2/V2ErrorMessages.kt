package com.shoutboxapp.shoutbox.data.remote.v2

import androidx.annotation.StringRes
import com.shoutboxapp.shoutbox.R

/**
 * What to show the user for a failed request, as a string resource (res/values/strings.xml).
 *
 * Codes that mean the app itself did something wrong (BAD_REQUEST, NOT_AUTHENTICATED,
 * ALREADY_AUTHENTICATED) or that the app handles without asking the user (TOKEN_INVALID: get a fresh
 * Firebase token and send userAuth) still get a message, the generic one, in case they reach the screen.
 */
@StringRes
fun V2Error.messageRes(): Int = when (this) {
    V2Error.NotConnected -> R.string.error_not_connected
    V2Error.ConnectionLost -> R.string.error_connection_lost
    V2Error.Timeout -> R.string.error_timeout
    V2Error.BadReply -> R.string.error_generic
    is V2Error.Server -> code.messageRes()
}

@StringRes
fun ErrorCode.messageRes(): Int = when (this) {
    ErrorCode.FIREBASE_TOKEN_INVALID -> R.string.error_firebase_token_invalid
    ErrorCode.TOKEN_INVALID -> R.string.error_session_expired
    ErrorCode.USERNAME_REQUIRED -> R.string.error_username_required
    ErrorCode.USERNAME_TAKEN -> R.string.error_username_taken
    ErrorCode.USERNAME_INVALID -> R.string.error_username_invalid
    ErrorCode.USERNAME_ALREADY_SET -> R.string.error_username_already_set
    ErrorCode.NOT_IN_CHANNEL -> R.string.error_not_in_channel
    ErrorCode.OUT_OF_ZONE -> R.string.error_out_of_zone
    ErrorCode.CHANNEL_NOT_FOUND -> R.string.error_channel_not_found
    ErrorCode.CHANNEL_NAME_INVALID -> R.string.error_channel_name_invalid
    ErrorCode.CHANNEL_NAME_TAKEN -> R.string.error_channel_name_taken
    ErrorCode.CHANNEL_LIMIT_REACHED -> R.string.error_channel_limit_reached
    ErrorCode.ZONE_FULL -> R.string.error_zone_full
    ErrorCode.NOT_CREATOR -> R.string.error_not_creator
    ErrorCode.CANNOT_LEAVE_DEFAULT -> R.string.error_cannot_leave_default
    ErrorCode.CANNOT_DELETE_DEFAULT -> R.string.error_cannot_delete_default
    ErrorCode.MUTED -> R.string.error_muted
    ErrorCode.CUSTOM_CHANNEL_ONLY -> R.string.error_custom_channel_only
    ErrorCode.DEFAULT_CHANNEL_ONLY -> R.string.error_default_channel_only
    ErrorCode.USER_NOT_IN_CHANNEL -> R.string.error_user_not_in_channel
    ErrorCode.USER_NOT_IN_ZONE -> R.string.error_user_not_in_zone
    ErrorCode.CANNOT_TARGET_SELF -> R.string.error_cannot_target_self
    ErrorCode.REMOVED_FROM_CHANNEL -> R.string.error_removed_from_channel
    ErrorCode.REPLY_NOT_FOUND -> R.string.error_reply_not_found
    ErrorCode.USER_NOT_FOUND -> R.string.error_user_not_found
    ErrorCode.REPORT_LIMIT_REACHED -> R.string.error_report_limit_reached
    ErrorCode.RATE_LIMITED -> R.string.error_rate_limited
    ErrorCode.INTERNAL -> R.string.error_server
    ErrorCode.BAD_REQUEST,
    ErrorCode.NOT_AUTHENTICATED,
    ErrorCode.ALREADY_AUTHENTICATED,
    ErrorCode.UNKNOWN -> R.string.error_generic
}

/** Whether trying the same request again later can work (network or server trouble, not a rule the user broke). */
val V2Error.isRetryable: Boolean
    get() = when (this) {
        V2Error.NotConnected, V2Error.ConnectionLost, V2Error.Timeout -> true
        is V2Error.Server -> code == ErrorCode.INTERNAL
        V2Error.BadReply -> false
    }
