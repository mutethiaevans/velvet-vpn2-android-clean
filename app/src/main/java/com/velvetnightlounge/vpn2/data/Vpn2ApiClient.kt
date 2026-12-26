package com.velvetnightlounge.vpn2.data

import com.velvetnightlounge.vpn2.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class PackageItem(val id: Int, val code: String, val name: String, val priceKes: Int, val quotaBytes: Long)
data class DeviceItem(val id: Int, val label: String, val status: String)

class Vpn2ApiClient(private val keyStore: KeyStoreManager) {
    private val baseUrl = BuildConfig.API_BASE_URL.removeSuffix("/")
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun post(path: String, body: JSONObject, auth: Boolean = true): JSONObject {
        val b = Request.Builder().url("$baseUrl$path").post(body.toString().toRequestBody(jsonType))
        if (auth) b.header("Authorization", "Bearer ${keyStore.getToken() ?: error("Not signed in")}")
        client.newCall(b.build()).execute().use { r ->
            val j = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrElse { JSONObject() }
            if (!r.isSuccessful) error(j.optString("error", "HTTP ${r.code}"))
            return j
        }
    }

    private fun get(path: String, auth: Boolean = true): JSONObject {
        val b = Request.Builder().url("$baseUrl$path").get()
        if (auth) b.header("Authorization", "Bearer ${keyStore.getToken() ?: error("Not signed in")}")
        client.newCall(b.build()).execute().use { r ->
            val j = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrElse { JSONObject() }
            if (!r.isSuccessful) error(j.optString("error", "HTTP ${r.code}"))
            return j
        }
    }

    suspend fun login(email: String, password: String) = withContext(Dispatchers.IO) {
        val res = post("/api/v1/auth/login", JSONObject().put("email", email).put("password", password), false)
        keyStore.saveToken(res.getString("access_token"))
    }

    suspend fun register(email: String, password: String) = withContext(Dispatchers.IO) {
        post("/api/v1/auth/register", JSONObject().put("email", email).put("password", password), false)
    }

    suspend fun listPackages(): List<PackageItem> = withContext(Dispatchers.IO) {
        val arr = get("/api/v1/packages", false).getJSONArray("packages")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            PackageItem(o.getInt("id"), o.getString("code"), o.getString("name"), o.getInt("price_minor") / 100, o.getLong("quota_bytes"))
        }
    }

    suspend fun buy(code: String, phone: String): String = withContext(Dispatchers.IO) {
        post("/api/v1/purchases", JSONObject().put("package_code", code).put("phone_number", phone)).optString("customer_message", "STK prompt sent")
    }

    suspend fun listDevices(): List<DeviceItem> = withContext(Dispatchers.IO) {
        val arr = get("/api/v1/devices").getJSONArray("devices")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            DeviceItem(o.getInt("id"), o.getString("device_label"), o.getString("status"))
        }
    }

    suspend fun registerDevice(label: String, pubKey: String): Int = withContext(Dispatchers.IO) {
        post("/api/v1/devices", JSONObject().put("device_label", label).put("platform", "Android").put("public_key", pubKey)).getInt("device_id")
    }

    suspend fun replaceDeviceKey(deviceId: Int, pubKey: String) = withContext(Dispatchers.IO) {
        post("/api/v1/devices/$deviceId/replace", JSONObject().put("public_key", pubKey))
    }

    suspend fun revokeDevice(deviceId: Int) = withContext(Dispatchers.IO) {
        post("/api/v1/devices/$deviceId/revoke", JSONObject())
    }

    suspend fun activateAndConfig(deviceId: Int): String = withContext(Dispatchers.IO) {
        post("/api/v1/devices/$deviceId/activate", JSONObject())
        val tpl = get("/api/v1/devices/$deviceId/config").getString("configuration")
        tpl.replace("<GENERATE_LOCALLY_AND_REPLACE_THIS_VALUE>", keyStore.getOrCreateKeyPair().privateKey.toBase64())
    }
}