package com.luzzymeow.luzzyrp.web

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import androidx.annotation.Keep
import org.json.JSONObject

@Keep
class ProviderSyncBridge(private val context: Context) {

    @Keep
    @JavascriptInterface
    fun readProviders(): String {
        AUTHORITIES.forEach { authority ->
            val result = runCatching {
                context.contentResolver.call(
                    Uri.parse("content://$authority"),
                    "get_providers",
                    null,
                    null,
                )
            }.getOrNull() ?: return@forEach
            val json = result.getString("json")
            if (!json.isNullOrBlank()) return json
        }
        return ""
    }

    @Keep
    @JavascriptInterface
    fun writeProviders(json: String): String {
        AUTHORITIES.forEach { authority ->
            val extras = Bundle().apply { putString("json", json) }
            val result = runCatching {
                context.contentResolver.call(
                    Uri.parse("content://$authority"),
                    "set_providers",
                    null,
                    extras,
                )
            }.getOrNull() ?: return@forEach
            if (result.getBoolean("ok")) {
                return JSONObject().put("ok", true).toString()
            }
            val error = result.getString("error")
            if (!error.isNullOrBlank()) {
                return JSONObject().put("ok", false).put("error", error).toString()
            }
        }
        return JSONObject().put("ok", false).put("error", "luzzyri_unavailable").toString()
    }

    private companion object {
        val AUTHORITIES = listOf(
            "com.luzzymeow.luzzyrp.rikkahub.debug.migration",
            "com.luzzymeow.luzzyrp.rikkahub.migration",
        )
    }
}
