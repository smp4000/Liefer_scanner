package com.aralwelle.wareneingang.data

import java.util.UUID

data class ScanItem(
    val id: String = UUID.randomUUID().toString(),
    val ean: String,
    var articleName: String?,
    var menge: Int,
    val found: Boolean,
    val quantity: Int = 1,
    var kisteNr: Int = 0      // 0 = keine Kisten-Gruppierung, 1/2/3… = Kiste N
)
