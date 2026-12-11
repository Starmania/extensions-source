import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Kumapoi"
    versionCode = 3
    contentWarning = ContentWarning.NSFW

    source {
        baseUrl = "https://kumapoi.cc"
        lang = "id"
    }

    deeplink {
        path("/manga/..*")
        path("/read/..*")
    }
}
