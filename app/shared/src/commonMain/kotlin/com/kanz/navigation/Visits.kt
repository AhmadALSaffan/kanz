package com.kanz.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/**
 * Every sign-in gets its own ViewModels. Without this they would live as long as the app,
 * and the next person on the phone would find the state of the last one.
 */
class Visits : ViewModel() {
    private class Visit(val who: String?) : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
    private var current: Visit? = null
    private val ended = mutableListOf<Visit>()

    /** [who] is the signed-in person, or null on the screens before signing in. */
    fun of(who: String?): ViewModelStoreOwner {
        current?.let { if (it.who == who) return it; ended += it }
        return Visit(who).also { current = it }
    }
    /** Not at once: the old screen is still fading out, and signing in may be finishing its work. */
    fun clearEnded() { ended.forEach { it.viewModelStore.clear() }; ended.clear() }
    override fun onCleared() { clearEnded(); current?.viewModelStore?.clear() }
}
