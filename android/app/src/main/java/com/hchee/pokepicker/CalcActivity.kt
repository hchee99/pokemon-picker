package com.hchee.pokepicker

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient

/** 웹 계산기 전체 화면 (초기 데이터 임포트 + 내 팀/프리셋 설정용) */
class CalcActivity : Activity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (url == Dex.PAGE && view != null) Dex.bind(view)
                }
            }
            loadUrl(Dex.PAGE)
        }
        setContentView(web)
        web.requestFocus(android.view.View.FOCUS_DOWN)
    }

    override fun onResume() {
        super.onResume()
        Dex.refresh(this)
    }

    override fun onDestroy() {
        Dex.unbind(web)
        super.onDestroy()
    }
}
