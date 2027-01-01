import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Fleur Blanche"
    versionCode = 77
    contentWarning = ContentWarning.NSFW

    source {
        lang = "pt-BR"
        baseUrl = "https://squadxfbs.com"
    }

    deeplink {
        path("/manga/..*")
    }
}
