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
