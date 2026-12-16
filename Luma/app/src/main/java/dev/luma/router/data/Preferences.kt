package dev.luma.router.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dev.luma.router.domain.*
import kotlinx.coroutines.flow.*
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import android.util.Base64

private val Context.store by preferencesDataStore("luma")
data class Options(val values: Map<String,String> = emptyMap()) {
    operator fun get(key:String) = values[key].orEmpty()
    fun flag(key:String) = this[key] == "true"
    fun order(key:String="order") = this[key].split(',').filter { it.isNotEmpty() }
    val budget get() = this["budget"].toIntOrNull() ?: 768
    fun mode(routes:List<Route>) = Mode.entries.firstOrNull { it.name == this["mode"] } ?: RouterEngine().default(routes)
}
class Settings(private val ctx: Context) {
    val state = ctx.store.data.map { prefs -> Options(prefs.asMap().entries.associate { it.key.name to it.value.toString() }) }
    suspend fun put(key:String, value:Any) { ctx.store.edit { it[stringPreferencesKey(key)] = value.toString() } }
}

// A distinct non-exportable Android Keystore key per connection. The preferences file
// contains only random IV + authenticated ciphertext. Deleting the key destroys access
// even if old flash pages persist. No credential in Room, DataStore or saved UI state.
class Vault(ctx: Context) {
    private val disk = ctx.getSharedPreferences("cipher",Context.MODE_PRIVATE)
    private val ks get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun alias(id:String) = "luma.$id"
    @Synchronized fun put(id:String,value:String) {
        if(value.isBlank()) return remove(id)
        val key = ks.getKey(alias(id),null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias(id),KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).build())
            generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key)
        cipher.updateAAD(id.toByteArray())
        check(disk.edit().putString(id,Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)).commit())
    }
    @Synchronized fun get(id:String):String {
        val blob = disk.getString(id,null)?.let { Base64.decode(it,Base64.NO_WRAP) } ?: return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,ks.getKey(alias(id),null),GCMParameterSpec(128,blob,0,12))
        cipher.updateAAD(id.toByteArray())
        return String(cipher.doFinal(blob,12,blob.size-12),Charsets.UTF_8)
    }
    fun redact(text:String) = Redact.clean(text,disk.all.keys.map { get(it) })
    @Synchronized fun remove(id:String) {
        ks.deleteEntry(alias(id))
        check(disk.edit().remove(id).commit())
    }
    @Synchronized fun clear() {
        val keys=ks
        keys.aliases().toList().filter { it.startsWith("luma.") }.forEach { keys.deleteEntry(it) }
        check(disk.edit().clear().commit())
    }
}
