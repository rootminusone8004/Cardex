package com.rootminusone8004.cardex.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.data.BusinessCard
import com.rootminusone8004.cardex.databinding.ActivityAddEditCardBinding
import com.rootminusone8004.cardex.util.applySystemBarInsets
import com.rootminusone8004.cardex.viewmodel.AddEditCardViewModel
import com.rootminusone8004.cardex.viewmodel.AddEditCardViewModel.Message
import com.rootminusone8004.cardex.viewmodel.AddEditCardViewModel.State
import com.rootminusone8004.cardex.viewmodel.ViewModelFactory

/** Reviews the details read from a fresh scan, or edits a saved card. */
class AddEditCardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddEditCardBinding
    private val viewModel: AddEditCardViewModel by viewModels { ViewModelFactory.Factory }

    /** True once the form holds the view model's values; the fields then keep their own state. */
    private var formFilled = false
    private var initial: BusinessCard? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityAddEditCardBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root, includeIme = true)
        formFilled = savedInstanceState?.getBoolean(KEY_FORM_FILLED) ?: false

        binding.tvTitle.setText(if (viewModel.isNew) R.string.title_new_card else R.string.title_edit_card)
        binding.tvReviewHint.isVisible = viewModel.isNew
        binding.btnClose.setOnClickListener { leave() }
        binding.btnSave.setOnClickListener { save() }
        binding.btnToggleRaw.setOnClickListener {
            val show = !binding.tvRawText.isVisible
            binding.tvRawText.isVisible = show
            binding.btnToggleRaw.setText(if (show) R.string.hide_raw_text else R.string.show_raw_text)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = leave()
        })

        viewModel.state.observe(this) { state -> render(state) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_FORM_FILLED, formFilled)
    }

    private fun render(state: State) {
        val loading = state is State.Loading
        binding.layoutReading.isVisible = loading
        binding.layoutForm.isVisible = !loading
        binding.btnSave.isEnabled = !loading
        if (state !is State.Ready) {
            binding.images.bind(
                intent.getStringExtra(EXTRA_FRONT_IMAGE),
                intent.getStringExtra(EXTRA_BACK_IMAGE),
            )
            return
        }

        val card = state.card
        initial = card
        binding.images.bind(card.frontImagePath, card.backImagePath)
        if (!formFilled) {
            fill(card)
            formFilled = true
        }
        binding.tvRawText.text = viewModel.base.rawText
        binding.btnToggleRaw.isVisible = viewModel.base.rawText.isNotBlank()

        state.message?.let { message ->
            val text = when (message) {
                Message.NoText -> getString(R.string.no_text_found)
                is Message.OcrFailed -> getString(R.string.ocr_failed, message.reason)
            }
            Snackbar.make(binding.root, text, Snackbar.LENGTH_LONG).show()
            viewModel.messageShown()
        }
    }

    private fun fill(card: BusinessCard) = with(binding) {
        etName.setText(card.name)
        etJobTitle.setText(card.jobTitle)
        etCompany.setText(card.company)
        etPhones.setText(card.phones)
        etEmails.setText(card.emails)
        etWebsites.setText(card.websites)
        etAddress.setText(card.address)
        etNotes.setText(card.notes)
    }

    private fun readForm(): BusinessCard = with(binding) {
        fun multi(text: CharSequence?) =
            text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        viewModel.base.copy(
            name = etName.text.toString().trim(),
            jobTitle = etJobTitle.text.toString().trim(),
            company = etCompany.text.toString().trim(),
            phones = multi(etPhones.text),
            emails = multi(etEmails.text),
            websites = multi(etWebsites.text),
            address = etAddress.text.toString().trim(),
            notes = etNotes.text.toString().trim(),
        )
    }

    private fun save() {
        val card = readForm()
        if (card.name.isBlank() && card.company.isBlank() && card.phones.isBlank() && card.emails.isBlank()) {
            Snackbar.make(binding.root, R.string.empty_card_warning, Snackbar.LENGTH_SHORT).show()
            return
        }
        binding.btnSave.isEnabled = false
        viewModel.save(card) { id ->
            if (viewModel.isNew) startActivity(CardDetailActivity.intent(this, id))
            finish()
        }
    }

    /** Asks before throwing away a new scan or unsaved edits. */
    private fun leave() {
        val start = initial
        val changed = start != null && readForm().let {
            it.name != start.name || it.jobTitle != start.jobTitle || it.company != start.company ||
                it.phones != start.phones || it.emails != start.emails || it.websites != start.websites ||
                it.address != start.address || it.notes != start.notes
        }
        if (!viewModel.isNew && !changed) {
            finish()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.discard_title)
            .setMessage(if (viewModel.isNew) R.string.discard_body else R.string.discard_body_edit)
            .setPositiveButton(R.string.action_discard) { _, _ -> finish() }
            .setNegativeButton(R.string.action_keep_editing, null)
            .show()
    }

    companion object {
        const val EXTRA_CARD_ID = "card_id"
        const val EXTRA_FRONT_IMAGE = "front_image"
        const val EXTRA_BACK_IMAGE = "back_image"
        private const val KEY_FORM_FILLED = "form_filled"

        fun newCardIntent(context: Context, front: String, back: String?) =
            Intent(context, AddEditCardActivity::class.java)
                .putExtra(EXTRA_FRONT_IMAGE, front)
                .putExtra(EXTRA_BACK_IMAGE, back)

        fun editIntent(context: Context, id: Long) =
            Intent(context, AddEditCardActivity::class.java).putExtra(EXTRA_CARD_ID, id)
    }
}
