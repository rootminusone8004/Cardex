package com.rootminusone8004.cardex.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.rootminusone8004.cardex.data.BusinessCard
import com.rootminusone8004.cardex.data.CardRepository
import com.rootminusone8004.cardex.ui.CardDetailActivity
import kotlinx.coroutines.launch

class CardDetailViewModel(
    handle: SavedStateHandle,
    private val repository: CardRepository,
) : ViewModel() {

    private val id: Long = handle[CardDetailActivity.EXTRA_CARD_ID] ?: 0L

    val card: LiveData<BusinessCard?> = repository.observeCard(id).asLiveData()

    fun delete(onDone: () -> Unit) {
        val current = card.value ?: return
        viewModelScope.launch {
            repository.delete(current)
            onDone()
        }
    }
}
