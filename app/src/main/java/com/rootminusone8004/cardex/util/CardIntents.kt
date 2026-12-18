package com.rootminusone8004.cardex.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.data.BusinessCard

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

    fun share(context: Context, card: BusinessCard) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, asText(card))
        }
        launch(context, Intent.createChooser(send, context.getString(R.string.share_chooser)))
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
