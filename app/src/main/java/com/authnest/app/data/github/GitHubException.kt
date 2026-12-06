package com.authnest.app.data.github

enum class ErrorKind { Unauthorized, Forbidden, RateLimited, NotFound, Conflict, Validation, Network, Other }

/**
 * A failed GitHub call. [message] is GitHub's own message; it never contains the token.
 * [acceptedPermissions] comes from the x-accepted-github-permissions header when GitHub sends it.
 */
class GitHubException(
    val kind: ErrorKind,
    val httpCode: Int,
    override val message: String,
    val acceptedPermissions: String? = null,
    val resetEpochSeconds: Long? = null
) : Exception(message) {
    val isEmptyRepository: Boolean
        get() = (kind == ErrorKind.Conflict || kind == ErrorKind.NotFound) && message.contains("empty", ignoreCase = true)
}
