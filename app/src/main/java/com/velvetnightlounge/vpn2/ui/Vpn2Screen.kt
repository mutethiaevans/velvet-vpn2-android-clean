package com.velvetnightlounge.vpn2.ui
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.velvetnightlounge.vpn2.data.KeyStoreManager
import com.velvetnightlounge.vpn2.data.PackageItem
import com.velvetnightlounge.vpn2.data.Vpn2ApiClient
import com.velvetnightlounge.vpn2.tunnel.Vpn2TunnelManager
import kotlinx.coroutines.launch
@Composable
fun Vpn2Screen(ks: KeyStoreManager, api: Vpn2ApiClient, tm: Vpn2TunnelManager, reqVpn: (() -> Unit) -> Unit) {
    val scope = rememberCoroutineScope()
    var signedIn by remember { mutableStateOf(!ks.getToken().isNullOrBlank()) }
    var email by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var phone by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Ready") }; var connected by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }
    var pkgs by remember { mutableStateOf<List<PackageItem>>(emptyList()) }
    LaunchedEffect(signedIn) { if (signedIn) runCatching { pkgs = api.listPackages() } }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Velvet Night Lounge VPN 2", style = MaterialTheme.typography.headlineSmall)
            Card(Modifier.fillMaxWidth()) { Text(status, Modifier.padding(14.dp)) }
            if (!signedIn) {
                OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pass, { pass = it }, label = { Text("Password (12+ chars)") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(enabled = !busy, onClick = { scope.launch { busy = true; runCatching { api.login(email.trim(), pass) }.onSuccess { signedIn = true; status = "Signed in" }.onFailure { status = "Error: ${it.message}" }; busy = false } }) { Text("Sign In") }
                    OutlinedButton(enabled = !busy, onClick = { scope.launch { busy = true; runCatching { api.register(email.trim(), pass); api.login(email.trim(), pass) }.onSuccess { signedIn = true; status = "Registered" }.onFailure { status = "Error: ${it.message}" }; busy = false } }) { Text("Register") }
                }
            } else {
                Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    if (connected) scope.launch { busy = true; tm.disconnect(); connected = false; status = "Disconnected"; busy = false }
                    else reqVpn { scope.launch {
                        busy = true; status = "Activating..."
                        runCatching {
                            val pub = ks.getOrCreateKeyPair().publicKey.toBase64()
                            val activeDevs = api.listDevices().filter { it.status != "revoked" }
                            val savedId = ks.getDeviceId()?.takeIf { id -> activeDevs.any { it.id == id } }
                            val label = "${Build.MANUFACTURER} ${Build.MODEL}".take(60)
                            val id = if (savedId != null) {
                                savedId
                            } else if (activeDevs.isNotEmpty()) {
                                val targetId = activeDevs.first().id
                                runCatching { api.replaceDeviceKey(targetId, pub); targetId }.getOrElse {
                                    api.revokeDevice(targetId)
                                    api.registerDevice(label, pub)
                                }.also { ks.saveDeviceId(it) }
                            } else {
                                api.registerDevice(label, pub).also { ks.saveDeviceId(it) }
                            }
                            val cfg = runCatching { api.activateAndConfig(id) }.getOrElse { err ->
                                if ((err.message ?: "").contains("limit", ignoreCase = true)) {
                                    api.listDevices().filter { it.status == "active" && it.id != id }.forEach { api.revokeDevice(it.id) }
                                    api.activateAndConfig(id)
                                } else throw err
                            }
                            status = "Connecting tunnel..."
                            tm.connect(cfg)
                        }.onSuccess { connected = true; status = it }.onFailure { connected = false; status = "Failed: ${it.message}" }
                        busy = false
                    } }
                }) { Text(if (connected) "Disconnect" else "Activate & Connect VPN") }
                if (pkgs.isNotEmpty()) {
                    OutlinedTextField(phone, { phone = it }, label = { Text("M-Pesa Phone (07XXXXXXXX)") }, modifier = Modifier.fillMaxWidth())
                    pkgs.forEach { p ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column { Text(p.name); Text("KES ${p.priceKes} · ${p.quotaBytes / (1024 * 1024)} MB") }
                                Button(enabled = !busy && phone.isNotBlank(), onClick = { scope.launch { busy = true; runCatching { api.buy(p.code, phone) }.onSuccess { status = it }.onFailure { status = "M-Pesa: ${it.message}" }; busy = false } }) { Text("Buy") }
                            }
                        }
                    }
                }
                TextButton(onClick = { scope.launch { tm.disconnect(); ks.clearToken(); connected = false; signedIn = false; status = "Signed out" } }) { Text("Sign Out") }
            }
        }
    }
}