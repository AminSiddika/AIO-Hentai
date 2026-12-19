package com.aiohentai.cs.sites.thejoidatabase

import com.aiohentai.cs.compat.MediaVideo

import com.aiohentai.cs.compat.AnimeFilterList
import com.aiohentai.cs.compat.AnimesPage
import com.aiohentai.cs.compat.SAnime
import com.aiohentai.cs.compat.SEpisode
import com.aiohentai.cs.compat.Video
import com.aiohentai.cs.compat.AnimeHttpSource
import com.aiohentai.cs.compat.GET
import com.aiohentai.cs.compat.asJsoup
import okhttp3.Request
import okhttp3.Response
import java.net.URLEncoder

class TheJoiDatabase : AnimeHttpSource() {

    override val name = "@JalebiBae - The JOI Database"
    override val id: Long = 3496703588188214876L
    override val baseUrl = "https://the-joi-database.com"
    init {
        MediaVideo.referer = "$baseUrl/"
    }
    override val lang = "en"
    override val supportsLatest = true

    override fun popularAnimeRequest(page: Int): Request = GET(listUrl(page), headers)

    override fun popularAnimeParse(response: Response): AnimesPage = parseList(response)

    override fun latestUpdatesRequest(page: Int): Request = GET(listUrl(page), headers)

    override fun latestUpdatesParse(response: Response): AnimesPage = parseList(response)

    override fun searchAnimeRequest(page: Int, query: String, filters: AnimeFilterList): Request {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = if (page <= 1) "$baseUrl/posts?query=$encoded" else "$baseUrl/posts?query=$encoded&page=$page"
        return GET(url, headers)
    }

    override fun searchAnimeParse(response: Response): AnimesPage = parseList(response)

    private fun listUrl(page: Int): String =
        if (page <= 1) "$baseUrl/posts" else "$baseUrl/posts?page=$page"

    private fun parseList(response: Response): AnimesPage {
        val doc = response.asJsoup()
        val seen = LinkedHashSet<String>()
        val items = doc.select("a[href^=/posts/][href]")
            .mapNotNull { link ->
                val href = link.absUrl("href").ifBlank { link.attr("href") }
                if (!POST_PATH.matches(href) && !POST_ABS.matches(href)) return@mapNotNull null
                if (!seen.add(href)) return@mapNotNull null
                val card = link.closest("[data-id]") ?: link.parent()?.parent() ?: link
                val img = card.selectFirst("img")
                val title = img?.attr("alt")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: card.selectFirst("p[title]")?.attr("title")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: link.text().trim().ifBlank { img?.attr("alt")?.trim().orEmpty() }
                SAnime.create().apply {
                    setUrlWithoutDomain(href)
                    this.title = title
                    thumbnail_url = img?.absUrl("src")?.ifBlank { img.attr("srcset").substringBefore(' ').trim() }
                }
            }
            .distinctBy { it.url }

        val current = Regex("[?&]page=(\\d+)").find(response.request.url.toString())
            ?.groupValues?.get(1)?.toIntOrNull() ?: 1
        val isSearch = response.request.url.toString().contains("query=")
        val html = doc.html()
        val totalSize = Regex("""totalSize:(\d+)""").find(html)?.groupValues?.get(1)?.toIntOrNull()
        val hasNext = if (isSearch) {
            if (totalSize != null) current * PAGE_SIZE < totalSize else items.isNotEmpty()
        } else {
            // Unfiltered listings are personalised/anonymous feeds and are fetched as a single page.
            false
        }
        return AnimesPage(items, hasNext)
    }

    override fun animeDetailsParse(response: Response): SAnime {
        val doc = response.asJsoup()
        val title = doc.selectFirst("h1")?.text()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")
                ?.substringBefore(" - The joi Database").orEmpty()
        return SAnime.create().apply {
            this.title = title
            thumbnail_url = doc.selectFirst("meta[property=og:image]")?.attr("content")
            genre = doc.select("a[href*='query='], a[href*='term='], a[href*='/tags/']")
                .map { it.text().trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(", ")
            description = doc.selectFirst("meta[name=description]")?.attr("content")
            status = SAnime.COMPLETED
            initialized = true
        }
    }

    override fun episodeListParse(response: Response): List<SEpisode> = listOf(
        SEpisode.create().apply {
            setUrlWithoutDomain(response.request.url.toString())
            name = "Full Video"
            episode_number = 1f
        },
    )

    override fun videoListParse(response: Response): List<Video> {
        val html = response.asJsoup().html()
        val path = HLS.find(html)?.groupValues?.get(1)
            ?: HLS_DATA.find(html)?.groupValues?.get(1)
            ?: return emptyList()
        val url = if (path.startsWith("http")) path else baseUrl + path
        return listOf(MediaVideo.create(url, "HLS", url))
    }

    companion object {
        private val POST_PATH = Regex("^/posts/\\d+/?$")
        private val POST_ABS = Regex("^https?://[^/]+/posts/\\d+/?$")
        private val HLS = Regex("""contentUrl:"(https?://[^"]+\.m3u8[^"]*)"""")
        private val HLS_DATA = Regex("""data-hls-source="([^"]+)"""")
        private const val PAGE_SIZE = 24
    }
}
