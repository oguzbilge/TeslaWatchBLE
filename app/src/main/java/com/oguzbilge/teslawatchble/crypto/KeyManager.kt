package com.oguzbilge.teslawatchble.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec

class KeyManager(private val context: Context) {
    private val alias = "tesla_watch_p256_key"
    private val prefs = context.getSharedPreferences("tesla_ble_prefs", Context.MODE_PRIVATE)

    init { ensureKeyPair() }

    private fun ensureKeyPair() {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(alias)) {
            val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
            val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
            kpg.initialize(spec)
            kpg.generateKeyPair()
        }
    }

    fun getUncompressedPublicKey(): ByteArray {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val pub = ks.getCertificate(alias).publicKey as ECPublicKey
        val x = pub.w.affineX.toByteArray().toFixed32()
        val y = pub.w.affineY.toByteArray().toFixed32()
        return byteArrayOf(0x04) + x + y
    }

    private fun ByteArray.toFixed32(): ByteArray = when {
        size == 32 -> this
        size > 32 -> copyOfRange(size - 32, size)
        else -> ByteArray(32 - size) + this
    }

    fun saveVin(vin: String) = prefs.edit().putString("vin", vin.trim().uppercase()).apply()
    fun getVin(): String = prefs.getString("vin", "") ?: ""
    fun saveMac(mac: String) = prefs.edit().putString("mac", mac.trim().uppercase()).apply()
    fun getMac(): String = prefs.getString("mac", "") ?: ""

    fun deriveBleName(vin: String = getVin()): String {
        if (vin.length != 17) return ""
        val sha1 = MessageDigest.getInstance("SHA-1").digest(vin.uppercase().toByteArray(Charsets.US_ASCII))
        val hex8 = sha1.copyOfRange(0, 8).joinToString("") { "%02x".format(it) }
        return "S${hex8}C"
    }
}
