package eu.kanade.tachiyomi.extension.zh.bh3

import android.app.Application
import android.content.SharedPreferences
import androidx.preference.EditTextPreference
import androidx.preference.PreferenceScreen
import eu.kanade.tachiyomi.source.ConfigurableSource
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

    override val name = "手机A本地同步"
    override val lang = "zh"
    override val supportsLatest = false

    private val preferences: SharedPreferences by lazy {
        Injekt.get<Application>().getSharedPreferences("source_$id", 0x0000)
    }

    override val baseUrl: String
        get() = preferences.getString("server_url", "http://127.0.0.1:8000")!!.trimEnd('/')

    private fun simpleGet(url: String): String {
        val request = Request.Builder().url(url).headers(headers).build()
        return client.newCall(request).execute().use { it.body.string() }
    }

    // 1. 获取书单（含封面）
    override suspend fun getPopularManga(page: Int): MangasPage {
        val array = JSONArray(simpleGet("$baseUrl/manga"))
        val mangas = mutableListOf<SManga>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val coverPath = obj.optString("cover", "")
            mangas.add(
                SManga.create().apply {
                    url = "/chapters/${obj.getString("id")}"
                    title = obj.getString("title")
                    author = obj.optString("source", "")
                    if (coverPath.isNotEmpty() && coverPath != "null") {
                        thumbnail_url = "$baseUrl$coverPath"
                    }
                    status = SManga.COMPLETED
                },
            )
        }
        return MangasPage(mangas, false)
    }

    // 2. 搜索功能
    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage {
        val all = getPopularManga(page).mangas
        if (query.isBlank()) return MangasPage(all, false)
        return MangasPage(all.filter { it.title.contains(query, ignoreCase = true) }, false)
    }

    override suspend fun getLatestUpdates(page: Int): MangasPage = throw UnsupportedOperationException()

    // 3. 获取漫画详情与章节列表
    override suspend fun getMangaUpdate(manga: SManga, chapters: List<SChapter>, fetchDetails: Boolean, fetchChapters: Boolean): SMangaUpdate {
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

    // 4. 获取页面图片列表
    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val array = JSONArray(simpleGet("$baseUrl${chapter.url}"))
        val pages = mutableListOf<Page>()
        for (i in 0 until array.length()) {
            val imgPath = array.getString(i)
            pages.add(Page(i, "", "$baseUrl$imgPath"))
        }
        return pages
    }

    override suspend fun getImageUrl(page: Page): String = page.imageUrl!!
    override fun getMangaUrl(manga: SManga): String = "$baseUrl${manga.url}"
    override fun getChapterUrl(chapter: SChapter): String = "$baseUrl${chapter.url}"

    // 5. 扩展设置界面：允许随时修改手机 A 的 IP 地址
    override fun setupPreferenceScreen(screen: PreferenceScreen) {
        EditTextPreference(screen.context).apply {
            key = "server_url"
            title = "手机 A 服务器地址"
            summary = "本机测试填 http://127.0.0.1:8000 ，其他设备填手机A局域网IP"
            setDefaultValue("http://127.0.0.1:8000")
        }.let(screen::addPreference)
    }
}
