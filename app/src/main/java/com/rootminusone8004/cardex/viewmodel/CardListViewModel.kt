package com.rootminusone8004.cardex.viewmodel

import android.net.Uri
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.rootminusone8004.cardex.data.BusinessCard
import com.rootminusone8004.cardex.data.CardRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class CardListViewModel(private val repository: CardRepository) : ViewModel() {

    private val query = MutableStateFlow("")

    val cards: LiveData<List<BusinessCard>> = query
        .flatMapLatest { repository.observeCards(it) }
        .asLiveData()

    val isSearching: Boolean get() = query.value.isNotBlank()

    fun setQuery(q: String) {
        query.value = q
    }

    /** Moves the scanner's images into app storage; returns the front and (optional) back paths. */
    suspend fun importScan(front: File, back: File?): Pair<String, String?> {
        val frontPath = repository.importImage(Uri.fromFile(front))
        val backPath = back?.let { repository.importImage(Uri.fromFile(it)) }
        front.delete()
        back?.delete()
        return frontPath to backPath
    }

    fun delete(card: BusinessCard) {
        viewModelScope.launch { repository.delete(card) }
    }
}
