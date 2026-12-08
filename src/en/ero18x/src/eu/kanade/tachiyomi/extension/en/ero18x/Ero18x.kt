package eu.kanade.tachiyomi.extension.en.ero18x

import app.cash.quickjs.QuickJs
import eu.kanade.tachiyomi.multisrc.madara.MadaraNoAjax
import keiyoushi.annotation.Source
import keiyoushi.source.model.Page
import keiyoushi.utils.parseAs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

@Source
abstract class Ero18x : MadaraNoAjax() {
    override val chapterMode = ChapterMode.MangaAjax

    // The site ships each page as an encrypted attribute, along with decoys, and an inline
    // script that decrypts them into <img> tags. The script is generated anew for every
    // chapter (names, tags, key and keystream format all change), so it is run rather than
    // ported: once to learn which elements it reads, then on those elements to collect the
    // HTML it inserts. Decoys are removed by the script, never inserted.
    override fun parsePages(document: Document): List<Page> {
        val script = document.select("script").map { it.data() }
            .firstOrNull { "insertAdjacentHTML" in it && "querySelectorAll" in it && "currentScript" in it }
            ?: return super.parsePages(document)

        val inserted = QuickJs.create().use { engine ->
            engine.evaluate(DOM_SHIM)
            engine.evaluate(script)
            val selector = engine.evaluate("selector") as String
            val elements = JsonArray(
                document.select(selector).map { element ->
                    JsonObject(element.attributes().associate { it.key to JsonPrimitive(it.value) })
                },
            )
            engine.evaluate("elements = $elements;\n$script")
            engine.evaluate("JSON.stringify(inserted)") as String
        }.parseAs<List<String>>()

        val pages = inserted.mapNotNull { html ->
            Jsoup.parseBodyFragment(html, document.location()).selectFirst("img")?.let(::imageFromElement)
        }.mapIndexed { index, url -> Page(index, document.location(), imageUrl = url) }
        check(pages.isNotEmpty()) { "Could not decode the chapter images" }
        return pages
    }
}

private const val DOM_SHIM = """
var selector = '', elements = [], inserted = [];
var parent = { removeChild: function () {} };
var document = {
    currentScript: null,
    head: {},
    getElementsByTagName: function () { return []; },
    querySelectorAll: function (s) {
        selector = s;
        return elements.map(function (attrs) {
            return {
                parentNode: parent,
                previousSibling: null,
                getAttribute: function (name) { return name in attrs ? attrs[name] : null; },
                insertAdjacentHTML: function (position, html) { inserted.push(html); },
            };
        });
    },
};
function atob(input) {
    var chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
    var out = '', buffer = 0, bits = 0;
    input = String(input).replace(/=+$/, '');
    for (var i = 0; i < input.length; i++) {
        buffer = (buffer << 6) | chars.indexOf(input.charAt(i));
        bits += 6;
        if (bits >= 8) {
            bits -= 8;
            out += String.fromCharCode((buffer >> bits) & 255);
            buffer &= (1 << bits) - 1;
        }
    }
    return out;
}
"""
