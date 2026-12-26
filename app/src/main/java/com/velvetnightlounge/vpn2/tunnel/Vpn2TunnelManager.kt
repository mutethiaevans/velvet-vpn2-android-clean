package com.velvetnightlounge.vpn2.tunnel
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.velvetnightlounge.vpn2.VelvetVpnApplication
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.StringReader
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class Vpn2TunnelManager(context: Context) {
    private val backend = (context.applicationContext as VelvetVpnApplication).wgBackend
    private val tunnel = object : Tunnel {
        override fun getName() = "velvet_vpn2"
        override fun onStateChange(s: Tunnel.State) {}
    }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private fun prepareIpv4Config(raw: String): String {
        val out = mutableListOf<String>()
        var hasMtu = false
        for (line in raw.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("MTU", ignoreCase = true)) {
                out.add("MTU = 1280")
                hasMtu = true
            } else if (trimmed.startsWith("Address", ignoreCase = true) || trimmed.startsWith("AllowedIPs", ignoreCase = true) || trimmed.startsWith("DNS", ignoreCase = true)) {
                val key = trimmed.substringBefore("=").trim()
                val vals = trimmed.substringAfter("=").split(",").map { it.trim() }.filter { !it.contains(":") }
                if (vals.isNotEmpty()) out.add("$key = ${vals.joinToString(", ")}")
            } else if (trimmed.startsWith("Endpoint", ignoreCase = true)) {
                val ep = trimmed.substringAfter("=").trim()
                val host = ep.substringBeforeLast(":")
                val port = ep.substringAfterLast(":")
                val ipv4 = runCatching {
                    InetAddress.getAllByName(host).firstOrNull { it is Inet4Address }?.hostAddress
                }.getOrNull() ?: host
                out.add("Endpoint = $ipv4:$port")
            } else {
                out.add(line)
                if (trimmed.equals("[Interface]", ignoreCase = true) && !hasMtu) {
                    out.add("MTU = 1280")
                    hasMtu = true
                }
            }
        }
        val cfDns = listOf("1", "1", "1", "1").joinToString(".")
        val ggDns = listOf("8", "8", "8", "8").joinToString(".")
        if (out.none { it.trim().startsWith("DNS", ignoreCase = true) }) {
            val idx = out.indexOfFirst { it.trim().equals("[Interface]", ignoreCase = true) }
            if (idx >= 0) out.add(idx + 1, "DNS = $cfDns, $ggDns")
        }
        if (out.none { it.trim().startsWith("PersistentKeepalive", ignoreCase = true) }) {
            out.add("PersistentKeepalive = 15")
        }
        return out.joinToString("\n")
    }

    suspend fun connect(rawConfig: String): String = withContext(Dispatchers.IO) {
        val cleanConfig = prepareIpv4Config(rawConfig)
        backend.setState(tunnel, Tunnel.State.UP, Config.parse(BufferedReader(StringReader(cleanConfig))))
        delay(2000)
        var ip: String? = null
        var err = "timeout"
        val cfIp = listOf("1", "1", "1", "1").joinToString(".")
        val traceUrl = "https://$cfIp" + "/cdn-cgi/trace"
        repeat(3) {
            if (ip == null) {
                runCatching {
                    httpClient.newCall(Request.Builder().url(traceUrl).get().build()).execute().use { r ->
                        if (r.isSuccessful) {
                            val body = r.body?.string().orEmpty()
                            ip = body.lines().firstOrNull { it.startsWith("ip=") }?.removePrefix("ip=")?.trim()
                        } else {
                            err = "HTTP ${r.code}"
                        }
                    }
                }.onFailure { err = it.message ?: it.javaClass.simpleName }
                if (ip == null) delay(1200)
            }
        }
        if (!ip.isNullOrBlank()) "Connected · Public IPv4: $ip" else {
            backend.setState(tunnel, Tunnel.State.DOWN, null)
            error("Tunnel check failed ($err)")
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
    }
}