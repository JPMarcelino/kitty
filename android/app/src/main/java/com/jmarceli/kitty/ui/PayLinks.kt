package com.jmarceli.kitty.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.jmarceli.kitty.data.Money
import com.jmarceli.kitty.data.PayMethod

/** Opens the payer's app of choice with as much filled in as that app allows. */
object PayLinks {
    private const val MBWAY_PACKAGE = "pt.sibs.android.mbway"

    fun copy(ctx: Context, label: String, text: String) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    }

    /** What the button says, or null when the method is copy-only. */
    fun actionLabel(m: PayMethod): String? = when (m.type) {
        "mbway" -> "Open MB WAY"
        "paypal" -> "Pay with PayPal"
        "revolut" -> "Open Revolut"
        else -> null
    }

    /** Returns a short hint about what was copied, for a snackbar. */
    fun open(ctx: Context, m: PayMethod, cents: Long, currency: String, reference: String): String? {
        val amount = Money.plain(cents)
        fun launch(i: Intent) = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        return when (m.type) {
            "paypal" -> {
                val user = m.value.trim().removePrefix("https://").removePrefix("paypal.me/").removePrefix("www.paypal.me/").trim('/')
                launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://paypal.me/$user/$amount$currency"))); null
            }
            "revolut" -> {
                copy(ctx, "Amount", amount)
                val user = m.value.trim().removePrefix("@").removePrefix("https://").removePrefix("revolut.me/").trim('/')
                launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://revolut.me/$user")))
                "Amount $amount copied"
            }
            "mbway" -> {
                copy(ctx, "Phone", m.value.filter { it.isDigit() || it == '+' })
                val i = ctx.packageManager.getLaunchIntentForPackage(MBWAY_PACKAGE)
                if (i != null) launch(i)
                else launch(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$MBWAY_PACKAGE")))
                "Number copied. Send ${Money.format(cents, currency)} in MB WAY"
            }
            "iban" -> { copy(ctx, "IBAN", m.value.replace(" ", "")); "IBAN copied. Reference: $reference" }
            else -> { copy(ctx, m.title, m.value); "${m.title} details copied" }
        }
    }
}
