package com.prod.paybridge.agent

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.res.Resources.Theme
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.widget.Toast
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.internal.applyConnectionSpec
import okhttp3.internal.connection.ExchangeFinder

data class NotifEvent(val pkg: String, val title: String, val text: String, val whenMS: Long?)

data class  GcashDetails(
    val title: String?,
    val amount: String?,
    val sender: String?,
    val reference: String?
)

@SuppressLint("UnspecifiedRegisterReceiverFlag")
private fun Context.awaitNotificationBlocking(
    timeoutMs: Long = 15_000,
    packageAllowlist: Set<String>? = null,
    textMustContain: List<String> = emptyList()

):NotifEvent?{
    val latch = CountDownLatch(1)
    var result: NotifEvent? = null

    val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val pkg = intent?.getStringExtra("pkg").orEmpty()
            val title = intent?.getStringExtra("title").orEmpty()
            val text = intent?.getStringExtra("text").orEmpty()
            val whenMS = intent?.getLongExtra("whenMS", System.currentTimeMillis())

            val pkgOk = packageAllowlist?.contains(pkg) ?: true
            val textOk = if (textMustContain.isEmpty()) true
            else textMustContain.any { token -> text.contains(token, ignoreCase = true) || title.contains(token, ignoreCase = true) }

            if (pkgOk && textOk){
                result = NotifEvent(pkg,title,text,whenMS)
                latch.countDown()
            }

        }
    }
    registerReceiver(receiver, IntentFilter(ACTION_NOTIF_EVENT))
    try {
        val ok = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return if (ok) result else null
    }finally {
        try { unregisterReceiver(receiver)}catch (_: Exception){}
    }
}

private suspend fun awaitNotif(
    timeoutMs: Long,
    packageName: String,
    mustContain: List<String> = emptyList()
): NotifEvents {
    return withTimeout(timeoutMs){
        NotificationBus.events
            .filter { evt ->
                evt.pkg == packageName &&
                        (mustContain.isEmpty() || mustContain.any { t ->
                            evt.text.contains(t, true) || evt.title.contains(t, true)
                        })
            }
            .first()
    }
}


class AutomatorService: AccessibilityService() {

    companion object{
        @Volatile var instance: AutomatorService? = null
    }

    override fun onServiceConnected() { instance = this }
    override fun onInterrupt() {}
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    private fun openapp(pkg: String){
        val i = packageManager.getLaunchIntentForPackage(pkg) ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i)
        Thread.sleep(1500)
    }
    private fun findByText(text: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?:return null
        return root.findAccessibilityNodeInfosByText(text).firstOrNull()
    }

    private fun findbyId(id: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        return root.findAccessibilityNodeInfosByViewId(id).firstOrNull()
    }

    private fun click(n: AccessibilityNodeInfo?) {
        n?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        Thread.sleep(300)
    }

    private fun setText(n: AccessibilityNodeInfo?, value: String) {
        val b = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)
        }
        n?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT)
        Thread.sleep(200)
    }

//*onflicting overloads: private final fun toast(msg: String): Unit defined in com.prod.paybridge.agent.AutomatorService, private final fun toast(msg: String): Unit defined in com.prod.paybridge.agent.AutomatorService
    private fun toast(msg: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(
                applicationContext,
                msg,
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun gcashCashOut(account: String, amount: String){
        openapp("com.globe.gcash.android")

        click(findByText("Send Money"))
        setText(findbyId("com.globe.gcash.android:id/mobile_input"),account)
        click(findByText("Next"))
        setText(findbyId("com.globe.gcash.android:id/amount_input"),amount)
        click(findByText("Confirm"))
//        if(findByText("Succesfull")){
//            //toast
//        }

    }

    fun mayaCashOut(account: String, amount: String){
        openapp("com.paymaya")
        click(findByText("Send Money"))
        setText(findbyId("com.globe.gcash.android:id/mobile_input"),account)
        click(findByText("Next"))
        setText(findbyId("com.globe.gcash.android:id/amount_input"),amount)
        click(findByText("Confirm"))
//        if(findByText("Succesfull")){
//            //toast
//        }
    }

    suspend fun gcashCashIn(account: String, amount: String){
        openapp("com.globe.gcash.android")

        click(findByText("confirm"))

        val evt = awaitNotif(
            timeoutMs = 20_000,
            packageName = "com.globe.gcash.android",
            mustContain = listOf("received", "cash in", amount) // tune keywords
        )

        if (evt != null){

            val notificationTitle = evt.title
            val notificationText = evt.text
            val notificationTime = evt.whenMs
            val parsed = GcashParser.parse(evt.text, evt.title)
            toast("Push OK: ${parsed.amount ?: amount}")

            //send to backend

            val base = Prefs.getServerUrl(this)
            if (base.isNotBlank()){
                val j = JSONObject()
                    .put("deviceId", Prefs.getDeviceId(this))
                    .put("source", "GCASH")
                    .put("title", notificationTitle)
                    .put("text", notificationText)
                    .put("when", notificationTime)

                ApiClient.postJson(Endpoints.notifications(base), j) {ok, resp ->
                    android.os.Handler(Looper.getMainLooper()).post {
                        Toast.makeText(
                            applicationContext, // Works in Services
                            "GCash Cash-In: $notificationTitle",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }

        }else{
//            android.util.Log.w("GCashCashIn", "No matching notification found within timeout")
//            val verify = verifyGcashlatest()
//            toast("Scrape: ${verify["amount"] ?: "?"} / ${verify["ref"] ?: "no ref"}")
             val details = verifyGcashlatest()

        }
    }

    suspend fun mayaCashIn(account: String, amount: String){
        val evt = awaitNotif(
            timeoutMs = 20_000,
            packageName = "com.paymaya",
            mustContain = listOf("received", "cash in", amount) // tune keywords
        )

        if (evt != null){

            val notificationTitle = evt.title
            val notificationText = evt.text
            val notificationTime = evt.whenMs

            //send to backend

            val base = Prefs.getServerUrl(this)
            if (base.isNotBlank()){
                val j = JSONObject()
                    .put("deviceId", Prefs.getDeviceId(this))
                    .put("source", "MAYA")
                    .put("title", notificationTitle)
                    .put("text", notificationText)
                    .put("when", notificationTime)

                ApiClient.postJson(Endpoints.notifications(base), j) {ok, resp ->
                    android.os.Handler(Looper.getMainLooper()).post {
                        Toast.makeText(
                            applicationContext, // Works in Services
                            "GCash Cash-In: $notificationTitle",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }

        }else{
            android.util.Log.w("MayaCashIn", "No matching notification found within timeout")

        }
    }

    suspend fun verifyGcashlatest(): Map<String, String?>{
        openapp("com.globe.gcash.android")

        click(findByText("Transactions"))

        val row = rootInActiveWindow
        val titleNode = findbyId("com.globe.gcash.android:id/txn_title")
        val amountNode = findbyId("com.globe.gcash.android:id/txn_amount")
        val refNode = findbyId("com.globe.gcash.android:id/txn_ref")

        val amountText = amountNode?.text?.toString() ?: titleNode?.text?.toString() ?: ""
        val parsed = GcashParser.parse(amountText, titleNode?.text?.toString() ?: "")

        return mapOf(
            "title"  to (titleNode?.text?.toString() ?: "Unknown"),
            "amount" to (parsed.amount ?: amountText.ifEmpty { "N/A" }),
            "ref"    to (refNode?.text?.toString() ?: "N/A")
        )
    }

    private fun AccessibilityNodeInfo?.childById(resId: String): AccessibilityNodeInfo?{
        if ( this == null ) return null
        val list = this.findAccessibilityNodeInfosByViewId(resId)
        return list.firstOrNull()
    }

    private fun AccessibilityNodeInfo?.childByText(text: String): AccessibilityNodeInfo?{
        if ( this == null ) return null
        val list = this.findAccessibilityNodeInfosByViewId(text)
        return list.firstOrNull()
    }

    private fun AccessibilityNodeInfo?.allById(resId: String): List<AccessibilityNodeInfo> {
        if ( this == null ) return emptyList()
        return this.findAccessibilityNodeInfosByViewId(resId)
    }

    private fun String.startWithPlusTrimmed(): Boolean {
        val t = this.trim()
        return t.startsWith("+")
    }

    private fun waitForNode(timeoutMs: Long, finder: () -> AccessibilityNodeInfo?): AccessibilityNodeInfo?{
        val deadline = System.currentTimeMillis()+ timeoutMs
        var node: AccessibilityNodeInfo? = null
        while (System.currentTimeMillis() < deadline){
            node = finder()
            if (node != null) return node
            Thread.sleep(200)
        }
        return null
    }

    suspend fun openGcashTransactionsAndPicIncomingSendMoney(): GcashDetails? {
        openapp("com.globe.gcash.android")

        waitForNode(10_000) {
            rootInActiveWindow?.childByText("Transactions")
        }

        val ROW_CONTAINER_ID = "com.globe.gcash.android:id/txn_row"
        val TITLE_ID = "com.globe.gcash.android:id/tv_use_case"
        val AMOUNT_ID = "com.globe.gcash.android:id/tv_amount"
        val DATE = "com.globe.gcash.android:id/tv_transaction_date"
        val TIME = "com.globe.gcash.android:id/tv_time"

        val rows = rootInActiveWindow.allById(ROW_CONTAINER_ID)

        click(findByText("Transactions"))

        val useCase = rootInActiveWindow?.allById(TITLE_ID)?.firstOrNull()?.text?.toString()?.trim().orEmpty()
        val amount1 = rootInActiveWindow?.allById(AMOUNT_ID)?.firstOrNull()?.text?.toString()?.trim().orEmpty()
        val date = rootInActiveWindow?.allById(DATE)?.firstOrNull()?.text?.toString()?.trim().orEmpty()
        val time = rootInActiveWindow?.allById(TIME)?.firstOrNull()?.text?.toString()?.trim().orEmpty()

//        toast("useCase: $useCase, amount: $amount1, date: $date, time: $time")
        toast("useCase: $useCase send amount: $amount1 on $time, $date")
        if (useCase.isEmpty()) return null

        val base = Prefs.getServerUrl(this)
        if (base.isNotBlank()) {
            val j = org.json.JSONObject()
                .put("source", "GCASH_SCRAPE_DETAILS")
                .put("title", useCase)
                .put("amount", amount1)
                .put("sender", null)
                .put("reference", date+" "+ time)
                .put("deviceId", Prefs.getDeviceId(this))
                .put("ts", System.currentTimeMillis())
            ApiClient.postJson(Endpoints.notifications(base),j) {_, _ ->}
        }

        return GcashDetails(
            title = useCase,
            amount = amount1,
            sender = null,        // Not visible in row
            reference = null      // Not visible in row
        )
    }

    suspend fun readGcashSendMoneyDetails(): GcashDetails {
        val DETAIL_TITLE_ID = "com.globe.gcash.android:id/detail_title"
        val DETAIL_AMOUNT_ID = "com.globe.gcash.android:id/detail_amount"
        val DETAIL_SENDER_ID = "com.globe.gcash.android:id/detail_sender"
        val DETAIL_REF_ID = "com.globe.gcash.android:id/detail_reference"

        waitForNode(6_000){
            rootInActiveWindow.childById(DETAIL_AMOUNT_ID)
                ?: rootInActiveWindow?.childById(DETAIL_TITLE_ID)
        }

        val  root = rootInActiveWindow
        val title = root.childById(DETAIL_TITLE_ID)?.text?.toString()
            ?: root.childById("Send Money")?.text?.toString()
        val amount = root.childById(DETAIL_AMOUNT_ID)?.text?.toString()
        val sender = root.childById(DETAIL_SENDER_ID)?.text?.toString()
        val refRaw = root.childById(DETAIL_REF_ID)?.text?.toString()
            ?: root.childByText("Reference")?.parent?.let { it.getChild(1)?.text?.toString() }

        return  GcashDetails(title, amount, sender, refRaw)
    }

    suspend fun verifyIncomingSendMoneyAndExtract(): GcashDetails? {
        val picked = openGcashTransactionsAndPicIncomingSendMoney()

        if (picked == null) {
            toast("No incoming 'Send Money' found")
            return null
        }
        val details = readGcashSendMoneyDetails()

        toast("Incoming: ${details.amount ?: "?"} from ${details.sender ?: "unknown"}")

        val base = Prefs.getServerUrl(this)
        if (base.isNotBlank()) {
            val j = org.json.JSONObject()
                .put("source", "GCASH_SCRAPE_DETAILS")
                .put("title", details.title)
                .put("amount", details.amount)
                .put("sender", details.sender)
                .put("reference", details.reference)
                .put("deviceId", Prefs.getDeviceId(this))
                .put("ts", System.currentTimeMillis())
            ApiClient.postJson(Endpoints.notifications(base),j) {_, _ ->}
        }
        return details
    }


}