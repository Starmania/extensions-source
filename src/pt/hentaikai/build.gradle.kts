import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Hentai Kai"
    versionCode = 2
    contentWarning = ContentWarning.NSFW

    source {
        lang = "pt"
        baseUrl = "https://hentaikai.com"
    }
}
