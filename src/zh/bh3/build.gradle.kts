import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "BH3"
    versionCode = 1
    contentWarning = ContentWarning.SAFE

    source {
        name = "私人漫画库"
        lang = "zh"
        baseUrl = "https://comic.bh3.com"
    }
}
