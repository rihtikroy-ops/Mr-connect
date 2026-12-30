package com.example.streaming

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "NsdLanDiscovery"
private const val SERVICE_TYPE = "_mrconnect._tcp."

data class DiscoveredLanHost(
    val serviceName: String,
    val endpoint: String,
    val hostAddress: String,
    val port: Int,
    val deviceIdHint: String = ""
)

/**
 * Zero-IP LAN mDNS / DNS-SD advertisement and discovery using Android's NsdManager.
 * Requires zero location or Bluetooth permissions and automatically discovers
 * MR Connect hosts sharing on the same Wi-Fi subnet.
 */
class NsdLanDiscovery(context: Context) {
    private val appContext = context.applicationContext
    private val nsdManager: NsdManager? =
        runCatching { appContext.getSystemService(NsdManager::class.java) }.getOrNull()

    private val _discoveredHosts = MutableStateFlow<List<DiscoveredLanHost>>(emptyList())
    val discoveredHosts: StateFlow<List<DiscoveredLanHost>> = _discoveredHosts.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val resolveBusy = AtomicBoolean(false)
    private val pendingResolves = ConcurrentLinkedQueue<NsdServiceInfo>()

    fun registerHostService(
        serviceName: String,
        port: Int,
        deviceId: String
    ) {
        val mgr = nsdManager ?: return
        if (port !in 1..65535) return
        unregisterHostService()

        val info = NsdServiceInfo().apply {
            this.serviceName = serviceName.take(32).ifBlank { "MRConnectHost" }
            this.serviceType = SERVICE_TYPE
            this.port = port
            runCatching { setAttribute("did", deviceId.take(24)) }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                Log.i(TAG, "mDNS registered: ${serviceInfo.serviceName} on port $port")
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "mDNS registration failed ($errorCode)")
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun unregisterHostService() {
        val mgr = nsdManager ?: return
        val listener = registrationListener ?: return
        registrationListener = null
        runCatching { mgr.unregisterService(listener) }
    }

    fun startDiscovery(excludeDeviceId: String = "") {
        val mgr = nsdManager ?: return
        stopDiscovery()
        _discoveredHosts.value = emptyList()

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isScanning.value = true
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType.contains("_mrconnect")) {
                    pendingResolves.offer(service)
                    drainResolveQueue(mgr, excludeDeviceId)
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                _discoveredHosts.value = _discoveredHosts.value.filterNot {
                    it.serviceName == service.serviceName
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isScanning.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
                runCatching { mgr.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
            }
        }
        discoveryListener = listener
        runCatching {
            mgr.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            _isScanning.value = false
        }
    }

    private fun drainResolveQueue(mgr: NsdManager, excludeDeviceId: String) {
        if (!resolveBusy.compareAndSet(false, true)) return
        val next = pendingResolves.poll()
        if (next == null) {
            resolveBusy.set(false)
            return
        }
        @Suppress("DEPRECATION")
        runCatching {
            mgr.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    resolveBusy.set(false)
                    drainResolveQueue(mgr, excludeDeviceId)
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    try {
                        val ip = (serviceInfo.host as? Inet4Address)?.hostAddress
                            ?: serviceInfo.host?.hostAddress
                        val port = serviceInfo.port
                        val didHint = runCatching {
                            serviceInfo.attributes["did"]?.toString(Charsets.UTF_8)
                        }.getOrNull().orEmpty()
                        if (!ip.isNullOrBlank() && port in 1..65535 &&
                            (excludeDeviceId.isBlank() || didHint != excludeDeviceId.take(24))
                        ) {
                            val host = DiscoveredLanHost(
                                serviceName = serviceInfo.serviceName ?: "MR Connect Host",
                                endpoint = "$ip:$port",
                                hostAddress = ip,
                                port = port,
                                deviceIdHint = didHint
                            )
                            val updated = (_discoveredHosts.value.filterNot { it.endpoint == host.endpoint } + host)
                            _discoveredHosts.value = updated
                        }
                    } finally {
                        resolveBusy.set(false)
                        drainResolveQueue(mgr, excludeDeviceId)
                    }
                }
            })
        }.onFailure {
            resolveBusy.set(false)
        }
    }

    fun stopDiscovery() {
        val mgr = nsdManager
        val listener = discoveryListener
        discoveryListener = null
        pendingResolves.clear()
        resolveBusy.set(false)
        _isScanning.value = false
        if (mgr != null && listener != null) {
            runCatching { mgr.stopServiceDiscovery(listener) }
        }
    }

    fun release() {
        stopDiscovery()
        unregisterHostService()
    }
}
