package jp.fanbox.api

import java.net.URI
import kotlinx.serialization.json.Json
import org.jsoup.Jsoup

private val embedId = Regex("[a-zA-Z0-9_-]{1,128}")
private val youtubeId = Regex("[a-zA-Z0-9_-]{11}")
private val cssBackground = Regex("""background-image\s*:\s*url\(\s*['"]?([^'"\s)]+)['"]?\s*\)""", RegexOption.IGNORE_CASE)
private val iframelyHosts = setOf("iframely.net", "cdn.iframe.ly", "iframe.ly")
private val iframelyPath = Regex("/[a-zA-Z0-9_-]{3,64}/?")
private val iframelyThumbnailPath = Regex("/[a-zA-Z0-9_-]{3,64}/thumbnail")
private val iframelyHtmlData = Regex("""\bvar\s+_l\s*=\s*\{\s*"html"\s*:\s*"""")

internal fun iframelyFrameUrl(value: String): String? {
    val normalized = value.embedUrl() ?: return null
    val uri = URI(normalized)
    if (uri.scheme != "https" || uri.port !in listOf(-1, 443) || uri.fragment != null) return null
    return normalized.takeIf {
        uri.host.lowercase() in iframelyHosts && (uri.path.matches(iframelyPath) || uri.path == "/api/iframe")
    }
}

internal fun WireEmbed.asLink(): Block.Link? {
    val id = (videoId ?: contentId)?.takeIf(embedId::matches)
    val fallback = id?.let {
        when (serviceProvider?.lowercase()) {
            "youtube" -> "https://www.youtube.com/watch?v=$it"
            "vimeo" -> "https://vimeo.com/$it"
            "booth" -> it.takeIf(String::isPostId)?.let { number -> "https://booth.pm/ja/items/$number" }
            "twitter", "x" -> it.takeIf(String::isPostId)?.let { number -> "https://x.com/i/web/status/$number" }
            "soundcloud" -> "https://soundcloud.com/$it"
            "google_forms" -> "https://docs.google.com/forms/d/e/$it/viewform"
            else -> null
        }
    }
    return contentLink(url, html, title, description, thumbnailUrl, fallback)
}

internal fun contentLink(
    url: String?, html: String?, title: String?, description: String?, thumbnail: String?, fallback: String? = null,
): Block.Link? {
    val document = html?.let { Jsoup.parseBodyFragment(it) }
    val cardTitleLink = document?.select("a.thl[href], .th a[href]")?.firstOrNull { it.attr("href").targetUrl() != null }
    val anchor = document?.select("a[href]")?.firstOrNull { it.attr("href").targetUrl() != null }
    val frames = document?.select("iframe[src], iframe[data-src], iframe[data-iframely-url]").orEmpty()
    val frameUrls = frames.flatMap { frame -> listOf(frame.attr("src"), frame.attr("data-src"), frame.attr("data-iframely-url")) }
    val frameUrl = (sequenceOf(url) + frameUrls.asSequence() +
        document?.select("[data-iframely-url], a[href]").orEmpty().asSequence().map {
            if (it.hasAttr("data-iframely-url")) it.attr("data-iframely-url") else it.attr("href")
        }).filterNotNull().firstNotNullOfOrNull(::iframelyFrameUrl)
    val link = cardTitleLink?.attr("href")?.targetUrl() ?: url?.targetUrl() ?: fallback
        ?: anchor?.attr("href")?.targetUrl() ?: frameUrls.firstNotNullOfOrNull(String::targetUrl) ?: frameUrl ?: return null
    val address = URI(link)
    val host = address.host.lowercase()
    val video = address.youtubeVideoId()
    val destination = when {
        video != null && host != "youtu.be" && address.path.startsWith("/embed/") -> "https://www.youtube.com/watch?v=$video"
        host.matchesSite("booth.pm") && address.path.endsWith("/widget") -> "https://$host${address.rawPath.removeSuffix("/widget")}"
        else -> link
    }
    val site = when {
        host.matchesSite("youtube.com") || host.matchesSite("youtube-nocookie.com") || host == "youtu.be" -> "YouTube"
        host.matchesSite("booth.pm") -> "BOOTH"
        host.matchesSite("vimeo.com") -> "Vimeo"
        host.matchesSite("soundcloud.com") -> "SoundCloud"
        host.matchesSite("spotify.com") -> "Spotify"
        host.matchesSite("twitter.com") || host.matchesSite("x.com") -> "X"
        host == "docs.google.com" && address.path.startsWith("/forms/") -> "Google フォーム"
        host.matchesSite("pixiv.net") -> "pixiv"
        host.matchesSite("fanbox.cc") -> "FANBOX"
        else -> host.removePrefix("www.")
    }
    val label = sequenceOf(
        cardTitleLink?.text(), title, document?.selectFirst("meta[property=og:title]")?.attr("content"),
        document?.selectFirst("[data-title]")?.attr("data-title"),
        document?.selectFirst("h1,h2,h3")?.text(), frames.firstOrNull()?.attr("title"), anchor?.attr("title"), anchor?.text(),
    ).mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }.firstOrNull { it != link }
    val summary = document?.selectFirst(".wt .td, .td")?.text()?.takeIf(String::isNotBlank)
        ?: description?.trim()?.takeIf(String::isNotBlank)
        ?: document?.selectFirst("meta[property=og:description],p")?.let { if (it.normalName() == "meta") it.attr("content") else it.text() }
            ?.trim()?.takeIf(String::isNotBlank)
    val background = document?.select(".em [style], .em[style]")?.firstNotNullOfOrNull { cssBackground.find(it.attr("style"))?.groupValues?.get(1) }
    val preview = sequenceOf(background, thumbnail, document?.selectFirst("meta[property=og:image]")?.attr("content"), document?.selectFirst("img[src]")?.attr("src"))
        .mapNotNull { it?.embedUrl() }.firstOrNull { previewImageAllowed(it, site) }
        ?: video?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
    return Block.Link(label?.take(240) ?: when (site) {
        "YouTube", "Vimeo" -> "$site の動画"
        else -> if (iframelyFrameUrl(link) != null) "埋め込みリンク" else site
    }, destination, preview = LinkPreview(site, summary?.take(240), preview, frameUrl.takeIf { cardTitleLink == null }))
}

private fun String.embedUrl(): String? = trim().let { value ->
    (if (value.startsWith("//")) "https:$value" else value).webUrl()
}

private fun String.targetUrl(): String? = embedUrl()?.takeUnless { URI(it).host.lowercase() in iframelyHosts }

internal fun parseIframelyCard(html: String, fallbackLink: Block.Link): Block.Link? {
    val document = Jsoup.parse(html)
    val cardHtml = document.select("script").firstNotNullOfOrNull { script -> iframelyCardMarkup(script.data()) }
    val canonical = document.selectFirst("meta[name=canonical][content]")?.attr("content")?.targetUrl()
        ?: document.selectFirst("link[rel=canonical][href]")?.attr("href")?.targetUrl()
    val target = canonical ?: fallbackLink.url.targetUrl()
    val parsed = contentLink(target, cardHtml ?: html, document.title(), null, null) ?: return null
    return parsed.takeIf { it.url.targetUrl() != null }
}

private fun iframelyCardMarkup(script: String): String? {
    val start = iframelyHtmlData.find(script)?.range?.last ?: return null
    var cursor = start + 1
    while (cursor < script.length) {
        when (script[cursor]) {
            '"' -> return runCatching { Json.decodeFromString<String>(script.substring(start, cursor + 1)) }.getOrNull()
            '\\' -> cursor += 2
            else -> cursor++
        }
    }
    return null
}

private fun String.matchesSite(site: String) = this == site || endsWith(".$site")

private fun URI.youtubeVideoId(): String? {
    val domain = host.lowercase()
    val id = when {
        domain == "youtu.be" -> path.trim('/')
        domain.matchesSite("youtube.com") || domain.matchesSite("youtube-nocookie.com") -> when {
            path.startsWith("/embed/") || path.startsWith("/shorts/") || path.startsWith("/live/") -> path.trim('/').substringAfter('/')
            path == "/watch" -> rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
            else -> null
        }
        else -> null
    }
    return id?.takeIf(youtubeId::matches)
}

private fun previewImageAllowed(url: String, site: String): Boolean {
    val image = URI(url)
    if (image.scheme != "https" || image.port !in listOf(-1, 443)) return false
    if (image.host.lowercase() in iframelyHosts && image.path.matches(iframelyThumbnailPath)) return true
    return when (site) {
        "YouTube" -> image.host.lowercase().matchesSite("ytimg.com")
        "BOOTH" -> image.host.equals("booth.pximg.net", ignoreCase = true)
        else -> false
    }
}
