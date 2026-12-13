package eu.kanade.tachiyomi.extension.zh.bh3

import android.app.Application
import android.content.SharedPreferences
import androidx.preference.EditTextPreference
import androidx.preference.PreferenceScreen
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import okhttp3.Request
import okhttp3.Response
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

    // 1. 获取书单（含封面）
    override fun popularMangaRequest(page: Int): Request = GET("$baseUrl/manga", headers)

    override fun popularMangaParse(response: Response): MangasPage {
        val array = JSONArray(response.body.string())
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
    override fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request = popularMangaRequest(page)
    override fun searchMangaParse(response: Response): MangasPage = popularMangaParse(response)

    // 3. 漫画详情
    override fun mangaDetailsRequest(manga: SManga): Request = GET("$baseUrl/manga", headers)
    override fun mangaDetailsParse(response: Response): SManga = SManga.create()

    // 4. 获取章节列表
    override fun chapterListParse(response: Response): List<SChapter> {
        val array = JSONArray(response.body.string())
        val chapters = mutableListOf<SChapter>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            chapters.add(
                SChapter.create().apply {
                    url = "/pages/${obj.getString("id")}"
                    name = obj.getString("name")
                    chapter_number = (i + 1).toFloat()
                },
            )
        }
        return chapters.reversed()
    }

    // 5. 获取页面图片列表
    override fun pageListParse(response: Response): List<Page> {
        val array = JSONArray(response.body.string())
        val pages = mutableListOf<Page>()
        for (i in 0 until array.length()) {
            val imgPath = array.getString(i)
            pages.add(Page(i, "", "$baseUrl$imgPath"))
        }
        return pages
    }

    override fun imageUrlParse(response: Response): String = ""
    override fun latestUpdatesRequest(page: Int): Request = throw UnsupportedOperationException()
    override fun latestUpdatesParse(response: Response): MangasPage = throw UnsupportedOperationException()

    // 6. 扩展设置界面：允许随时修改手机 A 的 IP 地址
    override fun setupPreferenceScreen(screen: PreferenceScreen) {
        EditTextPreference(screen.context).apply {
            key = "server_url"
            title = "手机 A 服务器地址"
            summary = "本机测试填 http://127.0.0.1:8000 ，其他设备填手机A局域网IP"
            setDefaultValue("http://127.0.0.1:8000")
        }.let(screen::addPreference)
    }
}
