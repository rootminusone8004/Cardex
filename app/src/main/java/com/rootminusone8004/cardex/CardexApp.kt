package com.rootminusone8004.cardex

import android.app.Application
import com.rootminusone8004.cardex.data.CardDatabase
import com.rootminusone8004.cardex.data.CardRepository
import com.rootminusone8004.cardex.scan.CardTextRecognizer
import com.rootminusone8004.cardex.sync.CardSync

class CardexApp : Application() {
    val database by lazy { CardDatabase.create(this) }
    val repository by lazy { CardRepository(this, database.cardDao()) { CardSync.scheduleAuto(this) } }
    val recognizer by lazy { CardTextRecognizer(this) }
}
