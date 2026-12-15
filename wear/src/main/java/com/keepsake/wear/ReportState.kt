package com.keepsake.wear

/** A lane left blank because another lane already names the app answering it. */
internal const val STATE_OTHER_APP = "other-app"

/** A lane drawing a value the system will not attribute to any app. */
internal const val STATE_UNKNOWN_APP = "unknown-app"

/**
 * The report state a lane's data overrides, or null when the data's own state
 * stands. A system lane (Steps, Battery) has no app to name: the system itself
 * supplies the value, and its default data carries no source. Only an app lane
 * with a nameless value is suspicious.
 */
internal fun reportOverride(
    hasProvider: Boolean,
    hasValue: Boolean,
    hasSource: Boolean,
    borrowed: Boolean,
): String? = when {
    borrowed && hasValue -> STATE_OTHER_APP
    hasValue && !hasSource && hasProvider -> STATE_UNKNOWN_APP
    else -> null
}

/**
 * The app name the report carries. A system lane's default data has no provider
 * to name, so the watch itself is the answer; an app lane with no source stays
 * blank and the phone says it cannot name the app.
 */
internal fun reportAppLabel(app: String, hasProvider: Boolean, hasValue: Boolean): String =
    app.ifBlank { if (!hasProvider && hasValue) "the watch" else "" }
