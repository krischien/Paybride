package com.prod.paybridge.agent

import org.json.JSONObject

data class Job(
    val id:String,
    val provider: String, //"GCASH" | "MAYA"
    val action: String,
    val account: String,
    val amount: String

){
    companion object{
        fun fromJson(s: String):Job?{
            if (s.isNullOrBlank()) return null
            val j = JSONObject(s)
            return Job(
                id = j.optString("jobId"),
                provider = j.optString("provider"),
                action = j.optString("action"),
                account = j.optString("payload_account"),
                amount = j.optString("payload_amount")
            )
        }
    }
}

object Endpoints{
    fun nextJob(base: String, deviceid: String) =
        "${base.trimEnd('/')}/api/jobs/next?deviceId=$deviceid"

    fun report(base: String, jobid: String) =
        "${base.trimEnd('/')}/api/jobs/$jobid/events"

    fun notifications(base: String) =
        "${base.trimEnd('/')}/api/notifications"
}