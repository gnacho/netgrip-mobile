package dev.gnacho.netgrip.presentation

import androidx.lifecycle.ViewModel
import dev.gnacho.netgrip.data.api.NetGripApi

/**
 * Guarda el [ShellViewModel] del router activo en el ViewModelStore de la
 * plataforma. Sobrevive a una recreacion de la Activity y, al cambiar de
 * router o cerrar la sesion, cierra el anterior para que no siga sondeando
 * con una sesion que ya no se usa.
 */
class ShellViewModelHolder(
    private val factory: (NetGripApi) -> ShellViewModel = { ShellViewModel(it) },
) : ViewModel() {

    private var api: NetGripApi? = null
    private var current: ShellViewModel? = null

    /** El ViewModel de [api]: el mismo mientras no cambie la sesion. */
    fun obtain(api: NetGripApi): ShellViewModel {
        val existing = current
        if (existing != null && this.api === api && !existing.isClosed) return existing
        existing?.close()
        return factory(api).also {
            this.api = api
            current = it
        }
    }

    /** Cierra el ViewModel de [api] si sigue siendo el activo. */
    fun release(api: NetGripApi) {
        if (this.api !== api) return
        current?.close()
        current = null
        this.api = null
    }

    override fun onCleared() {
        current?.close()
        current = null
        api = null
    }
}
