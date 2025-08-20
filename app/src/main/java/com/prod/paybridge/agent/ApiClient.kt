package com.prod.paybridge.agent

import android.util.Log
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import okhttp3.logging.HttpLoggingInterceptor

object ApiClient {
    private val client = OkHttpClient.Builder()
        .addInterceptor(okhttp3.logging.HttpLoggingInterceptor().apply {
            level = okhttp3.logging.HttpLoggingInterceptor.Level.BASIC
        }).build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    fun postJson(url: String, json: JSONObject, onDone: (Boolean, String?) -> Unit) {
        val req = Request.Builder()
            .url(url)
            .post(json.toString().toRequestBody(JSON))
            .build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = onDone(false, e.message)
            override fun onResponse(call: Call, resp: Response) {
                onDone(resp.isSuccessful, resp.body?.string())
            }
        })
    }

    fun get(url: String, onDone: (Boolean, String?) -> Unit) {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = onDone(false, e.message)
            override fun onResponse(call: Call, resp: Response) =
                onDone(resp.isSuccessful, resp.body?.string())
        })
    }
}
