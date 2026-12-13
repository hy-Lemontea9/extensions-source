package keiyoushi.source

import eu.kanade.tachiyomi.extension.zh.bh3.BH3
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory

class Generated : SourceFactory {
    override fun createSources(): List<Source> = listOf(BH3())
}
