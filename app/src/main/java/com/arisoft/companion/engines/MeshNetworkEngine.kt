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
//   - Criptare la nivelul legăturii BLE cu asociere autentificată (nu E2E)
//   - Transfer experimental de mesaje între noduri AriSoft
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
    private val connectedDevices = java.util.concurrent.ConcurrentHashMap<String, BluetoothDevice>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
        log("Pornire Mesh solicitată; starea BLE este raportată prin callbackuri.")
    }

    fun stopMeshNode() {
        stopScanning()
        stopAdvertising()
        gattServer?.close()
        gattServer = null
        connectedDevices.clear()
        _peers.value = emptyList()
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
                isConnected = false,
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
            log("Scanner BLE indisponibil.")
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
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(true)
                .build()

            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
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
                    if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                        connectedDevices[device.address] = device
                        _peers.update { list -> list.map { if (it.address == device.address) it.copy(isConnected = true) else it } }
                        log("Nod conectat: ${device.name ?: device.address}")
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        _peers.update { list -> list.map { if (it.address == device.address) it.copy(isConnected = false) else it } }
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
                    val accepted = characteristic.uuid == EVA_CHAR_MSG_UUID && value != null && !preparedWrite && offset == 0 && device.bondState == BluetoothDevice.BOND_BONDED
                    if (accepted && value != null) {
                        val decrypted = String(value, StandardCharsets.UTF_8)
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
                        gattServer?.sendResponse(device, requestId, if (accepted) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE, 0, null)
                    }
                }
            }

            gattServer = bluetoothManager?.openGattServer(context, callback)
            val service = BluetoothGattService(EVA_SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
            val msgChar = BluetoothGattCharacteristic(
                EVA_CHAR_MSG_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED_MITM
            )
            service.addCharacteristic(msgChar)
            gattServer?.addService(service)
        } catch (e: Exception) {
            log("Eroare GATT Server: ${e.message}")
        }
    }

    // ── 4. TRIMITE MESAJ P2P CRIPTAT ──────────────────────────────
    fun broadcastMessage(plainText: String) {
        if (plainText.isBlank()) return
        val encrypted = plainText.toByteArray(StandardCharsets.UTF_8)
        val targets = connectedDevices.values.filter { it.bondState == BluetoothDevice.BOND_BONDED }
        if (targets.isEmpty()) { log("Mesaj nelivrat: asociază dispozitivele prin Bluetooth securizat."); return }
        val ownMsg = MeshMessage(
            senderId = "SELF",
            senderName = "$nodeName (Eu — în așteptare)",
            payload = plainText,
            isEncrypted = false
        )
        _messages.update { it + ownMsg }

        scope.launch {
            targets.forEach { device ->
                sendToDevice(device, encrypted)
            }
            if (connectedDevices.isEmpty()) log("Mesaj nelivrat: niciun dispozitiv conectat.")
        }
    }

    private fun sendToDevice(device: BluetoothDevice, encryptedBytes: ByteArray) {
        try {
            device.connectGatt(context, false, object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                        if (!gatt.discoverServices()) gatt.close()
                    } else { gatt.close() }
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    if (status != BluetoothGatt.GATT_SUCCESS) { gatt.close(); return }
                    val service = gatt.getService(EVA_SERVICE_UUID) ?: run { gatt.close(); return }
                    val char = service.getCharacteristic(EVA_CHAR_MSG_UUID) ?: run { gatt.close(); return }
                    char.value = encryptedBytes
                    if (!gatt.writeCharacteristic(char)) { log("Scriere BLE refuzată"); gatt.close() }
                }

                override fun onCharacteristicWrite(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic,
                    status: Int
                ) {
                    log(if (status == BluetoothGatt.GATT_SUCCESS) "Scriere GATT confirmată" else "Scriere GATT eșuată: $status")
                    gatt.disconnect()
                    gatt.close()
                }
            })
        } catch (e: Exception) {
            log("Eroare trimitere spre ${device.address}: ${e.message}")
        }
    }

    private fun log(msg: String) {
        val time = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        _meshLog.update { (it + "[$time] $msg").takeLast(50) }
    }
}
