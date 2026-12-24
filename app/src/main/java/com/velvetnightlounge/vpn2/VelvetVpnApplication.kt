package com.velvetnightlounge.vpn2
import android.app.Application
import com.wireguard.android.backend.GoBackend
class VelvetVpnApplication : Application() {
    lateinit var wgBackend: GoBackend
        private set
    override fun onCreate() { super.onCreate(); wgBackend = GoBackend(this) }
}