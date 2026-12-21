package com.oguzbilge.teslawatchble.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.util.Log
import com.google.protobuf.ByteString
import com.oguzbilge.teslawatchble.crypto.KeyManager
import com.tesla.generated.keys.Keys.*
import com.tesla.generated.signatures.Signatures.*
import com.tesla.generated.universalmessage.UniversalMessage.*
import com.tesla.generated.vcsec.Vcsec.*
import com.tesla.generated.keys.Keys.*
import com.tesla.generated.signatures.Signatures.*
import com.tesla.generated.universalmessage.UniversalMessage.*
import com.tesla.generated.vcsec.Vcsec.*
import com.tesla.generated.keys.Keys.*
import com.tesla.generated.signatures.Signatures.*
import com.tesla.generated.universalmessage.UniversalMessage.*
import com.tesla.generated.vcsec.Vcsec.*
import com.tesla.generated.keys.Keys.*
import com.tesla.generated.signatures.Signatures.*
import com.tesla.generated.universalmessage.UniversalMessage.*
import com.tesla.generated.vcsec.Vcsec.*
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.UUID

@SuppressLint("MissingPermission")
class TeslaBleClient(
    private val context: Context,
    private val keyManager: KeyManager,
    private val onStateChanged: (String) -> Unit
) {
    companion object {
        private const val TAG = "TeslaWatchBLE"
        val TESLA_SERVICE_UUID: UUID = UUID.fromString("00001122-0000-1000-8000-00805f9b34fb")
        val TX_CHAR_UUID: UUID = UUID.fromString("00000212-b2d1-43f0-9b88-960cebf8b91e")
        val RX_CHAR_UUID: UUID = UUID.fromString("00000213-b2d1-43f0-9b88-960cebf8b91e")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? = bluetoothManager.adapter
    private var gatt: BluetoothGatt? = null
    private var txChar: BluetoothGattCharacteristic? = null
    private val rxBuffer = ByteArrayOutputStream()
    private val routingAddress = ByteArray(16).apply { SecureRandom().nextBytes(this) }

    var sessionInfo: SessionInfo? = null
        private set

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val targetName = keyManager.deriveBleName()
            val devName = result.device.name ?: result.scanRecord?.deviceName ?: ""
            if (targetName.isNotEmpty() && devName.equals(targetName, ignoreCase = true)) {
                adapter?.bluetoothLeScanner?.stopScan(this)
                keyManager.saveMac(result.device.address)
                onStateChanged("Araç Bulundu, Bağlanıyor...")
                connectDevice(result.device)
            }
        }
        override fun onScanFailed(errorCode: Int) { onStateChanged("Tarama Hatası: $errorCode") }
    }

    fun startConnection() {
        val savedMac = keyManager.getMac()
        if (savedMac.isNotEmpty()) {
            onStateChanged("Kayıtlı Araca Bağlanıyor...")
            val dev = adapter?.getRemoteDevice(savedMac)
            if (dev != null) { connectDevice(dev); return }
        }
        val targetName = keyManager.deriveBleName()
        if (targetName.isEmpty()) { onStateChanged("Önce 17 haneli VIN girin"); return }
        onStateChanged("Aranıyor ($targetName)...")
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(TESLA_SERVICE_UUID)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        adapter?.bluetoothLeScanner?.startScan(listOf(filter), settings, scanCallback)
    }

    private fun connectDevice(device: BluetoothDevice) {
        gatt?.close()
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                onStateChanged("GATT Bağlandı, Servisler Aranıyor...")
                g.requestMtu(512)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                onStateChanged("Bağlantı Kesildi (status=$status)")
            }
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { g.discoverServices() }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val service = g.getService(TESLA_SERVICE_UUID) ?: run { onStateChanged("Tesla BLE Servisi Bulunamadı"); return }
            txChar = service.getCharacteristic(TX_CHAR_UUID)
            val rxChar = service.getCharacteristic(RX_CHAR_UUID) ?: run { onStateChanged("RX Karakteristiği Yok"); return }
            g.setCharacteristicNotification(rxChar, true)
            val cccd = rxChar.getDescriptor(CCCD_UUID)
            cccd.value = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            g.writeDescriptor(cccd)
        }
        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                onStateChanged("Oturum Bilgisi İsteniyor...")
                requestSessionInfo()
            } else {
                onStateChanged("Indication Abonelik Hatası: $status")
            }
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            handleIncomingFrame(characteristic.value ?: return)
        }
    }

    fun requestSessionInfo() {
        val pubKey = ByteString.copyFrom(keyManager.getUncompressedPublicKey())
        val req = SessionInfoRequest.newBuilder().setPublicKey(pubKey).build()
        val uuidBytes = ByteArray(16).apply { SecureRandom().nextBytes(this) }
        val msg = RoutableMessage.newBuilder()
            .setToDestination(Destination.newBuilder().setDomain(Domain.DOMAIN_VEHICLE_SECURITY).build())
            .setFromDestination(Destination.newBuilder().setRoutingAddress(ByteString.copyFrom(routingAddress)).build())
            .setSessionInfoRequest(req)
            .setUuid(ByteString.copyFrom(uuidBytes))
            .build()
        sendFramedMessage(msg.toByteArray())
    }

    fun sendPairingRequest() {
        val pubKey = ByteString.copyFrom(keyManager.getUncompressedPublicKey())
        val whitelistOp = WhitelistOperation.newBuilder()
            .setAddKeyToWhitelistAndAddPermissions(
                PermissionChange.newBuilder()
                    .setKey(PublicKey.newBuilder().setPublicKeyRaw(pubKey).build())
                    .addPermission(WhitelistKeyPermission_E.WHITELISTKEYPERMISSION_LOCAL_DRIVE)
                    .addPermission(WhitelistKeyPermission_E.WHITELISTKEYPERMISSION_LOCAL_UNLOCK)
                    .addPermission(WhitelistKeyPermission_E.WHITELISTKEYPERMISSION_REMOTE_DRIVE)
                    .addPermission(WhitelistKeyPermission_E.WHITELISTKEYPERMISSION_REMOTE_UNLOCK)
                    .setKeyRole(Role.ROLE_OWNER)
                    .build()
            ).build()
        val unsignedMsg = UnsignedMessage.newBuilder().setWhitelistOperation(whitelistOp).build()
        val uuidBytes = ByteArray(16).apply { SecureRandom().nextBytes(this) }
        val routable = RoutableMessage.newBuilder()
            .setToDestination(Destination.newBuilder().setDomain(Domain.DOMAIN_VEHICLE_SECURITY).build())
            .setFromDestination(Destination.newBuilder().setRoutingAddress(ByteString.copyFrom(routingAddress)).build())
            .setProtobufMessageAsBytes(unsignedMsg.toByteString())
            .setUuid(ByteString.copyFrom(uuidBytes))
            .build()
        onStateChanged("Eşleştirme İsteği Gönderildi — Konsola Kart Okutun!")
        sendFramedMessage(routable.toByteArray())
    }

    private fun sendFramedMessage(payload: ByteArray) {
        val char = txChar ?: return
        val g = gatt ?: return
        val framed = byteArrayOf(((payload.size shr 8) and 0xFF).toByte(), (payload.size and 0xFF).toByte()) + payload
        char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        char.value = framed
        g.writeCharacteristic(char)
    }

    private fun handleIncomingFrame(chunk: ByteArray) {
        rxBuffer.write(chunk)
        val data = rxBuffer.toByteArray()
        if (data.size < 2) return
        val expectedLen = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        if (data.size < expectedLen + 2) return
        val msgBytes = data.copyOfRange(2, 2 + expectedLen)
        rxBuffer.reset()
        if (data.size > 2 + expectedLen) rxBuffer.write(data, 2 + expectedLen, data.size - (2 + expectedLen))

        try {
            val routable = RoutableMessage.parseFrom(msgBytes)
            if (routable.hasSessionInfo()) {
                sessionInfo = SessionInfo.parseFrom(routable.sessionInfo)
                onStateChanged("Oturum Açık! Sayaç: ${sessionInfo?.counter}")
            } else if (routable.hasProtobufMessageAsBytes()) {
                val fromVehicle = FromVCSECMessage.parseFrom(routable.protobufMessageAsBytes)
                if (fromVehicle.hasCommandStatus()) {
                    onStateChanged("Araç Yanıtı: ${fromVehicle.commandStatus.operationStatus}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Protobuf parse error", e)
            onStateChanged("Yanıt Ayrıştırma Hatası")
        }
    }

    fun close() { gatt?.close(); gatt = null }
}
