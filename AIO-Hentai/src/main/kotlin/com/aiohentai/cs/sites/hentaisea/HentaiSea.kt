package com.aiohentai.cs.sites.hentaisea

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

class HentaiSea : AnimeHttpSource() {

    override val name = "@JalebiBae - HentaiSea"
    override val id: Long = 6673811530837040275L
    override val baseUrl = "https://hentaisea.com"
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
        val url = if (page <= 1) "$baseUrl/search?q=$encoded" else "$baseUrl/search?q=$encoded&page=$page"
        return GET(url, headers)
    }

    override fun searchAnimeParse(response: Response): AnimesPage = parseList(response)

    override fun genrePageUrl(path: String, page: Int): String {
        val base = if (path.startsWith("http")) path else baseUrl.trimEnd('/') + "/" + path.trimStart('/')
        return if (page <= 1) base else "$base?page=$page"
    }

    private fun listUrl(page: Int): String =
        if (page <= 1) "$baseUrl/videos" else "$baseUrl/videos?page=$page"

    private fun parseList(response: Response): AnimesPage {
        val doc = response.asJsoup()
        val items = doc.select("article.card")
            .mapNotNull { card ->
                val link = card.selectFirst("h3.card__title a[href]")
                    ?: card.selectFirst("a.card__thumb[href]")
                    ?: return@mapNotNull null
                val href = link.absUrl("href").ifBlank { link.attr("href") }
                if (href.isBlank()) return@mapNotNull null
                val img = card.selectFirst("img")
                SAnime.create().apply {
                    setUrlWithoutDomain(href)
                    title = link.text().trim().ifBlank { img?.attr("alt")?.trim().orEmpty() }
                    thumbnail_url = img?.absUrl("src")?.ifBlank { img.attr("srcset").substringBefore(' ').trim() }
                }
            }
            .distinctBy { it.url }

        val current = Regex("[?&]page=(\\d+)").find(response.request.url.toString())
            ?.groupValues?.get(1)?.toIntOrNull() ?: 1
        val hasNext = doc.select("nav.pager a[rel=next]").isNotEmpty() ||
            doc.select("nav.pager a[href]").any { link ->
                Regex("[?&]page=(\\d+)").find(link.attr("href"))
                    ?.groupValues?.get(1)?.toIntOrNull()?.let { it > current } == true
            }
        return AnimesPage(items, hasNext)
    }

    override fun animeDetailsParse(response: Response): SAnime {
        val doc = response.asJsoup()
        return SAnime.create().apply {
            title = doc.selectFirst("h1")?.text()?.trim().orEmpty()
            thumbnail_url = doc.selectFirst("meta[property=og:image]")?.attr("content")
            genre = doc.select("a[href^='/tag/']")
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
        val doc = response.asJsoup()
        val player = doc.selectFirst("#player[data-src]")
            ?: doc.selectFirst("[data-src][data-id]")
            ?: return emptyList()
        val src = player.attr("data-src").trim()
        if (src.isBlank()) return emptyList()
        val url = if (src.startsWith("http")) src else "$baseUrl/${src.trimStart('/')}"
        return listOf(proxyVideo(url, "MP4"))
    }

    private fun proxyVideo(url: String, label: String): Video {
        val videoHeaders = headers.newBuilder()
            .set("Referer", "$baseUrl/")
            .set(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/124.0 Safari/537.36",
            )
            .build()
        return MediaVideo.create(url, label, url, videoHeaders)
    }

    companion object {
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    }
}
