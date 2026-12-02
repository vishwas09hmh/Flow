package io.github.aedev.flow.innertube.pages

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeAccountFeedParserTest {
    @Test
    fun `parseAccountHomePage extracts videos and continuation token`() {
        val json =
            Json.parseToJsonElement(
                """
                {
                  "contents": {
                    "twoColumnBrowseResultsRenderer": {
                      "tabs": [{
                        "tabRenderer": {
                          "content": {
                            "richGridRenderer": {
                              "contents": [
                                {
                                  "richItemRenderer": {
                                    "content": {
                                      "videoRenderer": {
                                        "videoId": "dQw4w9WgXcQ",
                                        "title": { "runs": [{ "text": "Synced Video Title" }] },
                                        "ownerText": {
                                          "runs": [{
                                            "text": "Test Channel",
                                            "navigationEndpoint": {
                                              "browseEndpoint": { "browseId": "UC1234567890" }
                                            }
                                          }]
                                        },
                                        "lengthText": { "simpleText": "4:20" }
                                      }
                                    }
                                  }
                                },
                                {
                                  "continuationItemRenderer": {
                                    "continuationEndpoint": {
                                      "continuationCommand": { "token": "next_home_tok" }
                                    }
                                  }
                                }
                              ]
                            }
                          }
                        }
                      }]
                    }
                  }
                }
                """.trimIndent(),
            )

        val page = YouTubeAccountFeedParser.parseAccountHomePage(json)
        assertEquals(1, page.videos.size)
        assertEquals("dQw4w9WgXcQ", page.videos[0].id)
        assertEquals("Synced Video Title", page.videos[0].title)
        assertEquals("Test Channel", page.videos[0].channelName)
        assertEquals("UC1234567890", page.videos[0].channelId)
        assertEquals("next_home_tok", page.continuation)
    }

    @Test
    fun `parseSubscribedChannels extracts channels and continuation`() {
        val json =
            Json.parseToJsonElement(
                """
                {
                  "items": [
                    {
                      "channelRenderer": {
                        "channelId": "UCabcdefghij",
                        "title": { "simpleText": "Subscribed Creator" },
                        "thumbnail": { "thumbnails": [{ "url": "https://yt3.ggpht.com/avatar.jpg" }] }
                      }
                    },
                    {
                      "continuationItemRenderer": {
                        "continuationEndpoint": {
                          "continuationCommand": { "token": "next_subs_tok" }
                        }
                      }
                    }
                  ]
                }
                """.trimIndent(),
            )

        val page = YouTubeAccountFeedParser.parseSubscribedChannels(json)
        assertEquals(1, page.channels.size)
        assertEquals("UCabcdefghij", page.channels[0].id)
        assertEquals("Subscribed Creator", page.channels[0].name)
        assertEquals("next_subs_tok", page.continuation)
    }

    @Test
    fun `parseSubscribedChannels parses channel lockupViewModel and ignores video lockupViewModel`() {
        val json =
            Json.parseToJsonElement(
                """
                {
                  "items": [
                    {
                      "lockupViewModel": {
                        "contentId": "UCchannelLockup1",
                        "contentType": "LOCKUP_CONTENT_TYPE_CHANNEL",
                        "metadata": {
                          "lockupMetadataViewModel": {
                            "title": { "content": "Lockup Subscribed Channel" }
                          }
                        }
                      }
                    },
                    {
                      "lockupViewModel": {
                        "contentId": "vidLockup123",
                        "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                        "metadata": {
                          "lockupMetadataViewModel": {
                            "title": { "content": "Unrelated Video" }
                          }
                        }
                      }
                    }
                  ]
                }
                """.trimIndent(),
            )

        val page = YouTubeAccountFeedParser.parseSubscribedChannels(json)
        assertEquals(1, page.channels.size)
        assertEquals("UCchannelLockup1", page.channels[0].id)
        assertEquals("Lockup Subscribed Channel", page.channels[0].name)
    }

    @Test
    fun `parsePlaylistVideos handles playlistVideoRenderer without continuation`() {
        val json =
            Json.parseToJsonElement(
                """
                {
                  "contents": [
                    {
                      "playlistVideoRenderer": {
                        "videoId": "abc123XYZ00",
                        "title": { "runs": [{ "text": "Liked Track" }] },
                        "shortBylineText": {
                          "runs": [{
                            "text": "Artist Name",
                            "navigationEndpoint": {
                              "browseEndpoint": { "browseId": "UCartist0001" }
                            }
                          }]
                        },
                        "lengthSeconds": "215"
                      }
                    }
                  ]
                }
                """.trimIndent(),
            )

        val page = YouTubeAccountFeedParser.parsePlaylistVideos(json)
        assertEquals(1, page.videos.size)
        assertEquals("abc123XYZ00", page.videos[0].id)
        assertEquals("Liked Track", page.videos[0].title)
        assertEquals("Artist Name", page.videos[0].channelName)
        assertEquals("UCartist0001", page.videos[0].channelId)
        assertEquals(215, page.videos[0].duration)
        assertNull(page.continuation)
    }
}
