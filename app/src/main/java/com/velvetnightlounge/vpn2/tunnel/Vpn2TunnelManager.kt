package com.velvetnightlounge.vpn2.tunnel
import android.content.Context
import com.velvetnightlounge.vpn2.VelvetVpnApplication
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Dns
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
    private val ipv4Client = OkHttpClient.Builder().dns(object : Dns {
        override fun lookup(h: String): List<InetAddress> =
            Dns.SYSTEM.lookup(h).filterIsInstance<Inet4Address>().ifEmpty { Dns.SYSTEM.lookup(h) }
    }).connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()

    private fun sanitizeIpv4OnlyConfig(raw: String): String {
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
            } else {
                out.add(line)
                if (trimmed.equals("[Interface]", ignoreCase = true) && !hasMtu) {
                    out.add("MTU = 1280")
                    hasMtu = true
                }
            }
        }
        if (out.none { it.trim().startsWith("DNS", ignoreCase = true) }) {
            val idx = out.indexOfFirst { it.trim().equals("[Interface]", ignoreCase = true) }
            if (idx >= 0) out.add(idx + 1, "DNS = 1.1.1.1, 8.8.8.8")
        }
        if (out.none { it.trim().startsWith("PersistentKeepalive", ignoreCase = true) }) out.add("PersistentKeepalive = 25")
        return out.joinToString("\n")
    }

    suspend fun connect(rawConfig: String): String = withContext(Dispatchers.IO) {
        val cleanConfig = sanitizeIpv4OnlyConfig(rawConfig)
        backend.setState(tunnel, Tunnel.State.UP, Config.parse(BufferedReader(StringReader(cleanConfig))))
        delay(1500)
        var ip: String? = null
        var err = "timeout"
        val checkUrl = "https://" + listOf("api", "ipify", "org").joinToString(".")
        repeat(3) {
            if (ip == null) {
                runCatching {
                    ipv4Client.newCall(Request.Builder().url(checkUrl).get().build()).execute().use { r ->
                        if (r.isSuccessful) ip = r.body?.string()?.trim() else err = "HTTP ${r.code}"
                    }
                }.onFailure { err = it.message ?: it.javaClass.simpleName }
                if (ip == null) delay(1200)
            }
        }
        if (ip != null) "Connected · Public IPv4: $ip" else {
            backend.setState(tunnel, Tunnel.State.DOWN, null)
            error("Public HTTPS failed ($err)")
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
    }
}