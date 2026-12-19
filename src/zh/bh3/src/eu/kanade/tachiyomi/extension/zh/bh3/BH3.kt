package eu.kanade.tachiyomi.extension.zh.bh3

import android.app.Application
import android.content.SharedPreferences
import androidx.preference.EditTextPreference
import androidx.preference.PreferenceScreen
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import okhttp3.Request
import org.json.JSONArray
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class BH3 : HttpSource(), ConfigurableSource {

    override val name = "私人漫画库"
    override val lang = "zh"
    override val supportsLatest = false

    private val preferences: SharedPreferences by lazy {
        Injekt.get<Application>().getSharedPreferences("source_$id", 0x0000)
    }

    override val baseUrl: String
        get() {
            val raw = preferences.getString("server_url", "http://127.0.0.1:8000")!!.trim()
            val withScheme = if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
                raw
            } else {
                "http://$raw"
            }
            return withScheme.trimEnd('/')
        }

    // --- 1. 内存缓存状态（默认缓存 30 秒，切换过滤或连续搜索无需重复拉取全库） ---
    private data class CachedEntry(
        val manga: SManga,
        val sourceName: String,
    )

    @Volatile
    private var cachedEntries: List<CachedEntry> = emptyList()

    @Volatile
    private var cacheTimestamp: Long = 0L

    @Volatile
    private var cachedBaseUrl: String = ""

    private val cacheTtlMs = 30_000L

    // --- 2. URL 安全拼接与特殊字符修复（避免 ?file= 被双重转义为 %3Ffile%3D） ---
    private fun buildSafeUrl(rawPath: String?): String {
        if (rawPath.isNullOrBlank() || rawPath == "null") return ""
        val clean = rawPath.trim()
            .replace("%3F", "?", ignoreCase = true)
            .replace("%3D", "=", ignoreCase = true)
            .replace("%26", "&", ignoreCase = true)
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            return clean
        }
        val normalized = if (clean.startsWith("/")) clean else "/$clean"
        return "$baseUrl$normalized"
    }

    private fun simpleGet(url: String): String {
        val request = Request.Builder().url(url).headers(headers).build()
        return client.newCall(request).execute().use { it.body.string() }
    }

    @Synchronized
    private fun fetchAllEntries(forceRefresh: Boolean = false): List<CachedEntry> {
        val now = System.currentTimeMillis()
        val currentBase = baseUrl
        if (
            !forceRefresh &&
            cachedEntries.isNotEmpty() &&
            cachedBaseUrl == currentBase &&
            (now - cacheTimestamp) < cacheTtlMs
        ) {
            return cachedEntries
        }

        val array = JSONArray(simpleGet("$currentBase/manga"))
        val list = mutableListOf<CachedEntry>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val sourceName = obj.optString("source", "").trim().ifEmpty { "未分类" }
            val coverUrl = buildSafeUrl(obj.optString("cover", ""))

            val manga = SManga.create().apply {
                url = "/chapters/${obj.getString("id")}"
                title = obj.getString("title")
                author = sourceName
                genre = sourceName
                if (coverUrl.isNotEmpty()) {
                    thumbnail_url = coverUrl
                }
                status = SManga.COMPLETED
            }
            list.add(CachedEntry(manga = manga, sourceName = sourceName))
        }

        cachedEntries = list
        cacheTimestamp = now
        cachedBaseUrl = currentBase
        return list
    }

    // 1. 获取书单（热门页：强制刷新缓存，保证下拉刷新能拿到手机 A 最新入库漫画）
    override suspend fun getPopularManga(page: Int): MangasPage {
        val entries = fetchAllEntries(forceRefresh = true)
        return MangasPage(entries.map { it.manga }, false)
    }

    // 2. 搜索与来源（source）分类筛选 + 排序
    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage {
        val entries = fetchAllEntries(forceRefresh = false)

        var selectedSource = "全部"
        var sortIndex = 0

        filters.forEach { filter ->
            when (filter) {
                is SourceFilter -> selectedSource = filter.values[filter.state]
                is SortFilter -> sortIndex = filter.state
                else -> {}
            }
        }

        var filtered = entries.asSequence()

        // 按 source 来源筛选
        if (selectedSource != "全部") {
            filtered = filtered.filter { it.sourceName == selectedSource }
        }

        // 按关键词匹配（同时支持匹配漫画标题或来源名称）
        val q = query.trim()
        if (q.isNotEmpty()) {
            filtered = filtered.filter {
                it.manga.title.contains(q, ignoreCase = true) ||
                    it.sourceName.contains(q, ignoreCase = true)
            }
        }

        val resultList = filtered.map { it.manga }.toList()

        // 排序方式
        val sorted = when (sortIndex) {
            1 -> resultList.reversed()
            2 -> resultList.sortedBy { it.title.lowercase() }
            else -> resultList
        }

        return MangasPage(sorted, false)
    }

    override suspend fun getLatestUpdates(page: Int): MangasPage = throw UnsupportedOperationException()

    // 3. 获取漫画详情与章节列表
    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val updatedChapters = if (fetchChapters) {
            val array = JSONArray(simpleGet("$baseUrl${manga.url}"))
            val list = mutableListOf<SChapter>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    SChapter.create().apply {
                        url = "/pages/${obj.getString("id")}"
                        name = obj.getString("name")
                        chapter_number = (i + 1).toFloat()
                    },
                )
            }
            list.reversed()
        } else {
            chapters
        }
        return SMangaUpdate(manga, updatedChapters)
    }

    // 4. 获取页面图片列表（使用 buildSafeUrl 防止特殊字符编码报错）
    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val array = JSONArray(simpleGet("$baseUrl${chapter.url}"))
        val pages = mutableListOf<Page>()
        for (i in 0 until array.length()) {
            val imgUrl = buildSafeUrl(array.getString(i))
            if (imgUrl.isNotEmpty()) {
                pages.add(Page(i, "", imgUrl))
            }
        }
        return pages
    }

    override suspend fun getImageUrl(page: Page): String = buildSafeUrl(page.imageUrl)
    override fun getMangaUrl(manga: SManga): String = "$baseUrl${manga.url}"
    override fun getChapterUrl(chapter: SChapter): String = "$baseUrl${chapter.url}"

    // --- 3. 动态筛选器菜单（自动根据已缓存书单的 source 生成选项） ---
    override fun getFilterList(): FilterList {
        val dynamicSources = cachedEntries
            .map { it.sourceName }
            .distinct()
        val sourceOptions = (listOf("全部") + dynamicSources).toTypedArray()

        return FilterList(
            Filter.Header("提示：先打开一次热门书单即可自动加载所有来源分类"),
            SourceFilter(sourceOptions),
            SortFilter(arrayOf("默认顺序", "倒序排列", "标题名称 (A-Z)")),
        )
    }

    private class SourceFilter(values: Array<String>) : Filter.Select<String>("按来源筛选", values)
    private class SortFilter(values: Array<String>) : Filter.Select<String>("排序方式", values)

    // 5. 扩展设置界面：允许随时修改手机 A 的 IP 地址（修改后自动清空旧缓存）
    override fun setupPreferenceScreen(screen: PreferenceScreen) {
        EditTextPreference(screen.context).apply {
            key = "server_url"
            title = "手机 A 服务器地址"
            summary = "本机测试填 http://127.0.0.1:8000 ，其他设备填手机A局域网IP"
            setDefaultValue("http://127.0.0.1:8000")
            setOnPreferenceChangeListener { _, _ ->
                cachedEntries = emptyList()
                cacheTimestamp = 0L
                true
            }
        }.let(screen::addPreference)
    }
}
