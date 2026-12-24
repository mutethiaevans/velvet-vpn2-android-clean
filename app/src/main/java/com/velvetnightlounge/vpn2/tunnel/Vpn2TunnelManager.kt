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
    private val tunnel = object : Tunnel { override fun getName() = "velvet_vpn2"; override fun onStateChange(s: Tunnel.State) {} }
    private val ipv4Client = OkHttpClient.Builder().dns(object : Dns {
        override fun lookup(h: String): List<InetAddress> = Dns.SYSTEM.lookup(h).filterIsInstance<Inet4Address>().ifEmpty { Dns.SYSTEM.lookup(h) }
    }).connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
    suspend fun connect(rawConfig: String): String = withContext(Dispatchers.IO) {
        backend.setState(tunnel, Tunnel.State.UP, Config.parse(BufferedReader(StringReader(rawConfig))))
        delay(1500)
        var ip: String? = null
        var err = "timeout"
        repeat(3) {
            if (ip == null) {
                runCatching {
                    ipv4Client.newCall(Request.Builder().url("https://ipify.org").get().build()).execute().use { r ->
                        if (r.isSuccessful) ip = r.body?.string()?.trim() else err = "HTTP ${r.code}"
                    }
                }.onFailure { err = it.message ?: it.javaClass.simpleName }
                if (ip == null) delay(1200)
            }
        }
        if (ip != null) "Connected · Public IPv4: $ip" else { backend.setState(tunnel, Tunnel.State.DOWN, null); error("Public HTTPS failed ($err)") }
    }
    suspend fun disconnect() = withContext(Dispatchers.IO) { runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) } }
}