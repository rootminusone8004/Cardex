package com.rootminusone8004.cardex.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.res.use
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.data.BusinessCard
import com.rootminusone8004.cardex.databinding.ActivityCardDetailBinding
import com.rootminusone8004.cardex.util.CardIntents
import com.rootminusone8004.cardex.util.applySystemBarInsets
import com.rootminusone8004.cardex.viewmodel.CardDetailViewModel
import com.rootminusone8004.cardex.viewmodel.ViewModelFactory
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class CardDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCardDetailBinding
    private val viewModel: CardDetailViewModel by viewModels { ViewModelFactory.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityCardDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        // Tapping the photo shares the card: show the touch, and say so to screen readers.
        binding.images.ivCard.foreground =
            obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground)).use { it.getDrawable(0) }
        ViewCompat.replaceAccessibilityAction(
            binding.images.ivCard, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
            getString(R.string.action_share_side), null,
        )

        viewModel.card.observe(this) { card ->
            if (card == null) {
                // Deleted (here or elsewhere) or never existed.
                finish()
                return@observe
            }
            render(card)
        }
    }

    private fun render(card: BusinessCard) {
        binding.images.bind(card.frontImagePath, card.backImagePath)

        binding.tvName.text = card.name.ifBlank { getString(R.string.unnamed) }
        binding.tvJobTitle.text = card.jobTitle
        binding.tvJobTitle.isVisible = card.jobTitle.isNotBlank()
        binding.tvCompany.text = card.company
        binding.tvCompany.isVisible = card.company.isNotBlank()

        val contact = binding.layoutContact
        contact.removeAllViews()
        card.phoneList.forEach { p -> addRow(R.drawable.ic_phone, p) { CardIntents.dial(this, p) } }
        card.emailList.forEach { e -> addRow(R.drawable.ic_email, e) { CardIntents.email(this, e) } }
        card.websiteList.forEach { w -> addRow(R.drawable.ic_web, w) { CardIntents.openWebsite(this, w) } }
        if (card.address.isNotBlank()) addRow(R.drawable.ic_place, card.address) { CardIntents.openMap(this, card.address) }
        contact.isVisible = contact.childCount > 0
        binding.tvContactLabel.isVisible = contact.childCount > 0

        binding.tvNotes.text = card.notes
        binding.tvNotes.isVisible = card.notes.isNotBlank()
        binding.tvNotesLabel.isVisible = card.notes.isNotBlank()

        binding.tvAdded.text = getString(
            R.string.added_on,
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(card.createdAt)),
        )

        binding.tvShareHint.isVisible = card.frontImagePath != null || card.backImagePath != null
        binding.images.ivCard.setOnClickListener {
            // The side on show: the back only when it is picked and exists (see CardImagesBinder).
            val back = card.backImagePath != null &&
                (card.frontImagePath == null || binding.images.toggleSide.checkedButtonId == binding.images.btnBack.id)
            lifecycleScope.launch { CardIntents.shareSide(this@CardDetailActivity, card, back) }
        }
        binding.btnShare.setOnClickListener { share(card) }
        binding.btnEdit.setOnClickListener { startActivity(AddEditCardActivity.editIntent(this, card.id)) }
        binding.btnAddContact.setOnClickListener { CardIntents.addToContacts(this, card) }
        binding.btnMore.setOnClickListener { anchor ->
            PopupMenu(this, anchor).apply {
                menuInflater.inflate(R.menu.card_detail_menu, menu)
                setOnMenuItemClickListener {
                    when (it.itemId) {
                        R.id.action_delete -> confirmDelete(card)
                    }
                    true
                }
                show()
            }
        }
    }

    private fun share(card: BusinessCard) {
        lifecycleScope.launch { CardIntents.share(this@CardDetailActivity, card) }
    }

    private fun addRow(@DrawableRes icon: Int, text: String, onClick: () -> Unit) {
        val row = LayoutInflater.from(this).inflate(R.layout.item_info_row, binding.layoutContact, false) as TextView
        row.text = text
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
        row.setOnClickListener { onClick() }
        row.setOnLongClickListener {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText(text, text))
            true
        }
        binding.layoutContact.addView(row)
    }

    private fun confirmDelete(card: BusinessCard) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_body, card.name.ifBlank { getString(R.string.this_card) }))
            .setPositiveButton(R.string.action_delete) { _, _ -> viewModel.delete { finish() } }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    companion object {
        const val EXTRA_CARD_ID = "card_id"

        fun intent(context: Context, id: Long) =
            Intent(context, CardDetailActivity::class.java).putExtra(EXTRA_CARD_ID, id)
    }
}
