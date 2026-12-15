package com.keepsake.wear

import android.content.ComponentName
import androidx.wear.watchface.complications.DefaultComplicationDataSourcePolicy
import androidx.wear.watchface.complications.SystemDataSources
import androidx.wear.watchface.complications.data.ComplicationType

/**
 * Where one lane's value comes from.
 *
 * The phone saves a lane by name, so the watch has to turn that name into a
 * complication source. Keeping that decision in one table, instead of inside the
 * slot builder, is what lets the report say which app a lane is really showing
 * and stops the two ends from disagreeing about what a lane means.
 */
data class LaneRoute(
    /** The name the phone writes into the face JSON. Saved, so one is never renamed. */
    val name: String,
    /** The app's complication provider, or null for a system source. */
    val provider: ComponentName? = null,
    /** The system source behind the provider: [SystemDataSources.NO_DATA_SOURCE] for none. */
    val fallback: Int = SystemDataSources.NO_DATA_SOURCE,
    /**
     * The type the default asks the provider for, and so the one it must declare
     * in its own `SUPPORTED_TYPES`. The system will not seed a default type the
     * provider does not offer: the media and assistant providers declare
     * LONG_TEXT and image types but no SHORT_TEXT, and asking for SHORT_TEXT left
     * both lanes NOT_CONFIGURED however the face was re-added.
     */
    val defaultType: ComplicationType = ComplicationType.SHORT_TEXT,
) {
    /**
     * Whether the app actually answering this slot is the one the lane names.
     *
     * A lane with no app behind it (a system feed) has nothing to compare, and a
     * slot with nothing bound is not another app's value either: the lane's state
     * already says whether it has anything. What is left is one app answering in
     * a slot that named another, and that is worth saying on any lane. On a pinned
     * lane it is a fault; on an unpinned one it can equally be the wearer's own
     * pick on the wrist, so the phone reports it and leaves the judgement there.
     */
    fun matches(source: ComponentName?): Boolean =
        provider == null || source == null || source == provider

    /** The default source policy the slot builder takes. */
    val policy: DefaultComplicationDataSourcePolicy
        get() = if (provider == null) {
            DefaultComplicationDataSourcePolicy(fallback, ComplicationType.SHORT_TEXT)
        } else {
            DefaultComplicationDataSourcePolicy(
                provider,
                defaultType,
                fallback,
                ComplicationType.SHORT_TEXT,
            )
        }
}

/**
 * The name-to-source table for every lane the phone can save.
 *
 * A name missing from this table is not a lane: it falls back to the date, which
 * is visible and reported rather than silently blank.
 */
object LaneRouting {

    private fun system(name: String, source: Int) = LaneRoute(name, fallback = source)

    /**
     * A lane filled by an app's provider. Whether the slot is fixed to that app is
     * the phone's per-lane pin, not a property of the route: pinning takes away
     * the wrist's ability to repoint the lane, so it is only ever the wearer's
     * explicit choice.
     */
    private fun app(
        name: String,
        packageName: String,
        className: String,
        fallback: Int = SystemDataSources.NO_DATA_SOURCE,
        type: ComplicationType = ComplicationType.SHORT_TEXT,
    ) = LaneRoute(name, ComponentName(packageName, className), fallback, type)

    private val routes: List<LaneRoute> = listOf(
        system("Steps", SystemDataSources.DATA_SOURCE_STEP_COUNT),
        system("Battery", SystemDataSources.DATA_SOURCE_WATCH_BATTERY),
        system("Date", SystemDataSources.DATA_SOURCE_DATE),
        system("Day", SystemDataSources.DATA_SOURCE_DAY_OF_WEEK),
        system("NextEvent", SystemDataSources.DATA_SOURCE_NEXT_EVENT),
        system("Sunrise", SystemDataSources.DATA_SOURCE_SUNRISE_SUNSET),
        system("WorldClock", SystemDataSources.DATA_SOURCE_WORLD_CLOCK),
        system("Notifications", SystemDataSources.DATA_SOURCE_UNREAD_NOTIFICATION_COUNT),
        system("AppShortcut", SystemDataSources.DATA_SOURCE_APP_SHORTCUT),
        // Weather falls back to nothing, deliberately. It used to borrow sunrise
        // and sunset, which is how a sunset time appeared under a weather label;
        // no system source means "weather". A watch without the weather app now
        // leaves the lane empty and reports why, and because a pin is optional, a
        // wearer who wants something else there can still point the slot at it.
        app(
            "Weather",
            "com.google.android.wearable.weather",
            "com.google.android.wearable.weather.complications.WeatherProviderService",
        ),
        // The clock app's three keep the date behind the provider: a missing app
        // should not leave the lane blank, and the date is visibly the date.
        app(
            "Alarm",
            "com.google.android.deskclock",
            "com.google.android.deskclock.complications.NextAlarmProviderService",
            SystemDataSources.DATA_SOURCE_DAY_AND_DATE,
        ),
        app(
            "Timer",
            "com.google.android.deskclock",
            "com.google.android.deskclock.complications.TimerProviderService",
            SystemDataSources.DATA_SOURCE_DAY_AND_DATE,
        ),
        app(
            "MoonPhase",
            "com.google.android.deskclock",
            "com.google.android.deskclock.complications.MoonPhaseProviderService",
            SystemDataSources.DATA_SOURCE_DAY_AND_DATE,
        ),
        // Both lanes ask for LONG_TEXT because their providers declare it and not
        // SHORT_TEXT: read from the installed APKs, the media provider offers
        // LARGE_IMAGE, SMALL_IMAGE and LONG_TEXT, the assistant ICON, SMALL_IMAGE and
        // LONG_TEXT. A default type a provider does not declare is never seeded, which
        // is why these two lanes stayed empty while the weather one (which does
        // declare SHORT_TEXT) filled.
        app(
            "MediaControls",
            "com.google.android.wearable.media.sessions",
            "com.google.android.clockwork.media.complication.ComplicationProviderService",
            type = ComplicationType.LONG_TEXT,
        ),
        app(
            "Gemini",
            "com.google.android.wearable.assistant",
            "com.google.android.wearable.assistant.complications.AssistantComplicationService",
            type = ComplicationType.LONG_TEXT,
        ),
    )

    /** The route for a saved lane name; an unknown name gets the date, reported. */
    fun route(name: String): LaneRoute =
        routes.firstOrNull { it.name == name }
            ?: LaneRoute(name, fallback = SystemDataSources.DATA_SOURCE_DATE)
}
