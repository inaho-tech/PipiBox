package jp.fanbox.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FanboxContractTest {
    @Test
    fun usesThePublisherLinkAndMetadataInsideTheIframelyCard() {
        val frame = "https://iframely.net/eN2Udka"
        val target = "https://confetto.booth.pm/"
        val html = """<body onload="main()"><div class="wf">
          <div class="em"><a href="$target" aria-hidden="true" style="background-image: url('$frame/thumbnail?img=1x1&amp;maxwidth=1280');"></a></div>
          <div class="wt"><div class="th"><a class="thl" href="$target">Confetto-BOOTH - BOOTH</a></div>
          <div class="td">Confetto の通販ページです。</div></div>
        </div></body>"""
        val iframe = """<iframe src="${frame.removePrefix("https:")}"></iframe>"""
        val stub = requireNotNull(contentLink(null, iframe, null, null, null))
        assertEquals(frame, stub.preview?.iframeUrl)
        val resolved = requireNotNull(parseIframelyCard(html, stub))
        assertEquals(target, resolved.url)
        assertEquals("Confetto-BOOTH - BOOTH", resolved.title)
        assertEquals(LinkPreview("BOOTH", "Confetto の通販ページです。", "$frame/thumbnail?img=1x1&maxwidth=1280"), resolved.preview)
        assertEquals(resolved, contentLink(frame, html, null, null, null))
        val hostedHtml = """<html><head><meta name="canonical" content="$target"/><title>Confetto-BOOTH - BOOTH</title>
            <script>var _l = {"html":${Json.encodeToString(html)}};</script></head><body></body></html>"""
        assertEquals(resolved, parseIframelyCard(hostedHtml, stub))
        assertEquals(null, iframelyFrameUrl("https://iframely.net.example.org/eN2Udka"))
    }

    @Test
    fun rendersProviderEmbedsAndHtmlCardsAsLinksWithPreviewMetadata() {
        val raw = Json.parseToJsonElement("""{
          "id":"61","creatorId":"example","title":"お知らせ","feeRequired":0,"isRestricted":false,"hasAdultContent":false,
          "body":{
            "blocks":[{"type":"embed","embedId":"yt"},{"type":"url_embed","urlEmbedId":"shop"},
              {"type":"url_embed","urlEmbedId":"site"},{"type":"url_embed","urlEmbedId":"invalid"}],
            "embedMap":{"yt":{"serviceProvider":"youtube","contentId":"AbCdEf12345"}},
            "urlEmbedMap":{
              "shop":{"type":"html.card","html":"<a href='https://sample.booth.pm/items/123'><h2>新刊</h2><img src='https://booth.pximg.net/sample.jpg'><p>作品集</p></a>"},
              "site":{"type":"default","url":"https://example.org/details","title":"作品の詳細","thumbnailUrl":"https://example.org/image.png"},
              "invalid":{"type":"html","html":"<script src='https://example.org/script.js'></script><iframe src='javascript:alert(1)'></iframe>"}
            }
          }
        }""").jsonObject
        val content = buildPostDetail(raw).content
        val (youtube, shop, site) = content.filterIsInstance<Block.Link>()
        assertEquals("https://www.youtube.com/watch?v=AbCdEf12345", youtube.url)
        assertEquals(LinkPreview("YouTube", thumbnail = "https://i.ytimg.com/vi/AbCdEf12345/hqdefault.jpg"), youtube.preview)
        assertEquals("https://sample.booth.pm/items/123", shop.url)
        assertEquals("新刊", shop.title)
        assertEquals(LinkPreview("BOOTH", "作品集", "https://booth.pximg.net/sample.jpg"), shop.preview)
        assertEquals("作品の詳細", site.title)
        assertEquals(LinkPreview("example.org"), site.preview)
        assertEquals(Block.External, content.last())
    }

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun selectsTheExactOfficialCheckoutPageForThePlan() {
        val response = """{"id":"36738","title":"応援","fee":100,"hasAdultContent":false}"""
        val plan = json.decodeFromString<WirePlan>(response).domain()!!
        assertEquals("36738", plan.id)
        assertEquals("https://www.fanbox.cc/@sample/plans/36738", creatorPlanUrl("sample", plan.id!!))
        assertNull(creatorPlanUrl("sample", "36738/../plans"))
        assertNull(creatorPlanUrl("other.fanbox.cc", "36738"))
    }

    @Test
    fun supportButtonUsesTheCreatorsAbsolutePlansUrl() {
        assertEquals("https://www.fanbox.cc/@sample/plans", creatorPlansUrl("sample"))
    }

    @Test
    fun parsesBothOfficialCreatorUrlStyles() {
        assertEquals(FanboxTarget.Creator("official"), FanboxTarget.parse("https://official.fanbox.cc/"))
        assertEquals(FanboxTarget.Post("13065585"), FanboxTarget.parse("https://www.fanbox.cc/@official/posts/13065585"))
    }

    @Test
    fun rejectsLookalikeAndCredentialBearingLinks() {
        assertNull(FanboxTarget.parse("https://official.fanbox.cc.example.org/posts/13065585"))
        assertNull(FanboxTarget.parse("https://external.example@official.fanbox.cc/posts/13065585"))
        assertNull(FanboxTarget.parse("https://official.fanbox.cc:8443/posts/13065585"))
        assertNull(FanboxTarget.parse("https://fanbox.cc/about"))
        assertNull(FanboxTarget.parse("http://official.fanbox.cc/posts/13065585"))
    }

    @Test
    fun preventsUnknownPermissionsFromExposingPostPreviews() {
        val restricted = json.decodeFromString<WirePost>(
            """{"id":"10","creatorId":"official","title":"Restricted","feeRequired":500,"isRestricted":true,"hasAdultContent":false,"excerpt":"Hidden","coverImageUrl":"https://example.org/image.jpg"}"""
        ).domain()!!
        assertFalse(restricted.canRead)
        assertNull(restricted.excerpt)
        assertNull(restricted.cover)

        val unclassified = json.decodeFromString<WirePost>(
            """{"id":"11","creatorId":"official","title":"Unclassified","feeRequired":0,"isRestricted":false}"""
        )
        assertNull(unclassified.domain())
        assertTrue(unclassified.copy(hasAdultContent = false).domain()!!.canRead)
        assertFalse(unclassified.copy(hasAdultContent = false, isRestricted = null).domain()!!.canRead)
    }

    @Test
    fun mergesPlainAndFormattedLinksWithoutOverlappingRanges() {
        val body = "説明https://example.org/wiki/(a)。文中 http://example.net! www.example.com"
        val explicit = LinkSpan(2, "https://example.org/wiki/(a)".length, "https://fanbox.cc/posts/63")
        val links = webLinkSpans(body, listOf(explicit))
        assertEquals(listOf("https://fanbox.cc/posts/63", "http://example.net", "https://www.example.com"), links.map { it.url })
        assertEquals("http://example.net", body.substring(links[1].offset, links[1].offset + links[1].length))
        assertEquals(FanboxTarget.Post("63"), FanboxTarget.parse(links.first().url))
        assertNull("javascript:alert(1)".webUrl())
    }

    @Test
    fun parsesOfficialPostCardsWithNoSeparateUrlAndWithholdsRestrictedPreviews() {
        val raw = json.parseToJsonElement("""
            {
              "id":"61","creatorId":"official","title":"Article","feeRequired":0,
              "isRestricted":false,"hasAdultContent":false,
              "body":{
                "blocks":[{"type":"url_embed","urlEmbedId":"ref"},{"type":"url_embed","urlEmbedId":"restricted"}],
                "urlEmbedMap":{
                  "ref":{"type":"fanbox.post","postInfo":{
                    "id":"62","creatorId":"other","title":"Linked post","feeRequired":0,"isRestricted":false,
                    "hasAdultContent":false,"excerpt":"A preview","coverImageUrl":"https://downloads.fanbox.cc/images/post/62/cover.jpg"
                  }},
                  "restricted":{"type":"fanbox.post","postInfo":{
                    "id":"63","creatorId":"other","title":"Members post","feeRequired":500,"isRestricted":true,
                    "hasAdultContent":false,"excerpt":"Hidden","coverImageUrl":"https://downloads.fanbox.cc/images/post/63/cover.jpg"
                  }}
                }
              }
            }
        """).jsonObject
        val blocks = buildPostDetail(raw).content.filterIsInstance<Block.Link>()
        assertEquals(2, blocks.size)
        assertEquals(FanboxTarget.Post("62"), FanboxTarget.parse(blocks[0].url))
        assertEquals("Linked post", blocks[0].title)
        assertEquals("A preview", blocks[0].embeddedPost?.excerpt)
        assertTrue(blocks[0].embeddedPost?.cover?.endsWith("cover.jpg") == true)
        assertNull(blocks[1].embeddedPost?.excerpt)
        assertNull(blocks[1].embeddedPost?.cover)
    }

    @Test
    fun retainsTheAuthorizedCreatorAvatarWithoutSerializingItInTheLocalProfile() {
        val url = "https://downloads.fanbox.cc/images/creator/42/profile.png"
        val creator = json.decodeFromString<WireCreator>(
            """{"creatorId":"sample","user":{"name":"Sample","iconUrl":"$url"},"hasAdultContent":true}"""
        )
        assertNull(creator.domain())
        val allowed = creator.domain(allowAdultProfile = true, authenticated = true)!!
        assertEquals(url, allowed.accountIcon?.url)
        assertNull(allowed.icon)
        assertFalse(json.encodeToString(allowed).contains(url))
    }
}

