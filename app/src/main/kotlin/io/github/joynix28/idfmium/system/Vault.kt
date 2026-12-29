// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.system

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.github.joynix28.idfmium.net.Jx
import io.github.joynix28.idfmium.net.Key
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Les clés d'accès, autant que l'on veut par service. Chiffrées avec une clé que seul ce téléphone connaît,
 * jamais sauvegardées ailleurs, envoyées seulement au service à qui elles appartiennent.
 */
class Vault(c: Context) {
    private val box = c.getSharedPreferences("cles", Context.MODE_PRIVATE)
    private val keys_ by lazy { MutableStateFlow(open()) }
    val keys: StateFlow<List<Key>> get() = keys_

    /** Celles de ce service, dans l'ordre. */
    fun of(service: String): List<Key> = keys_.value.filter { it.of == service && it.on }

    private fun secret(): SecretKey { val s = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (s.getKey("idfmium", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder("idfmium", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()) }.generateKey() }
    private fun clear(v: String): String? = runCatching { val b = Base64.decode(v, Base64.NO_WRAP); val x = Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, b, 0, 12)); String(x.doFinal(b, 12, b.size - 12)) }.getOrNull()

    private fun open(): List<Key> {
        box.getString("liste", null)?.let { v -> return clear(v)?.let { j -> runCatching { Jx.decodeFromString(ListSerializer(Key.serializer()), j) }.getOrNull() }.orEmpty() }
        // Les versions précédentes gardaient une clé par service, chacune sous son nom.
        return listOf("PRIM", "SNCF", "GEMINI").mapNotNull { n -> box.getString(n, null)?.let(::clear)?.let { Key(n.lowercase() + "0", n, it) } }
    }

    /** Rend faux si ce téléphone n'a pas pu chiffrer : rien n'est alors changé. */
    @Synchronized private fun change(f: (List<Key>) -> List<Key>): Boolean {
        val n = f(keys_.value)
        return runCatching { val x = Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.ENCRYPT_MODE, secret()); box.edit().clear().putString("liste", Base64.encodeToString(x.iv + x.doFinal(Jx.encodeToString(ListSerializer(Key.serializer()), n).toByteArray()), Base64.NO_WRAP)).apply(); keys_.value = n }.isSuccess
    }
    fun has(secret: String) = keys_.value.any { it.secret == secret }
    fun add(k: Key): Boolean = change { l -> l.filter { it.secret != k.secret } + k }
    fun set(k: Key): Boolean = change { l -> l.map { if (it.id == k.id) k else it } }
    fun remove(id: String): Boolean = change { l -> l.filter { it.id != id } }
    fun erase() { box.edit().clear().apply(); keys_.value = emptyList() }
}
