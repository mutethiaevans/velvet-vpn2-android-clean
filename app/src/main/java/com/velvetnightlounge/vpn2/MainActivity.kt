package com.velvetnightlounge.vpn2
import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import com.velvetnightlounge.vpn2.data.KeyStoreManager
import com.velvetnightlounge.vpn2.data.Vpn2ApiClient
import com.velvetnightlounge.vpn2.tunnel.Vpn2TunnelManager
import com.velvetnightlounge.vpn2.ui.Vpn2Screen
import com.wireguard.android.backend.GoBackend
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ks = KeyStoreManager(this); val api = Vpn2ApiClient(ks); val tm = Vpn2TunnelManager(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var pending: (() -> Unit)? = null
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) pending?.invoke() }
                Vpn2Screen(ks, api, tm) { go ->
                    val intent = GoBackend.VpnService.prepare(this)
                    if (intent != null) { pending = go; launcher.launch(intent) } else go()
                }
            }
        }
    }
}