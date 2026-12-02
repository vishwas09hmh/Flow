package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.data.model.Channel
import io.github.aedev.flow.data.model.Playlist
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.renderer.FEED_ITEM_PARSERS
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import io.github.aedev.flow.innertube.pages.renderer.forEachObject
import io.github.aedev.flow.innertube.pages.renderer.parseDurationText
import io.github.aedev.flow.innertube.pages.renderer.toFeedItem
import io.github.aedev.flow.innertube.pages.renderer.videoOrNull
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Resilient parsers for authenticated main-site YouTube browse endpoints:
 * - `FEwhat_to_watch` (home feed)
 * - `FEchannels` (subscriptions list)
 * - `FEhistory` (watch history)
 * - `FElibrary` (saved/owned playlists)
 * - `VLLL` / `VL<id>` (playlist videos)
 */
object YouTubeAccountFeedParser {
    data class VideoPage(
        val videos: List<Video>,
        val continuation: String?,
    )

    data class ChannelPage(
        val channels: List<Channel>,
        val continuation: String?,
    )

    fun parseAccountHomePage(root: JsonElement): VideoPage {
        val videos = mutableListOf<Video>()
        val seenIds = HashSet<String>()
        var continuation: String? = null
        val owner = FeedItemOwner()

        root.forEachObject { node ->
            if (continuation == null) {
                continuation = node.extractContinuationToken()
            }
            val parsed = parseVideoItem(node, owner)
            if (parsed != null && seenIds.add(parsed.id)) {
                videos += parsed
            }
        }
        return VideoPage(videos = videos, continuation = continuation)
    }

    fun parseHistoryVideos(root: JsonElement): VideoPage = parseAccountHomePage(root)

    fun parsePlaylistVideos(root: JsonElement): VideoPage {
        val videos = mutableListOf<Video>()
        val seenIds = HashSet<String>()
        var continuation: String? = null
        val owner = FeedItemOwner()

        root.forEachObject { node ->
            if (continuation == null) {
                continuation = node.extractContinuationToken()
            }
            val playlistVideo = node["playlistVideoRenderer"].objectOrNull()?.toPlaylistVideo()
            val candidate = playlistVideo ?: parseVideoItem(node, owner)
            if (candidate != null && seenIds.add(candidate.id)) {
                videos += candidate
            }
        }
        return VideoPage(videos = videos, continuation = continuation)
    }

    fun parseSubscribedChannels(root: JsonElement): ChannelPage {
        val channels = mutableListOf<Channel>()
        val seenIds = HashSet<String>()
        var continuation: String? = null
        val owner = FeedItemOwner()

        root.forEachObject { node ->
            if (continuation == null) {
                continuation = node.extractContinuationToken()
            }
            for (key in CHANNEL_RENDERER_KEYS) {
                val renderer = node[key].objectOrNull() ?: continue
                val channel =
                    (
                        FEED_ITEM_PARSERS[key]?.parse(renderer, owner) as? FeedItem.RelatedChannelItem
                    )?.channel ?: if (key != "lockupViewModel") renderer.toFallbackChannel() else null
                if (channel != null && channel.id.isNotBlank() && seenIds.add(channel.id)) {
                    channels += channel.copy(isSubscribed = true)
                }
            }
        }
        return ChannelPage(channels = channels, continuation = continuation)
    }

    fun parseLibraryPlaylists(root: JsonElement): List<Playlist> {
        val playlists = mutableListOf<Playlist>()
        val seenIds = HashSet<String>()
        val owner = FeedItemOwner()

        root.forEachObject { node ->
            val parsed =
                (node.toFeedItem(owner) as? FeedItem.PlaylistItem)?.playlist
                    ?: node["playlistRenderer"].objectOrNull()?.let {
                        (FEED_ITEM_PARSERS["playlistRenderer"]?.parse(it, owner) as? FeedItem.PlaylistItem)?.playlist
                    }
                    ?: node["gridPlaylistRenderer"].objectOrNull()?.let {
                        (FEED_ITEM_PARSERS["gridPlaylistRenderer"]?.parse(it, owner) as? FeedItem.PlaylistItem)?.playlist
                    }
                    ?: node["lockupViewModel"].objectOrNull()?.let {
                        (FEED_ITEM_PARSERS["lockupViewModel"]?.parse(it, owner) as? FeedItem.PlaylistItem)?.playlist
                    }
            if (parsed != null && parsed.id.isNotBlank() && seenIds.add(parsed.id)) {
                playlists += parsed
            }
        }
        return playlists
    }

    private fun parseVideoItem(
        node: JsonObject,
        owner: FeedItemOwner,
    ): Video? {
        for (key in VIDEO_WRAPPER_KEYS) {
            val child = node[key].objectOrNull() ?: continue
            val item = FEED_ITEM_PARSERS[key]?.parse(child, owner)?.videoOrNull()
            if (item != null && !item.isShort) return item
        }
        return null
    }

    private fun JsonObject.toPlaylistVideo(): Video? {
        val videoId = this["videoId"].stringOrNull()?.takeIf(String::isNotBlank) ?: return null
        val title = this["title"].youtubeText()?.takeIf(String::isNotBlank) ?: return null
        val byline = this["shortBylineText"]
        val channelName = byline.youtubeText().orEmpty()
        val channelId = byline.extractChannelId().orEmpty()
        val durationSec =
            this["lengthSeconds"].stringOrNull()?.toIntOrNull()
                ?: parseDurationText(this["lengthText"].youtubeText())
                ?: 0
        val thumb = this["thumbnail"].bestThumbnailUrl()
        return Video(
            id = videoId,
            title = title,
            channelName = channelName,
            channelId = channelId,
            thumbnailUrl = ThumbnailUrlResolver.normalizeVideoThumbnail(videoId, thumb),
            duration = durationSec,
            viewCount = 0L,
            uploadDate = "",
        )
    }

    private fun JsonObject.toFallbackChannel(): Channel? {
        val channelId =
            this["channelId"].stringOrNull()?.takeIf(String::isNotBlank)
                ?: this["navigationEndpoint"]
                    .objectOrNull()
                    ?.get("browseEndpoint")
                    .objectOrNull()
                    ?.get("browseId")
                    .stringOrNull()
                    ?.takeIf { it.startsWith("UC") }
                ?: return null
        val name =
            this["title"].youtubeText()?.takeIf(String::isNotBlank)
                ?: this["displayName"].youtubeText()?.takeIf(String::isNotBlank)
                ?: return null
        val avatar = this["thumbnail"].bestThumbnailUrl().orEmpty()
        return Channel(
            id = channelId,
            name = name,
            thumbnailUrl = avatar,
            subscriberCount = 0L,
            isSubscribed = true,
        )
    }

    private fun JsonObject.extractContinuationToken(): String? {
        this["continuationItemRenderer"]
            .objectOrNull()
            ?.get("continuationEndpoint")
            .objectOrNull()
            ?.get("continuationCommand")
            .objectOrNull()
            ?.get("token")
            .stringOrNull()
            ?.takeIf(String::isNotBlank)
            ?.let { return it }

        this["nextContinuationData"]
            .objectOrNull()
            ?.get("continuation")
            .stringOrNull()
            ?.takeIf(String::isNotBlank)
            ?.let { return it }

        return null
    }

    private fun JsonElement?.extractChannelId(): String? {
        var id: String? = null
        forEachObject { obj ->
            if (id != null) return@forEachObject
            id =
                obj["browseEndpoint"]
                    .objectOrNull()
                    ?.get("browseId")
                    .stringOrNull()
                    ?.takeIf { it.startsWith("UC") }
        }
        return id
    }

    private val VIDEO_WRAPPER_KEYS = listOf("lockupViewModel", "videoRenderer", "gridVideoRenderer")
    private val CHANNEL_RENDERER_KEYS = listOf("gridChannelRenderer", "channelRenderer", "lockupViewModel")
}
