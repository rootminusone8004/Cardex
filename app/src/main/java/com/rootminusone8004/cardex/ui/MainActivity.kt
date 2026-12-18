package com.rootminusone8004.cardex.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.rootminusone8004.cardex.sync.CardSync
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.data.BusinessCard
import com.rootminusone8004.cardex.databinding.ActivityMainBinding
import com.rootminusone8004.cardex.ui.adapter.CardAdapter
import com.rootminusone8004.cardex.util.CardIntents
import com.rootminusone8004.cardex.util.applySystemBarInsets
import com.rootminusone8004.cardex.viewmodel.CardListViewModel
import com.rootminusone8004.cardex.viewmodel.ViewModelFactory
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: CardListViewModel by viewModels { ViewModelFactory.Factory }
    private lateinit var adapter: CardAdapter

    private val scanLauncher = registerForActivityResult(ScanCardActivity.Contract()) { result ->
        if (result != null) importScan(result)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)

        adapter = CardAdapter(
            onClick = { startActivity(CardDetailActivity.intent(this, it.id)) },
            onCall = { _, phone -> CardIntents.dial(this, phone) },
        )
        binding.recyclerView.adapter = adapter
        attachSwipeToDelete(binding.recyclerView)

        binding.etSearch.doAfterTextChanged {
            val q = it?.toString().orEmpty()
            binding.btnClearSearch.isVisible = q.isNotEmpty()
            viewModel.setQuery(q)
        }
        binding.btnClearSearch.setOnClickListener { binding.etSearch.text = null }

        binding.fabScan.setOnClickListener { scanLauncher.launch(Unit) }
        binding.btnLanguage.setOnClickListener { chooseLanguage() }
        binding.btnSync.setOnClickListener { startActivity(Intent(this, SyncActivity::class.java)) }
        if (savedInstanceState == null) CardSync.scheduleAuto(this)

        // Shrink the FAB to its icon while scrolling down the list.
        binding.recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy > 4) binding.fabScan.shrink() else if (dy < -4) binding.fabScan.extend()
            }
        })

        viewModel.cards.observe(this) { cards ->
            adapter.submitList(cards)
            val empty = cards.isEmpty()
            binding.layoutEmpty.isVisible = empty
            binding.tvEmptyBody.isVisible = !viewModel.isSearching
            binding.tvEmptyTitle.setText(if (viewModel.isSearching) R.string.empty_search else R.string.empty_title)
            binding.tvCardCount.isVisible = !empty && !viewModel.isSearching
            binding.tvCardCount.text = if (cards.size == 1) getString(R.string.card_count_one)
            else getString(R.string.card_count, cards.size)
        }
    }

    /** Switches the app between the system language, English and Bangla. */
    private fun chooseLanguage() {
        val tags = listOf("", "en", "bn-BD")
        val labels = arrayOf(
            getString(R.string.language_system),
            getString(R.string.language_english),
            getString(R.string.language_bangla),
        )
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val checked = tags.indexOfFirst { it.isNotEmpty() && current.startsWith(it.substringBefore('-')) }
            .takeIf { it >= 0 } ?: 0
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_language)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                dialog.dismiss()
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags[which]))
            }
            .show()
    }

    private fun importScan(scan: ScanCardActivity.Result) {
        binding.layoutBusy.isVisible = true
        lifecycleScope.launch {
            try {
                val (front, back) = viewModel.importScan(scan.front, scan.back)
                startActivity(AddEditCardActivity.newCardIntent(this@MainActivity, front, back))
            } catch (e: Exception) {
                Snackbar.make(binding.root, getString(R.string.scan_failed, e.message), Snackbar.LENGTH_LONG).show()
            } finally {
                binding.layoutBusy.isVisible = false
            }
        }
    }

    private fun attachSwipeToDelete(recyclerView: RecyclerView) {
        val callback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.RIGHT) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.bindingAdapterPosition
                val card = adapter.currentList.getOrNull(position) ?: return
                confirmDelete(card) { deleted ->
                    if (!deleted) adapter.notifyItemChanged(position)
                }
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(recyclerView)
    }

    private fun confirmDelete(card: BusinessCard, onResult: (Boolean) -> Unit) {
        var deleted = false
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_body, card.name.ifBlank { getString(R.string.this_card) }))
            .setPositiveButton(R.string.action_delete) { _, _ ->
                deleted = true
                viewModel.delete(card)
                Snackbar.make(binding.root, R.string.card_deleted, Snackbar.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .setOnDismissListener { onResult(deleted) }
            .show()
    }
}
