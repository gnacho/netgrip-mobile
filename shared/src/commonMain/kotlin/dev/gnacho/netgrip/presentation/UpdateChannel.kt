package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.core.storage.SecureStorage

/** Si la comprobacion de actualizaciones tiene en cuenta las pre-releases. */
interface UpdateChannelStore {
    suspend fun includePreReleases(): Boolean

    suspend fun setIncludePreReleases(value: Boolean)
}

/** Guarda el canal en el almacen del movil, como el tema o el idioma. */
class StoredUpdateChannel(private val storage: SecureStorage) : UpdateChannelStore {
    override suspend fun includePreReleases(): Boolean =
        runCatching { storage.read(KEY) }.getOrNull() == "true"

    override suspend fun setIncludePreReleases(value: Boolean) {
        runCatching { if (value) storage.save(KEY, "true") else storage.delete(KEY) }
    }

    private companion object {
        const val KEY = "app.update.prereleases"
    }
}
