package com.rootminusone8004.cardex.ui

import androidx.core.view.isVisible
import coil.load
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.databinding.LayoutCardImagesBinding
import java.io.File

/** Shows a card's front image, with a Front/Back toggle when the back side was scanned too. */
fun LayoutCardImagesBinding.bind(front: String?, back: String?) {
    root.isVisible = front != null || back != null
    toggleSide.isVisible = front != null && back != null

    fun show(showBack: Boolean) {
        val path = if (showBack) back else front ?: back
        ivCard.contentDescription = ivCard.context.getString(if (showBack) R.string.side_back else R.string.side_front)
        if (path != null) ivCard.load(File(path)) { crossfade(true) }
    }

    toggleSide.clearOnButtonCheckedListeners()
    toggleSide.addOnButtonCheckedListener { _, checkedId, isChecked ->
        if (isChecked) show(showBack = checkedId == btnBack.id)
    }
    show(showBack = toggleSide.checkedButtonId == btnBack.id && back != null)
}
