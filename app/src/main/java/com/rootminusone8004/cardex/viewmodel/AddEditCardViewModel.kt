package com.rootminusone8004.cardex.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rootminusone8004.cardex.data.BusinessCard
import com.rootminusone8004.cardex.data.CardRepository
import com.rootminusone8004.cardex.scan.CardImages
import com.rootminusone8004.cardex.scan.CardParser
import com.rootminusone8004.cardex.scan.CardTextRecognizer
import com.rootminusone8004.cardex.ui.AddEditCardActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AddEditCardViewModel(
    handle: SavedStateHandle,
    private val repository: CardRepository,
    private val recognizer: CardTextRecognizer,
) : ViewModel() {

    sealed interface State {
        data object Loading : State
        /** [card] holds the values to show in the form; [message] is a one-off notice. */
        data class Ready(val card: BusinessCard, val message: Message? = null) : State
    }

    sealed interface Message {
        data object NoText : Message
        data class OcrFailed(val reason: String?) : Message
    }

    private val id: Long = handle[AddEditCardActivity.EXTRA_CARD_ID] ?: 0L
    val isNew: Boolean = id == 0L
    private var saved = false

    private val _state = MutableLiveData<State>(State.Loading)
    val state: LiveData<State> = _state

    /** The card the form edits; for a new scan it carries the image paths and recognised text. */
    var base: BusinessCard = BusinessCard()
        private set

    init {
        viewModelScope.launch {
            if (isNew) {
                val front: String? = handle[AddEditCardActivity.EXTRA_FRONT_IMAGE]
                val back: String? = handle[AddEditCardActivity.EXTRA_BACK_IMAGE]
                base = BusinessCard(frontImagePath = front, backImagePath = back)
                _state.value = recognize(front, back)
            } else {
                base = repository.getCard(id) ?: BusinessCard()
                _state.value = State.Ready(base)
            }
        }
    }

    private suspend fun recognize(front: String?, back: String?): State {
        return try {
            val lines = listOfNotNull(front, back).flatMap { path ->
                val file = File(path)
                val reading = recognizer.recognize(file)
                // The card was photographed sideways or upside down: store it the right way up.
                if (reading.rotation != 0) {
                    withContext(Dispatchers.IO) {
                        CardImages.load(file)?.let { CardImages.save(CardImages.rotate(it, reading.rotation), file) }
                    }
                }
                reading.lines
            }
            val parsed = CardParser.parse(lines)
            base = base.copy(rawText = parsed.rawText)
            State.Ready(
                card = base.copy(
                    name = parsed.name,
                    jobTitle = parsed.jobTitle,
                    company = parsed.company,
                    phones = parsed.phones.joinToString("\n"),
                    emails = parsed.emails.joinToString("\n"),
                    websites = parsed.websites.joinToString("\n"),
                    address = parsed.address,
                ),
                message = if (lines.none { !it.structuredOnly }) Message.NoText else null,
            )
        } catch (e: Exception) {
            State.Ready(base, Message.OcrFailed(e.message))
        }
    }

    fun messageShown() {
        val s = _state.value
        if (s is State.Ready && s.message != null) _state.value = s.copy(message = null)
    }

    /** Saves the form values over [base]; calls back with the card's id. */
    fun save(edited: BusinessCard, onSaved: (Long) -> Unit) {
        viewModelScope.launch {
            val newId = repository.save(edited)
            saved = true
            onSaved(newId)
        }
    }

    override fun onCleared() {
        // A discarded new scan should not leave its images behind.
        if (isNew && !saved) {
            repository.deleteImage(base.frontImagePath)
            repository.deleteImage(base.backImagePath)
        }
    }
}
