package com.prod.paybridge.agent

object GcashParser{
    private val amountRx = Regex("""PHP\s*([\d,]+(?:\.\d{2})?)""", RegexOption.IGNORE_CASE)
    private val refRx = Regex("""Ref(?:\.|erence)?\s*(?:No\.|#|Number)[:\s]*([A-Z0-9\-]+)""", RegexOption.IGNORE_CASE)

    data class Parsed (val amount: String?, val ref:String?)

    fun parse(text:String, title:String = ""): Parsed{
        val amt = amountRx.find(text)?.groupValues?.getOrNull(1)
            ?: amountRx.find(title)?.groupValues?.getOrNull(1)

        val ref = refRx.find(text)?.groupValues?.getOrNull(1)
            ?: amountRx.find(title)?.groupValues?.getOrNull(1)

        return  Parsed(amt,ref)
    }
}
