package com.shoutboxapp.shoutbox.data.auth

/** Login is India only (open-questions #4): the user types the 10 digits, the app adds +91. */
const val COUNTRY_CODE = "+91"

const val PHONE_DIGITS = 10
const val CODE_DIGITS = 6
const val USERNAME_MAX_LENGTH = 20
const val CHANNEL_NAME_MAX_LENGTH = 30

private val INDIAN_MOBILE = Regex("[6-9][0-9]{9}") // Indian mobile numbers start with 6, 7, 8 or 9
private val USERNAME = Regex("[A-Za-z0-9_]{4,20}") // wire-format.md, setUsername

fun isValidIndianMobile(digits: String): Boolean = INDIAN_MOBILE.matches(digits)

fun isValidUsername(username: String): Boolean = USERNAME.matches(username)

// wire-format.md "Channels": 3–30 characters after trimming; English letters, digits, spaces and - _ & ' .
private val CHANNEL_NAME = Regex("[A-Za-z0-9 _&'.-]{3,30}")

/** Whether [name] (as typed; spaces at the ends don't count) is a valid channel name. */
fun isValidChannelName(name: String): Boolean = CHANNEL_NAME.matches(name.trim())

/** Keeps only digits, at most [max] of them (for number and code fields that also get pasted into). */
fun digitsOnly(input: String, max: Int): String = input.filter { it in '0'..'9' }.take(max)

/**
 * What the phone field keeps of what was typed or pasted: the 10-digit number. A pasted
 * "+91 98765 43210" or "098765 43210" loses its 91 / 0 prefix.
 */
fun phoneDigits(input: String): String {
    val digits = input.filter { it in '0'..'9' }
    val withoutPrefix = when {
        digits.length > PHONE_DIGITS && digits.startsWith("91") -> digits.drop(2)
        digits.length > PHONE_DIGITS && digits.startsWith("0") -> digits.drop(1)
        else -> digits
    }
    return withoutPrefix.take(PHONE_DIGITS)
}
