package com.hchee.pokepicker

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AtomicFile
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.WeakHashMap

/** 도감 항목: 이름 + 한국어 타입 집합 */
data class Mon(val name: String, val types: Set<String>)

object Dex {
    const val PAGE = "file:///android_asset/index.html"
    private const val SOURCE = "https://hchee99.github.io/pokemon-picker/pokedex.json"
    private val spriteUrl = Regex("""https://s-stats-platform-cdn\.op\.gg/pokemon/images/pokemon/\d+\.png""")
    private val main = Handler(Looper.getMainLooper())
    private val views = WeakHashMap<WebView, Boolean>()
    private var fetching = false
    private var nextCheck = 0L
    private val KO = mapOf(
        "Normal" to "노말", "Fire" to "불꽃", "Water" to "물", "Electric" to "전기",
        "Grass" to "풀", "Ice" to "얼음", "Fighting" to "격투", "Poison" to "독",
        "Ground" to "땅", "Flying" to "비행", "Psychic" to "에스퍼", "Bug" to "벌레",
        "Rock" to "바위", "Ghost" to "고스트", "Dragon" to "드래곤", "Dark" to "악",
        "Steel" to "강철", "Fairy" to "페어리"
    )

    private data class Catalog(val json: String, val mons: List<Mon>)
    @Volatile private var catalog = Catalog("{}", emptyList())
    val mons: List<Mon> get() = catalog.mons
    private var legacy = JSONObject()

    private fun parse(text: String): Catalog {
        val dex = JSONObject(text).getJSONObject("dex")
        require(dex.length() > 0)
        fun checkedLabel(s: String) = s.also {
            require(it.isNotBlank() && it.none { ch -> ch in "<>&\"'" })
        }
        val result = mutableListOf<Mon>()
        for (key in dex.keys()) {
            val m = dex.getJSONObject(key)
            require(checkedLabel(m.getString("name")) == key)
            checkedLabel(m.getString("base"))
            require(m.getInt("spe") > 0)
            val img = m.getString("img")
            require(spriteUrl.matches(img))
            val abilities = m.getJSONArray("abilities")
            require(abilities.length() > 0)
            for (i in 0 until abilities.length()) checkedLabel(abilities.getString(i))
            val types = m.getJSONArray("types")
            require(types.length() in 1..2)
            result.add(Mon(key, (0 until types.length()).map { KO.getValue(types.getString(it)) }.toSet()))
        }
        // Older installations may have a separate file with locally added forms.
        for (key in legacy.keys()) {
            if (dex.has(key)) continue
            val m = legacy.optJSONObject(key) ?: continue
            val types = m.optJSONArray("types") ?: continue
            val ko = (0 until types.length()).mapNotNull { KO[types.optString(it)] }.toSet()
            if (ko.isEmpty() || ko.size != types.length()) continue
            m.put("name", key)
            if (!m.has("base")) m.put("base", key)
            if (!m.has("spe")) m.put("spe", JSONObject.NULL)
            if (!m.has("abilities")) m.put("abilities", JSONArray())
            dex.put(key, m)
            result.add(Mon(key, ko))
        }
        return Catalog(JSONObject().put("dex", dex).toString(), result)
    }

    private fun cache(ctx: Context) = AtomicFile(File(ctx.filesDir, "published-pokedex.json"))

    fun initialize(ctx: Context) {
        val file = File(ctx.filesDir, "pokedex.json")
        if (file.exists()) runCatching {
            val root = JSONObject(file.readText())
            legacy = root.optJSONObject("dex") ?: root
        }.onFailure { AppLog.log("이전 사용자 도감 읽기 실패", it) }
        catalog = runCatching { parse(cache(ctx).readFully().toString(Charsets.UTF_8)) }.getOrElse {
            ctx.assets.open("pokedex.json").bufferedReader().use { reader -> parse(reader.readText()) }
        }
    }

    private fun download(): String {
        val conn = URL(SOURCE).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 8000
            conn.readTimeout = 12000
            conn.setRequestProperty("Cache-Control", "no-cache")
            check(conn.responseCode == HttpURLConnection.HTTP_OK)
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { conn.disconnect() }
    }

    // Called on the main thread. Readers see the last complete catalog during a download.
    internal fun refresh(ctx: Context, fetch: () -> String = ::download) {
        if (fetching || SystemClock.elapsedRealtime() < nextCheck) return
        fetching = true
        val app = ctx.applicationContext
        Thread {
            val update = runCatching {
                val text = fetch()
                val fresh = parse(text)
                if (fresh.json == catalog.json) return@runCatching null
                val file = cache(app)
                val stream = file.startWrite()
                try {
                    stream.write(text.toByteArray(Charsets.UTF_8))
                    file.finishWrite(stream)
                } catch (e: Exception) {
                    file.failWrite(stream)
                    throw e
                }
                fresh
            }.onFailure { AppLog.log("도감 동기화 실패, 저장된 도감 사용", it) }
            main.post {
                fetching = false
                nextCheck = SystemClock.elapsedRealtime() + if (update.isSuccess) 900_000 else 60_000
                update.getOrNull()?.let { fresh ->
                    catalog = fresh
                    views.keys.toList().forEach(::applyTo)
                }
            }
        }.start()
    }

    fun bind(view: WebView) {
        views[view] = true
        applyTo(view)
    }

    fun unbind(view: WebView) { views.remove(view) }

    private fun applyTo(view: WebView) {
        if (view.url == PAGE) {
            view.evaluateJavascript("applyPublishedDex(JSON.parse(" + JSONObject.quote(catalog.json) + "))", null)
        }
    }

    /** 타입 조합이 정확히 일치하는 후보들 */
    fun candidates(types: Set<String>): List<String> =
        mons.filter { it.types == types }.map { it.name }

    /** 메가폼 이름인지 (포켓몬 '메가니움'은 예외) */
    fun isMega(name: String) = name.startsWith("메가") && !name.startsWith("메가니움")

    /** 이 포켓몬의 메가진화 폼들 (도감에 있는 것만, 예: 리자몽 → 메가리자몽X/Y) */
    fun megasOf(base: String): List<Mon> =
        if (base.isEmpty() || isMega(base)) emptyList()
        else mons.filter { isMega(it.name) && it.name.startsWith("메가$base") }
}
