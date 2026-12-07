package com.hchee.pokepicker

import android.app.Application
import android.os.Looper
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DexTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private fun bundled() = app.assets.open("pokedex.json").bufferedReader().use { it.readText() }

    @Test fun loadsBothArcanineFormsWhenOffline() {
        File(app.filesDir, "published-pokedex.json").writeText("broken")
        Dex.initialize(app)
        assertTrue("윈디" in Dex.candidates(setOf("불꽃", "바위")))
        assertTrue("윈디 (불꽃)" in Dex.candidates(setOf("불꽃")))
    }

    @Test fun appliesDownloadedCatalogToRecognitionAndPersistsItForNextLaunch() {
        Dex.initialize(app)
        val root = JSONObject(bundled())
        val dex = root.getJSONObject("dex")
        val name = "동기화 테스트"
        dex.put(name, JSONObject(dex.getJSONObject("윈디").toString()).put("name", name))
        Dex.refresh(app) { root.toString() }
        val deadline = System.nanoTime() + 10_000_000_000L
        while (Dex.mons.none { it.name == name } && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(name in Dex.candidates(setOf("불꽃", "바위")))
        Dex.initialize(app)
        assertTrue(name in Dex.candidates(setOf("불꽃", "바위")))
    }
}
