package com.mueper.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 서버 주소/토큰. 폰 안에서만, Android Keystore 키로 암호화해서 저장한다(평문 저장 없음).
 */
object Conn {
    @Volatile var url: String = ""; private set
    @Volatile var token: String = ""; private set
    val isSet get() = url.isNotEmpty() && token.isNotEmpty()

    private const val PREFS = "conn"
    private const val BLOB = "blob"
    private const val ALIAS = "mueper_conn_key"

    fun load(ctx: Context) {
        val blob = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(BLOB, null) ?: return
        try {
            val o = JSONObject(decrypt(blob))
            url = o.getString("url"); token = o.getString("token")
        } catch (_: Exception) {
            clear(ctx)   // 키가 바뀌었거나 손상된 경우: 다시 연결하게 한다
        }
    }

    fun save(ctx: Context, url: String, token: String) {
        val blob = encrypt(JSONObject().put("url", url).put("token", token).toString())
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(BLOB, blob).apply()
        this.url = url; this.token = token
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(BLOB).apply()
        url = ""; token = ""
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(blob: String): String {
        val raw = Base64.decode(blob, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
            .apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12))) }
        return String(c.doFinal(raw, 12, raw.size - 12))
    }
}
