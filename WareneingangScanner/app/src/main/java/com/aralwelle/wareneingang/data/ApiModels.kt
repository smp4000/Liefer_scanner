package com.aralwelle.wareneingang.data

import com.google.gson.annotations.SerializedName

data class LookupResponse(
    @SerializedName("found")        val found: Boolean,
    @SerializedName("ean")          val ean: String,
    @SerializedName("article_name") val articleName: String?,
    @SerializedName("quantity")     val quantity: Int?   // nullable → sicherer Fallback im ViewModel
)

data class SaveRequest(
    @SerializedName("session_id")         val sessionId: String,
    @SerializedName("lieferant")          val lieferant: String,
    @SerializedName("lieferdatum")        val lieferdatum: String,
    @SerializedName("rolli_nr")           val rolliNr: String,
    @SerializedName("scan_count")         val scanCount: Int = 0,
    @SerializedName("kiste_scan_counts")  val kisteScanCounts: List<KisteScanCount> = emptyList(),
    @SerializedName("items")              val items: List<SaveItem>
)

data class KisteScanCount(
    @SerializedName("kiste_nr") val kisteNr: Int,
    @SerializedName("scans")    val scans: Int
)

data class SaveItem(
    @SerializedName("ean")          val ean: String,
    @SerializedName("article_name") val articleName: String?,
    @SerializedName("menge")        val menge: Int,
    @SerializedName("kiste_nr")     val kisteNr: Int = 0
)

data class SaveResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("error")   val error: String?
)

data class HistoryResponse(
    @SerializedName("success")  val success: Boolean,
    @SerializedName("sessions") val sessions: List<HistorySession>?,
    @SerializedName("error")    val error: String?
)

data class EmailResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("message") val message: String?,
    @SerializedName("error")   val error: String?
)

data class HistorySession(
    @SerializedName("session_id")  val sessionId: String,
    @SerializedName("lieferant")   val lieferant: String?,
    @SerializedName("lieferdatum") val lieferdatum: String?,
    @SerializedName("positions")   val positions: Int,
    @SerializedName("created_at")  val createdAt: String?
)
