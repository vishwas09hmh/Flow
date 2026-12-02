package io.github.aedev.flow.data.account

/**
 * Controls how the Home feed blends authenticated YouTube recommendations with Flow's local
 * [io.github.aedev.flow.data.recommendation.FlowNeuroEngine] and feed settings.
 */
enum class HomeFeedSourceMode(
    val storageKey: String,
) {
    /**
     * Pulls authenticated YouTube home candidates and blends/re-ranks them alongside subscriptions
     * and local discovery through FlowNeuroEngine and Flow's taste/topic/content filters.
     */
    HYBRID("hybrid"),

    /**
     * Pure on-device FlowNeuroEngine discovery + subscriptions (never queries YouTube's home feed).
     */
    FLOW_NEURO("flow_neuro"),

    /**
     * Direct authenticated YouTube home feed ordering while still honoring Flow's channel blocks,
     * content filters, Shorts toggles, and hide-watched preferences.
     */
    YOUTUBE_FEED("youtube_feed"),
    ;

    companion object {
        fun fromStorageKey(value: String?): HomeFeedSourceMode = entries.firstOrNull { it.storageKey == value } ?: HYBRID
    }
}
