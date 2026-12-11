package com.hbx.music

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec

object Vault {

    data class Item(val id: String, val name: String, val mime: String, val size: Long, val trashed: Long = 0L, val orig: String = "")

    @Volatile
    var unlocked = false

    /** Set when the whole app went to the background; the hidden home then closes itself. */
    @Volatile
    var closeHome = false

    private const val PREF = "hbx_vault"
    private const val ALIAS = "hbx_vault_key"
    private const val TRANSFORM = "AES/CTR/NoPadding"
    private val lock = Any()

    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    // ---------- PIN ----------

    fun hasPin(c: Context): Boolean = prefs(c).contains("hash")

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 60_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun setPin(c: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(c).edit()
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
            .putInt("fails", 0)
            .putLong("lockUntil", 0L)
            .apply()
    }

    /** Milliseconds left until another PIN attempt is allowed (0 = allowed). */
    fun lockLeft(c: Context): Long =
        maxOf(0L, prefs(c).getLong("lockUntil", 0L) - System.currentTimeMillis())

    fun failCount(c: Context): Int = prefs(c).getInt("fails", 0)

    fun verify(c: Context, pin: String): Boolean {
        if (lockLeft(c) > 0) return false
        val p = prefs(c)
        val salt = Base64.decode(p.getString("salt", "") ?: "", Base64.NO_WRAP)
        val want = Base64.decode(p.getString("hash", "") ?: "", Base64.NO_WRAP)
        val ok = MessageDigest.isEqual(hash(pin, salt), want)
        if (ok) {
            p.edit().putInt("fails", 0).putLong("lockUntil", 0L).apply()
        } else {
            val f = p.getInt("fails", 0) + 1
            val e = p.edit().putInt("fails", f)
            if (f >= 5) {
                e.putLong("lockUntil", System.currentTimeMillis() + 30_000L * (1L shl minOf(f - 5, 6)))
            }
            e.apply()
        }
        return ok
    }

    // ---------- storage ----------

    private fun dir(c: Context): File = File(c.filesDir, "vault").apply { mkdirs() }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(
            KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_CTR)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    /** Encrypts [input] into the vault under [id]. Returns bytes stored. */
    fun store(c: Context, input: InputStream, id: String): Long {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        var total = 0L
        File(dir(c), "$id.bin").outputStream().buffered().use { fo ->
            fo.write(iv.size)
            fo.write(iv)
            CipherOutputStream(fo, cipher).use { co ->
                total = input.copyTo(co, 64 * 1024)
            }
        }
        return total
    }

    /** Decrypts vault file [id] into [out]. */
    fun load(c: Context, id: String, out: OutputStream) {
        File(dir(c), "$id.bin").inputStream().buffered().use { fi ->
            val n = fi.read()
            if (n <= 0 || n > 32) throw IOException("Corrupt vault file")
            val iv = ByteArray(n)
            var off = 0
            while (off < n) {
                val r = fi.read(iv, off, n - off)
                if (r < 0) throw IOException("Corrupt vault file")
                off += r
            }
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key(), IvParameterSpec(iv))
            CipherInputStream(fi, cipher).copyTo(out, 64 * 1024)
        }
    }

    // ---------- index ----------

    private fun readIndex(c: Context): MutableList<Item> {
        val f = File(dir(c), "index.json")
        if (!f.exists()) return mutableListOf()
        return try {
            val a = JSONArray(f.readText())
            MutableList(a.length()) { i ->
                val o = a.getJSONObject(i)
                Item(o.getString("id"), o.getString("name"), o.getString("mime"), o.getLong("size"), o.optLong("trashed", 0L), o.optString("orig", ""))
            }
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    private fun writeIndex(c: Context, list: List<Item>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("mime", it.mime).put("size", it.size).put("trashed", it.trashed).put("orig", it.orig))
        }
        val tmp = File(dir(c), "index.tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(File(dir(c), "index.json"))
    }

    fun items(c: Context): List<Item> = synchronized(lock) { readIndex(c) }

    fun active(c: Context): List<Item> = items(c).filter { it.trashed == 0L }

    fun trashed(c: Context): List<Item> = items(c).filter { it.trashed != 0L }

    /** ts = 0 restores the item from trash. */
    fun setTrashed(c: Context, id: String, ts: Long) {
        synchronized(lock) {
            val l = readIndex(c)
            val i = l.indexOfFirst { it.id == id }
            if (i >= 0) {
                l[i] = l[i].copy(trashed = ts)
                writeIndex(c, l)
            }
        }
    }

    /** Permanently deletes trashed items older than [olderThanMs] (use -1 to empty the whole trash). */
    fun purgeTrash(c: Context, olderThanMs: Long) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val l = readIndex(c)
            val gone = l.filter { it.trashed != 0L && now - it.trashed > olderThanMs }
            if (gone.isNotEmpty()) {
                l.removeAll(gone.toSet())
                writeIndex(c, l)
                for (g in gone) File(dir(c), g.id + ".bin").delete()
            }
        }
    }

    fun emptyTrash(c: Context) = purgeTrash(c, -1L)

    fun add(c: Context, item: Item) = synchronized(lock) {
        val l = readIndex(c)
        l.add(item)
        writeIndex(c, l)
    }

    fun remove(c: Context, id: String) = synchronized(lock) {
        val l = readIndex(c)
        l.removeAll { it.id == id }
        writeIndex(c, l)
        File(dir(c), "$id.bin").delete()
    }

    /** Deletes a partially written file that never made it into the index. */
    fun discard(c: Context, id: String) {
        File(dir(c), "$id.bin").delete()
    }
}
