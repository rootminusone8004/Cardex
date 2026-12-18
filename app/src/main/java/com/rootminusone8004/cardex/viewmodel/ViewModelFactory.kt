package com.rootminusone8004.cardex.viewmodel

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rootminusone8004.cardex.CardexApp

/** Builds every view model from the app-wide repository; intent extras arrive in the SavedStateHandle. */
object ViewModelFactory {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            CardListViewModel((this[APPLICATION_KEY] as CardexApp).repository)
        }
        initializer {
            CardDetailViewModel(createSavedStateHandle(), (this[APPLICATION_KEY] as CardexApp).repository)
        }
        initializer {
            val app = this[APPLICATION_KEY] as CardexApp
            AddEditCardViewModel(createSavedStateHandle(), app.repository, app.recognizer)
        }
    }
}
