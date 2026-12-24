package com.agon.app.data

import android.content.Context
import android.graphics.Bitmap
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.ByteArrayOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object Ids {
    fun uuid(): String = UUID.randomUUID().toString()
    fun ref(): String = uuid().replace("-", "").take(6).uppercase()
    fun otp(): String = (100000 + SecureRandom().nextInt(900000)).toString()
}

object Hash {
    fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(("agon::" + s).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun verify(s: String, hash: String): Boolean = sha256(s) == hash
}

/** RFC 6238 TOTP (HMAC-SHA1, 30s step, 6 digits) used for two-factor authentication. */
object Totp {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun generateSecret(len: Int = 16): String {
        val r = SecureRandom()
        return (1..len).map { ALPHABET[r.nextInt(ALPHABET.length)] }.joinToString("")
    }

    private fun base32Decode(s: String): ByteArray {
        val clean = s.uppercase().filter { it in ALPHABET }
        val out = ByteArrayOutputStream()
        var buffer = 0
        var bitsLeft = 0
        for (ch in clean) {
            val v = ALPHABET.indexOf(ch)
            if (v < 0) continue
            buffer = (buffer shl 5) or v
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out.write((buffer shr (bitsLeft - 8)) and 0xff)
                bitsLeft -= 8
            }
        }
        return out.toByteArray()
    }

    fun code(secret: String, timeMillis: Long): String {
        return try {
            val key = base32Decode(secret)
            val counter = timeMillis / 1000L / 30L
            val msg = ByteArray(8)
            var c = counter
            for (i in 7 downTo 0) {
                msg[i] = (c and 0xffL).toByte()
                c = c ushr 8
            }
            val mac = Mac.getInstance("HmacSHA1")
            mac.init(SecretKeySpec(key, "HmacSHA1"))
            val h = mac.doFinal(msg)
            val off = (h[h.size - 1].toInt() and 0x0f)
            val bin = ((h[off].toInt() and 0x7f) shl 24) or
                ((h[off + 1].toInt() and 0xff) shl 16) or
                ((h[off + 2].toInt() and 0xff) shl 8) or
                (h[off + 3].toInt() and 0xff)
            (bin % 1_000_000).toString().padStart(6, '0')
        } catch (t: Throwable) {
            "000000"
        }
    }

    fun secondsRemaining(timeMillis: Long): Int = 30 - ((timeMillis / 1000L) % 30L).toInt()

    fun verify(secret: String, input: String, timeMillis: Long): Boolean {
        val c = Fmt.normalizeDigits(input).replace(" ", "").trim()
        if (c.length != 6 || c.any { !it.isDigit() }) return false
        return c == code(secret, timeMillis) || c == code(secret, timeMillis - 30_000L) || c == code(secret, timeMillis + 30_000L)
    }
}

object Qr {
    fun bitmap(text: String, size: Int = 520): ImageBitmap? = try {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            pixels[y * w + x] = if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
    } catch (t: Throwable) {
        null
    }
}

/** Android Keystore backed AES-GCM helper: protects the database passphrase and backups. */
object KeystoreHelper {
    private const val KEY_ALIAS = "agon_fund_master_key"
    private const val PREFS = "agon_secure"
    private const val KEY_DB = "db_key"

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(KEY_ALIAS)) {
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            gen.init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            gen.generateKey()
        }
        return ks.getKey(KEY_ALIAS, null) as SecretKey
    }

    fun encrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(data)
        return iv + ct
    }

    fun decrypt(data: ByteArray): ByteArray {
        val iv = data.copyOfRange(0, 12)
        val ct = data.copyOfRange(12, data.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ct)
    }

    /** Returns the 32-byte SQLCipher passphrase, creating and wrapping it on first use. */
    fun dbPassphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_DB, null)
        if (stored != null) {
            try {
                val raw = Base64.decode(stored, Base64.NO_WRAP)
                val pass = decrypt(raw)
                if (pass.size == 32) return pass
            } catch (t: Throwable) {
                // Key was invalidated or data corrupted: the old encrypted DB is unreadable.
                AppDatabase.wipeFiles(context)
            }
        }
        val pass = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val wrapped = encrypt(pass)
        prefs.edit().putString(KEY_DB, Base64.encodeToString(wrapped, Base64.NO_WRAP)).apply()
        return pass
    }
}
