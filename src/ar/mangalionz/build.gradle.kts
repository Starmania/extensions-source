import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "MangaLionz"
    versionCode = 6
    contentWarning = ContentWarning.SAFE
    theme = "madara"

    source {
        lang = "ar"
        baseUrl = "https://lionzmanga.com"
    }
}
