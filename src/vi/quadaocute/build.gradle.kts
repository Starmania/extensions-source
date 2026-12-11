import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "QuaDaoCute"
    versionCode = 65
    contentWarning = ContentWarning.MIXED

    source {
        lang = "vi"
        versionId = 2
        baseUrl {
            custom("https://qadcuteo.com")
        }
    }

    deeplink {
        path("/..*")
    }
}
