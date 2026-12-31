import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "RawXZ"
    versionCode = 7
    contentWarning = ContentWarning.MIXED
    pkgName = "ja.rawxz"

    source {
        lang = "ja"
        baseUrl {
            custom("https://rawxz.net")
        }
        id = 7950551186567193810L
    }

    deeplink {
        path("/manga/..*")
    }
}
