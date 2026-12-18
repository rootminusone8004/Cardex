package com.rootminusone8004.cardex.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.data.BusinessCard
import com.rootminusone8004.cardex.databinding.ItemCardBinding
import java.io.File

class CardAdapter(
    private val onClick: (BusinessCard) -> Unit,
    private val onCall: (BusinessCard, String) -> Unit,
) : ListAdapter<BusinessCard, CardAdapter.Holder>(Diff) {

    inner class Holder(val binding: ItemCardBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemCardBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val card = getItem(position)
        val b = holder.binding
        val context = b.root.context

        b.tvName.text = card.name.ifBlank { card.company.ifBlank { context.getString(R.string.unnamed) } }
        val subtitle = listOf(card.jobTitle, card.company)
            .filter { it.isNotBlank() && it != b.tvName.text }
            .joinToString(" · ")
        b.tvSubtitle.text = subtitle
        b.tvSubtitle.isVisible = subtitle.isNotEmpty()

        val phone = card.phoneList.firstOrNull()
        b.tvPhone.text = phone ?: card.emailList.firstOrNull().orEmpty()
        b.tvPhone.isVisible = b.tvPhone.text.isNotEmpty()
        b.btnCall.isVisible = phone != null
        b.btnCall.setOnClickListener { phone?.let { onCall(card, it) } }

        val thumb = card.frontImagePath
        b.ivThumb.isVisible = thumb != null
        if (thumb != null) b.ivThumb.load(File(thumb)) { crossfade(true) }

        b.root.setOnClickListener { onClick(card) }
    }

    private object Diff : DiffUtil.ItemCallback<BusinessCard>() {
        override fun areItemsTheSame(a: BusinessCard, b: BusinessCard) = a.id == b.id
        override fun areContentsTheSame(a: BusinessCard, b: BusinessCard) = a == b
    }
}
