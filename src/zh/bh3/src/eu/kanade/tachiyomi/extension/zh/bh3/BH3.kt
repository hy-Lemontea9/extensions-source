package eu.kanade.tachiyomi.extension.zh.bh3

import android.app.Application
import android.content.SharedPreferences
import androidx.preference.EditTextPreference
import androidx.preference.PreferenceScreen
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.model.*
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.Request
import okhttp3.Response
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy

class BH3 : HttpSource(), ConfigurableSource {

    override val name = "手机A本地同步"
    override val lang = "zh"
    override val supportsLatest = false

    private val json: Json by injectLazy()
    private val preferences: SharedPreferences by lazy {
        Injekt.get<Application>().getSharedPreferences("source_$id", 0x0000)
    }

    override val baseUrl: String
        get() = preferences.getString("server_url", "http://127.0.0.1:8000")!!.trimEnd('/')

    @Serializable
    data class MangaDto(val id: String, val title: String, val source: String, val cover: String? = null)

    @Serializable
    data class ChapterDto(val id: String, val name: String)

    // 1. 获取书单
    override fun popularMangaRequest(page: Int): Request = GET("$baseUrl/manga", headers)

    override fun popularMangaParse(response: Response): MangasPage {
        val list = json.decodeFromString<List<MangaDto>>(response.body.string())
        val mangas = list.map {
            SManga.create().apply {
                url = "/chapters/${it.id}"
                title = it.title
                author = it.source
                thumbnail_url = it.cover?.let { c -> "$baseUrl$c" }
                status = SManga.COMPLETED
            }
        }
        return MangasPage(mangas, false)
    }

    // 2. 搜索功能（本地关键字过滤）
    override fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request = popularMangaRequest(page)

    override fun searchMangaParse(response: Response): MangasPage {
        return popularMangaParse(response)
    }

    // 3. 漫画详情
    override fun mangaDetailsRequest(manga: SManga): Request = GET("$baseUrl/manga", headers)
    override fun mangaDetailsParse(response: Response): SManga = SManga.create()

    // 4. 获取章节列表
    override fun chapterListParse(response: Response): List<SChapter> {
        val list = json.decodeFromString<List<ChapterDto>>(response.body.string())
        return list.mapIndexed { index, it ->
            SChapter.create().apply {
                url = "/pages/${it.id}"
                name = it.name
                chapter_number = (index + 1).toFloat()
            }
        }.reversed()
    }

    // 5. 获取页面图片列表
    override fun pageListParse(response: Response): List<Page> {
        val urls = json.decodeFromString<List<String>>(response.body.string())
        return urls.mapIndexed { index, imgPath ->
            Page(index, "", "$baseUrl$imgPath")
        }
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
