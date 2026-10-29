package com.riyo.app.domain.mio

import com.riyo.app.domain.Msg
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Phase 2C: an unknown non-chat app is NOT money evidence by default (owner Q10 A). Known money and merchant apps keep counting. */
class UnknownAppPolicyTest {
    private val money = setOf(EventType.DEBIT, EventType.CREDIT, EventType.REFUND, EventType.UPI_REQUEST, EventType.BILL_DUE, EventType.CARD_DUE,
        EventType.EMI_DUE, EventType.AUTOPAY, EventType.PAYMENT_FAILED, EventType.STATEMENT)
    private fun cls(n: RiyoNotification) = MoneySources.classify(SourceEvidence(n.packageName, n.title, n.sender, n.isGroupConversation, null, n.text))
    private fun post(pkg: String, app: String, title: String, text: String) = Msg.run(Msg.app(pkg, app, title, text))

    @Test fun aGameASocialAppAndAnUnknownShopPostingACreditAreNotMoneyEvidence() {
        listOf(Triple("com.example.coolgame", "Cool Game", "Cool Game"), Triple("com.example.chatty", "Chatty", "Chatty"), Triple("com.example.shopzy", "Shopzy", "Shopzy"))
            .forEach { (pkg, app, title) ->
                listOf("Rs 500 credited", "Payment received", "Rs 500 credited to your wallet. Transaction successful").forEach { text ->
                    val n = post(pkg, app, title, text)
                    assertEquals("$app: $text", MoneySourceClass.AMBIGUOUS, cls(n))
                    assertFalse("$app: $text", n.event?.type in money)
                    assertEquals("$app: $text", true, MioEvidenceGate.resolveRows(listOf(n)).events.isEmpty())
                }
            }
    }

    @Test fun knownSocialOrWorkAppsNeverCount() {
        listOf("com.linkedin.android", "com.reddit.frontpage", "com.google.android.apps.docs").forEach { pkg ->
            val n = post(pkg, "App", "App", "Rs 500 credited to your account. Transaction successful")
            assertEquals(pkg, MoneySourceClass.AMBIGUOUS, cls(n)); assertFalse(pkg, n.event?.type in money)
        }
    }

    @Test fun knownMoneyAndMerchantAppsStillCount() {
        assertEquals(MoneySourceClass.BILL_PAYMENT, cls(post("in.swiggy.android", "Swiggy", "Payment successful", "Rs 450 paid for your order via UPI")))
        assertEquals(MoneySourceClass.FINANCIAL_SYSTEM, cls(post("com.phonepe.app", "PhonePe", "PhonePe", "Rs 1,200 received from Vikram S via UPI.")))
        assertEquals(MoneySourceClass.BANK_CARD, cls(post("com.snapwork.hdfc", "HDFC Bank", "HDFC Bank", "Rs 2,500 spent on your card XX1234 at Swiggy")))
        assertEquals(MoneySourceClass.BANK_CARD, cls(post("com.synthetic.bank", "Synthetic Bank", "Synthetic Bank", "Rs 2,500 debited from your account")))
        assertEquals(MoneySourceClass.FINANCIAL_SYSTEM, cls(post("com.zerodha.kite3", "Kite", "Kite", "Rs 5,000 credited to your account")))
    }

    @Test fun anUnknownAppWhosePackageNamesABankOrAPaymentAppCountsByItsOwnIdentity() {
        // App identity (the package id), not message words: "com.synthetic.bank" is a bank app even when its title is just "Debited".
        assertEquals(MoneySourceClass.BANK_CARD, cls(post("com.synthetic.bank", "Bank", "Debited", "Rs.4,500.00 debited from A/c XX12 for UPI payment.")))
        assertEquals(MoneySourceClass.FINANCIAL_SYSTEM, cls(post("com.example.walletpay", "Wallet", "Wallet", "Rs 500 credited")))
        assertEquals(MoneySourceClass.AMBIGUOUS, cls(post("com.example.coolgame", "Cool Game", "Debited", "Rs 500 credited")))
    }

    @Test fun pinnedPackageIdentityMatchesWholePackageSegmentsNotSubstrings() {
        // A package that merely CONTAINS a money word inside a longer game or media word is not a money app (Phase 2C note 3).
        listOf("com.example.payday", "com.studio.creditsroll", "com.example.playpayroll", "com.example.capitalquiz", "com.example.upirace").forEach { pkg ->
            val n = post(pkg, "Cool Game", "Cool Game", "Rs 500 credited")
            assertEquals(pkg, MoneySourceClass.AMBIGUOUS, cls(n)); assertFalse(pkg, n.event?.type in money)
        }
        // Whole segments, or a long money word at the start or end of a segment, count.
        assertEquals(MoneySourceClass.FINANCIAL_SYSTEM, cls(post("com.example.pay", "Pay", "Pay", "Rs 500 credited")))
        assertEquals(MoneySourceClass.FINANCIAL_SYSTEM, cls(post("com.example.upi", "U", "U", "Rs 500 credited")))
        assertEquals(MoneySourceClass.FINANCIAL_SYSTEM, cls(post("com.example.walletpay", "Wallet", "Wallet", "Rs 500 credited")))
        assertEquals(MoneySourceClass.BANK_CARD, cls(post("com.example.mybank", "B", "B", "Rs 500 credited")))
        assertEquals(MoneySourceClass.BANK_CARD, cls(post("com.synthetic.bank", "Bank", "Debited", "Rs.4,500.00 debited from A/c XX12 for UPI payment.")))
    }

    @Test fun anUnknownAppWithACompanyStyleTitleAndStrongWordingCounts() {
        val n = post("com.example.utility", "Acme", "Acme Utilities Ltd", "Your bill of Rs 800 is due on 5 Nov")
        assertEquals(MoneySourceClass.BILL_PAYMENT, cls(n)); assertEquals(EventType.BILL_DUE, n.event?.type)
        val bank = post("com.example.lender", "Lender", "Sunrise Finance", "Your EMI of Rs 2,000 is due on 5 Nov")
        assertEquals(MoneySourceClass.BILL_PAYMENT, cls(bank))
    }
}
