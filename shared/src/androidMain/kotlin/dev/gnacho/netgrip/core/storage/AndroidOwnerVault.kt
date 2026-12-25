package dev.gnacho.netgrip.core.storage

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import android.util.Base64
import dev.gnacho.netgrip.session.OwnerVault
import dev.gnacho.netgrip.session.VaultRead
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Token de propietario cifrado con una clave RSA del Keystore que solo
 * descifra si el usuario se ha autenticado con el bloqueo del movil en los
 * ultimos [VALIDITY_SECONDS] segundos (huella o cara fuertes, PIN, patron o
 * contrasena del movil).
 *
 * RSA y no AES: cifrar usa la parte publica y no pide autenticarse, asi que
 * guardar el token al entrar o al migrarlo no saca ningun dialogo. Solo
 * leerlo para un cambio lo pide.
 *
 * Si el usuario quita el bloqueo de pantalla, Android invalida la clave para
 * siempre: [read] devuelve [VaultRead.Invalidated] y hay que volver a entrar
 * con contrasena.
 */
class AndroidOwnerVault(context: Context) : OwnerVault {

    private val appContext = context.applicationContext
    private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val keyStore by lazy { KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) } }

    override suspend fun available(): Boolean = withContext(Dispatchers.IO) {
        appContext.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
    }

    override suspend fun contains(key: String): Boolean = withContext(Dispatchers.IO) {
        prefs.contains(key)
    }

    override suspend fun save(key: String, value: String): Boolean = withContext(Dispatchers.IO) {
        if (!available()) return@withContext false
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, publicKey(), OAEP)
            val payload = Base64.encodeToString(cipher.doFinal(value.encodeToByteArray()), Base64.NO_WRAP)
            prefs.edit().putString(key, payload).commit()
        }.getOrDefault(false)
    }

    override suspend fun read(key: String): VaultRead = withContext(Dispatchers.IO) {
        val payload = prefs.getString(key, null) ?: return@withContext VaultRead.Missing
        val private = try {
            keyStore.getKey(KEY_ALIAS, null) as? PrivateKey
        } catch (_: Exception) {
            null
        } ?: return@withContext VaultRead.Invalidated
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, private, OAEP)
            VaultRead.Value(String(cipher.doFinal(Base64.decode(payload, Base64.NO_WRAP))))
        } catch (_: KeyPermanentlyInvalidatedException) {
            dropKey()
            VaultRead.Invalidated
        } catch (_: UserNotAuthenticatedException) {
            VaultRead.Locked
        } catch (error: Exception) {
            // Algunos fabricantes envuelven la excepcion del Keystore.
            when (error.cause) {
                is KeyPermanentlyInvalidatedException -> {
                    dropKey()
                    VaultRead.Invalidated
                }
                // Lo desconocido no borra nada: se vuelve a pedir el bloqueo.
                else -> VaultRead.Locked
            }
        }
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        prefs.edit().remove(key).apply()
    }

    /**
     * Parte publica fuera del Keystore: el proveedor del Keystore aplica a la
     * publica las mismas restricciones que a la privada, y con la copia el
     * cifrado no pide autenticarse.
     */
    @Synchronized
    private fun publicKey(): PublicKey {
        val existing = keyStore.getCertificate(KEY_ALIAS)?.publicKey ?: generate()
        return KeyFactory.getInstance(existing.algorithm).generatePublic(X509EncodedKeySpec(existing.encoded))
    }

    private fun generate(): PublicKey {
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(2048)
            .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
            .setUserAuthenticationRequired(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(
                VALIDITY_SECONDS,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(VALIDITY_SECONDS)
        }
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE)
        generator.initialize(builder.build())
        return generator.generateKeyPair().public
    }

    /** Una clave invalidada no vuelve: se borra para crear otra al guardar. */
    private fun dropKey() {
        runCatching { keyStore.deleteEntry(KEY_ALIAS) }
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS_NAME = "netgrip_owner"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "netgrip_owner_key"
        const val TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"

        /** Algo mas que la ventana de la app (5 min): manda la de la app. */
        const val VALIDITY_SECONDS = 330

        // MGF1 con SHA-1: es el unico que el Keystore admite en todas las
        // versiones; el resumen principal es SHA-256.
        val OAEP = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)
    }
}
