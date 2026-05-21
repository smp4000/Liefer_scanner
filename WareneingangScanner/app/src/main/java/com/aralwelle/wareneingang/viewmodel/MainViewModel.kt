package com.aralwelle.wareneingang.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aralwelle.wareneingang.data.KisteScanCount
import com.aralwelle.wareneingang.data.RetrofitClient
import com.aralwelle.wareneingang.data.SaveItem
import com.aralwelle.wareneingang.data.SaveRequest
import com.aralwelle.wareneingang.data.ScanItem
import kotlinx.coroutines.launch
import java.util.UUID

sealed class UiEvent {
    data class ScanSuccess(val articleName: String) : UiEvent()
    data class ScanUnknown(val ean: String) : UiEvent()
    data class Error(val message: String) : UiEvent()
    data class SaveSuccess(val sessionId: String) : UiEvent()
    data class EmailSent(val message: String) : UiEvent()
    data class KisteClosed(val kisteNr: Int, val count: Int) : UiEvent()
}

class MainViewModel : ViewModel() {

    private val _scanCount = MutableLiveData(0)
    val scanCount: LiveData<Int> = _scanCount

    private var currentKisteScanCount = 0

    /** Aktuelle (noch offene) Kiste */
    private val _items = MutableLiveData<MutableList<ScanItem>>(mutableListOf())
    val items: LiveData<MutableList<ScanItem>> = _items

    /** Abgeschlossene Kisten: kisteNr → Items */
    private val closedKisten = mutableMapOf<Int, List<ScanItem>>()
    private val closedKisteScanCounts = mutableMapOf<Int, Int>()
    private var nextKisteNr = 1

    /** Summary für die Chips: Liste von (kisteNr, anzahl) */
    private val _kistenSummary = MutableLiveData<List<Pair<Int, Int>>>(emptyList())
    val kistenSummary: LiveData<List<Pair<Int, Int>>> = _kistenSummary

    private val _loading = MutableLiveData(false)
    val loading: LiveData<Boolean> = _loading

    private val _event = MutableLiveData<UiEvent?>()
    val event: LiveData<UiEvent?> = _event

    val sessionId: String = UUID.randomUUID().toString()

    fun processScan(rawEan: String) {
        val ean = rawEan.filter { it.isDigit() }
        if (ean.length != 8 && ean.length != 13) return
        _scanCount.value = (_scanCount.value ?: 0) + 1
        currentKisteScanCount++

        viewModelScope.launch {
            _loading.value = true
            try {
                val response = RetrofitClient.api.lookup(ean = ean)
                val qty = (response.quantity ?: 1).coerceAtLeast(1)
                val list = _items.value ?: mutableListOf()
                val existing = list.find { it.ean == ean }
                if (existing != null) {
                    existing.menge += qty
                    _items.value = list
                    _event.value = UiEvent.ScanSuccess(existing.articleName ?: ean)
                } else if (response.found) {
                    list.add(ScanItem(ean = ean, articleName = response.articleName, menge = qty, found = true, quantity = qty))
                    _items.value = list
                    _event.value = UiEvent.ScanSuccess(response.articleName ?: ean)
                } else {
                    list.add(ScanItem(ean = ean, articleName = null, menge = qty, found = false, quantity = qty))
                    _items.value = list
                    _event.value = UiEvent.ScanUnknown(ean)
                }
            } catch (e: Exception) {
                val list = _items.value ?: mutableListOf()
                val existing = list.find { it.ean == ean }
                if (existing != null) existing.menge++ else list.add(ScanItem(ean = ean, articleName = null, menge = 1, found = false))
                _items.value = list
                _event.value = UiEvent.Error("Netzwerkfehler: ${e.message}")
            } finally {
                _loading.value = false
            }
        }
    }

    fun addManualItem(ean: String, articleName: String?, menge: Int) {
        val list = _items.value ?: mutableListOf()
        list.add(ScanItem(
            ean         = ean,
            articleName = articleName?.ifBlank { null },
            menge       = menge.coerceAtLeast(1),
            found       = false,
            quantity    = menge.coerceAtLeast(1)
        ))
        _items.value = list
    }

    fun currentKisteScanCount() = currentKisteScanCount

    /** Aktuelle Kiste abschließen – optional, Liste leert sich für nächste Kiste */
    fun closeCurrentKiste() {
        val current = _items.value?.toList()
        if (current.isNullOrEmpty()) return
        val nr = nextKisteNr++
        val scans = currentKisteScanCount
        current.forEach { it.kisteNr = nr }
        closedKisten[nr] = current
        closedKisteScanCounts[nr] = scans
        _kistenSummary.value = closedKisten.keys.map { k -> k to (closedKisteScanCounts[k] ?: closedKisten[k]!!.size) }
        _items.value = mutableListOf()
        currentKisteScanCount = 0
        _event.value = UiEvent.KisteClosed(nr, scans)
    }

    fun totalItemCount(): Int =
        closedKisten.values.sumOf { it.size } + (_items.value?.size ?: 0)

    fun incrementMenge(id: String) {
        _items.value?.find { it.id == id }?.let { it.menge++ }
        _items.value = _items.value
    }

    fun decrementMenge(id: String) {
        val item = _items.value?.find { it.id == id } ?: return
        if (item.menge > 1) { item.menge--; _items.value = _items.value }
    }

    fun removeItem(id: String) {
        _items.value?.removeAll { it.id == id }
        _items.value = _items.value
    }

    fun clearAll() {
        closedKisten.clear()
        closedKisteScanCounts.clear()
        nextKisteNr = 1
        _scanCount.value = 0
        currentKisteScanCount = 0
        _kistenSummary.value = emptyList()
        _items.value = mutableListOf()
    }

    fun save(lieferant: String, lieferdatum: String, rolliNr: String) {
        // Aktuelle offene Kiste automatisch mit einschließen
        val activeItems = _items.value?.toList() ?: emptyList()
        val allItems = mutableListOf<ScanItem>()

        if (closedKisten.isEmpty()) {
            // Keine Kisten genutzt → alles ohne Gruppierung
            allItems.addAll(activeItems)
        } else {
            allItems.addAll(closedKisten.values.flatten())
            // Letzte offene Kiste bekommt die nächste Nummer
            if (activeItems.isNotEmpty()) {
                val nr = nextKisteNr
                activeItems.forEach { it.kisteNr = nr }
                allItems.addAll(activeItems)
            }
        }

        if (allItems.isEmpty()) {
            _event.value = UiEvent.Error("Keine Artikel gescannt")
            return
        }

        // Scan-Zähler zusammenstellen
        val kisteCounts = closedKisteScanCounts.map { (nr, scans) -> KisteScanCount(nr, scans) }.toMutableList()
        if (closedKisten.isNotEmpty() && activeItems.isNotEmpty()) {
            kisteCounts.add(KisteScanCount(nextKisteNr, currentKisteScanCount))
        }
        val totalScans = _scanCount.value ?: 0

        viewModelScope.launch {
            _loading.value = true
            try {
                val request = SaveRequest(
                    sessionId        = sessionId,
                    lieferant        = lieferant,
                    lieferdatum      = lieferdatum,
                    rolliNr          = rolliNr,
                    scanCount        = totalScans,
                    kisteScanCounts  = kisteCounts,
                    items            = allItems.map { SaveItem(it.ean, it.articleName, it.menge, it.kisteNr) }
                )
                val response = RetrofitClient.api.save(request)
                if (response.success) {
                    _event.value = UiEvent.SaveSuccess(sessionId)
                    sendEmail(sessionId)
                } else {
                    _event.value = UiEvent.Error(response.error ?: "Unbekannter Fehler")
                }
            } catch (e: Exception) {
                _event.value = UiEvent.Error("Netzwerkfehler: ${e.message}")
            } finally {
                _loading.value = false
            }
        }
    }

    private fun sendEmail(sid: String) {
        viewModelScope.launch {
            try {
                val response = RetrofitClient.api.sendEmail(sessionId = sid)
                if (response.success) {
                    _event.value = UiEvent.EmailSent(response.message ?: "E-Mail gesendet")
                } else {
                    _event.value = UiEvent.Error("E-Mail Fehler: ${response.error}")
                }
            } catch (e: Exception) {
                _event.value = UiEvent.Error("E-Mail Fehler: ${e.message}")
            }
        }
    }

    fun consumeEvent() { _event.value = null }
}
