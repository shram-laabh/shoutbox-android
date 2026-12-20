package com.shoutboxapp.shoutbox.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.NameRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SavedName {
    /** Still reading the database. */
    object Loading : SavedName
    object Missing : SavedName
    data class Present(val name: String) : SavedName
}

@HiltViewModel
class NameViewModel @Inject constructor(
    private val repository: NameRepository,
) : ViewModel() {

    val savedName: StateFlow<SavedName> = repository.name
        .map { if (it.isNullOrEmpty()) SavedName.Missing else SavedName.Present(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SavedName.Loading)

    fun setName(name: String) {
        viewModelScope.launch { repository.setName(name) }
    }
}
