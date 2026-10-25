package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RiyoNotification

/*
 * DIO V2: the chat apps that get their own view in the Dio Centre (WhatsApp, WhatsApp Business, Telegram, Instagram, Messenger,
 * Signal). Pure: a fixed list by package name and a read-model. The view says what RIYO does (its own priority, quiet and
 * keep-out rules) and nothing about the app's own mute: Android gives a listener no per-chat mute (Audit 5.2), so a muted chat
 * posts nothing and Riyo cannot know. Where a chat cannot be told apart, or Hide names is on, the view falls back to the whole
 * app instead of faking per-chat precision.
 */
object CommunicationApps {
    /** package -> the name Riyo shows when it has not seen a notification from the app (its label wins otherwise). */
    val PACKAGES: Map<String, String> = linkedMapOf(
        "com.whatsapp" to "WhatsApp",
        "com.whatsapp.w4b" to "WhatsApp Business",
        "org.telegram.messenger" to "Telegram",
        "org.telegram.messenger.web" to "Telegram",
        "com.instagram.android" to "Instagram",
        "com.facebook.orca" to "Messenger",
        "org.thoughtcrime.securesms" to "Signal",
    )

    fun isCommunication(pkg: String): Boolean = pkg in PACKAGES
}

/** One person or group Riyo has seen in a chat app, with its state and the user's Riyo rule for it. */
data class CommPerson(val name: String, val needsAwareness: Boolean, val rule: AppAttention)

/** The communication view of one app. [people] is empty when chats cannot be told apart (then [appLevelOnly] is true). */
data class CommunicationView(
    val pkg: String,
    val appName: String,
    val appRule: AppAttention,
    val appLevelOnly: Boolean,
    val hiddenNames: Boolean,
    val needs: List<CommPerson>,
    val quiet: List<CommPerson>,
    /** True when Riyo keeps notifications from this app. With [appLevelOnly] it tells "chats cannot be told apart" from "nothing seen yet". */
    val sawNotifications: Boolean = false,
)

object CommunicationModel {
    /**
     * [notes] are the app's notifications Riyo keeps (any order); [unseenNeeding] says whether one is unseen and needs awareness;
     * [rules] are the app's rule state. With [hideNames] no person or group is named: the view is app-level.
     */
    fun of(
        pkg: String, appName: String, appRule: AppAttention, personalRules: List<Rule>, notes: List<RiyoNotification>,
        hideNames: Boolean, unseenNeeding: (RiyoNotification) -> Boolean,
    ): CommunicationView {
        if (hideNames) return CommunicationView(pkg, appName, appRule, appLevelOnly = true, hiddenNames = true, needs = emptyList(), quiet = emptyList(), sawNotifications = notes.isNotEmpty())
        val ruleByName = personalRules.associateBy { (it.sender ?: it.label).trim().lowercase() }
        val seen = LinkedHashMap<String, Boolean>()
        notes.forEach { n ->
            val who = PrivacyPresentationPolicy.identity(n, hide = false)
            if (who != n.appName && who.isNotBlank()) seen[who] = (seen[who] ?: false) || unseenNeeding(n)
        }
        fun ruleFor(name: String) = AppAttention.of(ruleByName[name.trim().lowercase()]?.action)
        val persons = seen.map { (name, needs) -> CommPerson(name, needs, ruleFor(name)) }
        // People with a Riyo rule but no recent notification still belong in "Quiet" (so the rule can be seen and removed).
        val ruled = personalRules.map { (it.sender ?: it.label).trim() }.filter { it.isNotBlank() && seen.keys.none { k -> k.equals(it, true) } }
            .map { CommPerson(it, false, ruleFor(it)) }
        val all = persons + ruled
        val needs = all.filter { it.needsAwareness && it.rule != AppAttention.QUIET && it.rule != AppAttention.IGNORE }
        val quiet = all.filter { it.rule == AppAttention.QUIET || it.rule == AppAttention.IGNORE }
        return CommunicationView(pkg, appName, appRule, appLevelOnly = all.isEmpty(), hiddenNames = false, needs = needs, quiet = quiet, sawNotifications = notes.isNotEmpty())
    }
}
