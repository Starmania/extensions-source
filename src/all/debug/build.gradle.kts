import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Debug"
    versionCode = 5
    contentWarning = ContentWarning.NSFW

    source {
        lang = "all"
        baseUrl = "https://tls.peet.ws/api/all"
    }

    source {
        name = "Debug (Cronet)"
        lang = "all"
        baseUrl = "https://tls.peet.ws/api/all"
    }
}

dependencies {
    implementation(project(":lib:cronet"))
    implementation(project(":lib:webviewpatch"))
    implementation("com.google.zxing:core:3.5.3")
}
