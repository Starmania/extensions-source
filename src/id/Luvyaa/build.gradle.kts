import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Luvyaa"
    versionCode = 11
    contentWarning = ContentWarning.MIXED

    source {
        lang = "id"
        baseUrl {
            custom("https://v7.luvyaa.co")
        }
    }
}
