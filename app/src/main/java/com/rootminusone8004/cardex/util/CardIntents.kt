package com.rootminusone8004.cardex.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.core.content.FileProvider
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.data.BusinessCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Hands card details to other apps: dialer, mail, browser, maps, contacts and share sheet. */
object CardIntents {

    fun dial(context: Context, phone: String) =
        launch(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' })))

    fun email(context: Context, address: String) =
        launch(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$address")))

    fun openWebsite(context: Context, site: String) {
        val url = if (site.startsWith("http://") || site.startsWith("https://")) site else "https://$site"
        launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    fun openMap(context: Context, address: String) =
        launch(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(address))))

    fun addToContacts(context: Context, card: BusinessCard) {
        val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            putExtra(ContactsContract.Intents.Insert.NAME, card.name)
            putExtra(ContactsContract.Intents.Insert.JOB_TITLE, card.jobTitle)
            putExtra(ContactsContract.Intents.Insert.COMPANY, card.company)
            putExtra(ContactsContract.Intents.Insert.POSTAL, card.address)
            val phoneKeys = listOf(
                ContactsContract.Intents.Insert.PHONE,
                ContactsContract.Intents.Insert.SECONDARY_PHONE,
                ContactsContract.Intents.Insert.TERTIARY_PHONE,
            )
            card.phoneList.zip(phoneKeys).forEach { (value, key) -> putExtra(key, value) }
            val emailKeys = listOf(
                ContactsContract.Intents.Insert.EMAIL,
                ContactsContract.Intents.Insert.SECONDARY_EMAIL,
                ContactsContract.Intents.Insert.TERTIARY_EMAIL,
            )
            card.emailList.zip(emailKeys).forEach { (value, key) -> putExtra(key, value) }
            val notes = (card.websiteList + card.notes).filter { it.isNotBlank() }.joinToString("\n")
            if (notes.isNotBlank()) putExtra(ContactsContract.Intents.Insert.NOTES, notes)
        }
        launch(context, intent)
    }

    /**
     * Opens the share sheet with the card's photos and its details as text, for messaging and
     * social apps, mail and the like. A card without photos is shared as text.
     */
    suspend fun share(context: Context, card: BusinessCard) =
        send(context, card, sharedPhotos(context, card, front = true, back = true), asText(card))

    /** Opens the share sheet with just one side's photo: no other photo, no text. */
    suspend fun shareSide(context: Context, card: BusinessCard, back: Boolean) {
        val photos = sharedPhotos(context, card, front = !back, back = back)
        if (photos.isNotEmpty()) send(context, card, photos, text = "")
    }

    private fun send(context: Context, card: BusinessCard, photos: List<Uri>, text: String) {
        val send = when (photos.size) {
            0 -> Intent(Intent.ACTION_SEND).setType("text/plain")
            1 -> Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, photos[0])
            else -> Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(photos))
        }.apply {
            if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_TITLE, card.name.ifBlank { context.getString(R.string.share_chooser) })
            if (photos.isNotEmpty()) {
                // Lets the receiving app read the photos, and the share sheet preview them.
                clipData = ClipData.newRawUri(null, photos[0]).apply { photos.drop(1).forEach { addItem(ClipData.Item(it)) } }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        launch(context, Intent.createChooser(send, context.getString(R.string.share_chooser)))
    }

    /** Copies of the chosen sides' photos, named after the card, that other apps may read. */
    private suspend fun sharedPhotos(
        context: Context, card: BusinessCard, front: Boolean, back: Boolean,
    ): List<Uri> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shared")
        dir.deleteRecursively() // only the latest share is kept
        dir.mkdirs()
        val base = card.name.ifBlank { card.company }.ifBlank { "card" }
            .replace(Regex("""[\\/:*?"<>|\s]+"""), " ").trim().take(60).ifBlank { "card" }
        listOfNotNull(
            (card.frontImagePath to R.string.side_front).takeIf { front },
            (card.backImagePath to R.string.side_back).takeIf { back },
        ).mapNotNull { (path, side) ->
                val source = path?.let(::File)?.takeIf { it.isFile } ?: return@mapNotNull null
                val copy = File(dir, "$base - ${context.getString(side)}.jpg")
                source.copyTo(copy, overwrite = true)
                FileProvider.getUriForFile(context, "${context.packageName}.share", copy)
            }
    }

    fun asText(card: BusinessCard): String = buildList {
        add(card.name)
        add(listOf(card.jobTitle, card.company).filter { it.isNotBlank() }.joinToString(", "))
        addAll(card.phoneList)
        addAll(card.emailList)
        addAll(card.websiteList)
        add(card.address)
    }.filter { it.isNotBlank() }.joinToString("\n")

    private fun launch(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, R.string.no_app, Toast.LENGTH_SHORT).show()
        }
    }
}
