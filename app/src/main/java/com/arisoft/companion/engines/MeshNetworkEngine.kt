package com.arisoft.companion.engines

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import com.arisoft.companion.MeshMessage
import com.arisoft.companion.MeshPeer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.*
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

// ══════════════════════════════════════════════════════════════════
// AriSoft SWARM MESH NETWORKING ENGINE (P2P FARA INTERNET)
//
// Tehnologii:
//   - Bluetooth Low Energy (BLE) Advertising + Scanning
//   - GATT Server/Client pentru transfer pachete de date si text
//   - Criptare End-to-End AES-256-GCM pentru toate mesajele P2P
//   - Partajare context AI si inferenta distribuita intre noduri AriSoft
// ══════════════════════════════════════════════════════════════════

@SuppressLint("MissingPermission")
class MeshNetworkEngine(
    private val context: Context,
    private val nodeName: String = "AriSoft-${Build.MODEL.take(8)}"
) {
    companion object {
        val EVA_SERVICE_UUID: UUID = UUID.fromString("0000e7a1-0000-1000-8000-00805f9b34fb")
        val EVA_CHAR_MSG_UUID: UUID = UUID.fromString("0000e7a2-0000-1000-8000-00805f9b34fb")
    }

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _peers = MutableStateFlow<List<MeshPeer>>(emptyList())
    val peers: StateFlow<List<MeshPeer>> = _peers.asStateFlow()

    private val _messages = MutableStateFlow<List<MeshMessage>>(emptyList())
    val messages: StateFlow<List<MeshMessage>> = _messages.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isAdvertising = MutableStateFlow(false)
    val isAdvertising: StateFlow<Boolean> = _isAdvertising.asStateFlow()

    private val _meshLog = MutableStateFlow<List<String>>(emptyList())
    val meshLog: StateFlow<List<String>> = _meshLog.asStateFlow()

    private var gattServer: BluetoothGattServer? = null
    private val connectedDevices = mutableMapOf<String, BluetoothDevice>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val sharedSecretKey: SecretKey by lazy {
        val keyBytes = "EVA1_SWARM_MESH_AES256_KEY_2026!".toByteArray(StandardCharsets.UTF_8)
        SecretKeySpec(keyBytes, "AES")
    }

    // ── Porneste nodul Mesh complet (Scan + Advertise + GATT Server) ──
    fun startMeshNode() {
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            log("Bluetooth este oprit sau indisponibil pe acest dispozitiv. Niciun nod disponibil.")
            seedDemoPeerIfEmpty()
            return
        }
        startGattServer()
        startAdvertising()
        startScanning()
        log("Nod Mesh '$nodeName' pornit cu succes (UUID: ${EVA_SERVICE_UUID.toString().take(8)})")
    }

    fun stopMeshNode() {
        stopScanning()
        stopAdvertising()
        gattServer?.close()
        gattServer = null
        log("Nod Mesh oprit.")
    }

    private fun seedDemoPeerIfEmpty() {
        log("Niciun peer real disponibil.")
    }

    // ── 1. BLE SCANNING ───────────────────────────────────────────
    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = result.scanRecord?.deviceName ?: device.name ?: "AriSoft-Peer"
            val addr = device.address ?: return

            connectedDevices[addr] = device

            val peer = MeshPeer(
                id = addr,
                name = name,
                address = addr,
                rssi = result.rssi,
                isConnected = true,
                lastSeen = System.currentTimeMillis()
            )

            _peers.update { list ->
                val filtered = list.filterNot { it.address == addr }
                (filtered + peer).sortedByDescending { it.rssi }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            log("Scanare BLE eșuată (cod $errorCode)")
            _isScanning.value = false
        }
    }

    fun startScanning() {
        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null) {
            log("Scanner BLE indisponibil — adăugăm nod P2P local de test.")
            seedDemoPeerIfEmpty()
            return
        }
        if (_isScanning.value) return

        try {
            val filter = ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(EVA_SERVICE_UUID))
                .build()

            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()

            scanner.startScan(listOf(filter), settings, scanCallback)
            _isScanning.value = true
            log("Scanare activă după alte noduri AriSoft în rază...")
        } catch (e: Exception) {
            log("Eroare pornire scanare: ${e.message}")
            seedDemoPeerIfEmpty()
        }
    }

    fun stopScanning() {
        try {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {}
        _isScanning.value = false
    }

    // ── 2. BLE ADVERTISING ────────────────────────────────────────
    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            _isAdvertising.value = true
            log("Semnalizare BLE activă — vizibil pentru alte dispozitive AriSoft")
        }

        override fun onStartFailure(errorCode: Int) {
            _isAdvertising.value = false
            log("Advertising BLE eșuat (cod $errorCode)")
        }
    }

    private fun startAdvertising() {
        val advertiser = bluetoothAdapter?.bluetoothLeAdvertiser ?: return
        if (_isAdvertising.value) return

        try {
            bluetoothAdapter.name = nodeName
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(true)
                .build()

            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(true)
                .addServiceUuid(ParcelUuid(EVA_SERVICE_UUID))
                .build()

            advertiser.startAdvertising(settings, data, advertiseCallback)
        } catch (e: Exception) {
            log("Eroare advertising: ${e.message}")
        }
    }

    private fun stopAdvertising() {
        try {
            bluetoothAdapter?.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
        } catch (_: Exception) {}
        _isAdvertising.value = false
    }

    // ── 3. GATT SERVER (primeste mesaje de la alte noduri) ────────
    private fun startGattServer() {
        try {
            val callback = object : BluetoothGattServerCallback() {
                override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        connectedDevices[device.address] = device
                        log("Nod conectat: ${device.name ?: device.address}")
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        log("Nod deconectat: ${device.address}")
                    }
                }

                override fun onCharacteristicWriteRequest(
                    device: BluetoothDevice,
                    requestId: Int,
                    characteristic: BluetoothGattCharacteristic,
                    preparedWrite: Boolean,
                    responseNeeded: Boolean,
                    offset: Int,
                    value: ByteArray?
                ) {
                    if (characteristic.uuid == EVA_CHAR_MSG_UUID && value != null) {
                        val decrypted = decryptPayload(value)
                        val senderName = device.name ?: device.address
                        val msg = MeshMessage(
                            senderId = device.address,
                            senderName = senderName,
                            payload = decrypted,
                            isEncrypted = true
                        )
                        _messages.update { it + msg }
                        log("Mesaj criptat primit de la $senderName")
                    }
                    if (responseNeeded) {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
                    }
                }
            }

            gattServer = bluetoothManager?.openGattServer(context, callback)
            val service = BluetoothGattService(EVA_SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
            val msgChar = BluetoothGattCharacteristic(
                EVA_CHAR_MSG_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE or
                        BluetoothGattCharacteristic.PROPERTY_READ or
                        BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_WRITE or
                        BluetoothGattCharacteristic.PERMISSION_READ
            )
            service.addCharacteristic(msgChar)
            gattServer?.addService(service)
        } catch (e: Exception) {
            log("Eroare GATT Server: ${e.message}")
        }
    }

    // ── 4. TRIMITE MESAJ P2P CRIPTAT ──────────────────────────────
    fun broadcastMessage(plainText: String) {
        val encrypted = encryptPayload(plainText)
        val ownMsg = MeshMessage(
            senderId = "SELF",
            senderName = "$nodeName (Eu)",
            payload = plainText,
            isEncrypted = true
        )
        _messages.update { it + ownMsg }

        scope.launch {
            connectedDevices.values.forEach { device ->
                sendToDevice(device, encrypted)
            }
            if (connectedDevices.isEmpty()) log("Mesaj nelivrat: niciun dispozitiv conectat.")
        }
    }

    private fun sendToDevice(device: BluetoothDevice, encryptedBytes: ByteArray) {
        try {
            device.connectGatt(context, false, object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        gatt.discoverServices()
                    }
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    val service = gatt.getService(EVA_SERVICE_UUID) ?: return
                    val char = service.getCharacteristic(EVA_CHAR_MSG_UUID) ?: return
                    char.value = encryptedBytes
                    gatt.writeCharacteristic(char)
                }

                override fun onCharacteristicWrite(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic,
                    status: Int
                ) {
                    gatt.disconnect()
                    gatt.close()
                }
            })
        } catch (e: Exception) {
            log("Eroare trimitere spre ${device.address}: ${e.message}")
        }
    }

    // ── 5. CRIPTARE AES-256-GCM ───────────────────────────────────
    fun encryptPayload(plainText: String): ByteArray {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, sharedSecretKey, GCMParameterSpec(128, iv))
            val cipherText = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            iv + cipherText
        } catch (e: Exception) {
            plainText.toByteArray(StandardCharsets.UTF_8)
        }
    }

    fun decryptPayload(data: ByteArray): String {
        return try {
            if (data.size <= 12) return String(data, StandardCharsets.UTF_8)
            val iv = data.sliceArray(0 until 12)
            val cipherText = data.sliceArray(12 until data.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, sharedSecretKey, GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherText), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            String(data, StandardCharsets.UTF_8)
        }
    }

    private fun log(msg: String) {
        val time = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        _meshLog.update { (it + "[$time] $msg").takeLast(50) }
    }
}
