package com.riyo.app.data.repository

/**
 * "Is this sender a saved contact?" Optional: returns null when the user hasn't turned the contacts
 * setting on (or hasn't granted the permission), and then nothing about contacts affects ranking.
 * Only a yes/no is used; no contact data is stored by Riyo.
 */
fun interface ContactLookup {
    fun isContact(displayName: String): Boolean?
}
