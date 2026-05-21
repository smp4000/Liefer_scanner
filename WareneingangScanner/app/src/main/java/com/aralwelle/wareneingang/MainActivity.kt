package com.aralwelle.wareneingang

import android.app.DatePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.aralwelle.wareneingang.databinding.ActivityMainBinding
import com.aralwelle.wareneingang.databinding.DialogUnknownEanBinding
import com.aralwelle.wareneingang.ui.ScanAdapter
import com.aralwelle.wareneingang.viewmodel.MainViewModel
import com.aralwelle.wareneingang.viewmodel.UiEvent
import com.google.android.material.chip.Chip
import com.google.android.material.snackbar.Snackbar
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private val vm: MainViewModel by viewModels()
    private lateinit var adapter: ScanAdapter

    private val selectedDate = Calendar.getInstance()
    private val dateFmt = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)
    private val isoFmt  = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY)

    private val scanHandler = Handler(Looper.getMainLooper())
    private val scanRunnable = Runnable { flushScanBuffer() }
    private var scanBlocked = false

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (scanBlocked) return
            val ean = intent.getStringExtra("SCAN_BARCODE_VALUE")
                ?: intent.getStringExtra("scannerdata")
                ?: intent.getStringExtra("data")
                ?: return
            vm.processScan(ean)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)

        adapter = ScanAdapter(
            onIncrement = { id -> vm.incrementMenge(id); refocus() },
            onDecrement = { id -> vm.decrementMenge(id); refocus() },
            onRemove    = { id -> vm.removeItem(id); refocus() }
        )
        b.recyclerView.adapter = adapter

        b.btnDate.text = dateFmt.format(selectedDate.time)
        b.btnDate.setOnClickListener {
            DatePickerDialog(this, { _, y, m, d ->
                selectedDate.set(y, m, d)
                b.btnDate.text = dateFmt.format(selectedDate.time)
            }, selectedDate.get(Calendar.YEAR),
               selectedDate.get(Calendar.MONTH),
               selectedDate.get(Calendar.DAY_OF_MONTH)).show()
        }

        b.btnSend.setOnClickListener { trySave() }

        b.btnNew.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Neu starten?")
                .setMessage("Alle gescannten Artikel werden gelöscht.")
                .setPositiveButton("Löschen") { _, _ ->
                    vm.clearAll()
                    b.etLieferant.setText("")
                    selectedDate.time = Calendar.getInstance().time
                    b.btnDate.text = dateFmt.format(selectedDate.time)
                    refocus()
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        }

        b.btnKisteAbschliessen.setOnClickListener {
            val scans = vm.currentKisteScanCount()
            if (scans == 0) {
                showSnackbar("Aktuelle Kiste ist leer", SnackbarType.WARNING)
                return@setOnClickListener
            }
            AlertDialog.Builder(this)
                .setTitle("Kiste abschließen?")
                .setMessage("$scans Artikel in diese Kiste einschließen und neue Kiste beginnen?")
                .setPositiveButton("Abschließen") { _, _ ->
                    vm.closeCurrentKiste()
                    refocus()
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        }

        b.etScan.setOnEditorActionListener { _, actionId, event ->
            val isDone  = actionId == EditorInfo.IME_ACTION_DONE
            val isEnter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (isDone || isEnter) { flushScanBuffer(); true } else false
        }

        b.etScan.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (scanBlocked) {
                    b.etScan.removeTextChangedListener(this)
                    b.etScan.setText("")
                    b.etScan.addTextChangedListener(this)
                    return
                }
                val text = s?.toString() ?: return
                if (text.isEmpty()) return
                scanHandler.removeCallbacks(scanRunnable)
                val digits = text.filter { it.isDigit() }
                scanHandler.postDelayed(scanRunnable, if (digits.length >= 8) 300L else 1000L)
            }
        })

        observeViewModel()
        registerScanReceiver()
        refocus()
    }

    private fun flushScanBuffer() {
        if (scanBlocked) { b.etScan.setText(""); return }
        val text = b.etScan.text?.toString()?.trim() ?: return
        if (text.isNotEmpty()) vm.processScan(text)
        b.etScan.setText("")
        refocus()
    }

    private fun blockScanner() {
        scanBlocked = true
        scanHandler.removeCallbacks(scanRunnable)
        b.etScan.setText("")
        b.etScan.isEnabled = false
        b.etScan.alpha = 0.4f
    }

    private fun unblockScanner() {
        scanBlocked = false
        b.etScan.isEnabled = true
        b.etScan.alpha = 1f
        refocus()
    }

    private fun observeViewModel() {
        vm.items.observe(this) { list ->
            adapter.submitList(list.toList())
            b.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }

        vm.scanCount.observe(this) { count ->
            b.tvItemCount.text = count.toString()
        }

        vm.kistenSummary.observe(this) { summary ->
            updateKistenChips(summary)
        }

        vm.loading.observe(this) { loading ->
            b.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        }

        vm.event.observe(this) { event ->
            event ?: return@observe
            when (event) {
                is UiEvent.ScanSuccess -> {
                    showSnackbar(event.articleName, SnackbarType.SUCCESS)
                    vm.consumeEvent()
                }
                is UiEvent.ScanUnknown -> {
                    ScanBeeper.beepUnknown()
                    vm.consumeEvent()
                    showUnknownEanDialog(event.ean)
                }
                is UiEvent.Error -> {
                    ScanBeeper.beepUnknown()
                    showSnackbar(event.message, SnackbarType.ERROR)
                    vm.consumeEvent()
                }
                is UiEvent.SaveSuccess -> {
                    showSnackbar("Gespeichert – E-Mail wird gesendet …", SnackbarType.WARNING)
                    vm.consumeEvent()
                }
                is UiEvent.EmailSent -> {
                    showSnackbar("✓ ${event.message}", SnackbarType.SUCCESS)
                    vm.consumeEvent()
                }
                is UiEvent.KisteClosed -> {
                    showSnackbar("📦 Kiste ${event.kisteNr} abgeschlossen · ${event.count} Artikel", SnackbarType.SUCCESS)
                    vm.consumeEvent()
                }
            }
        }
    }

    private fun updateKistenChips(summary: List<Pair<Int, Int>>) {
        b.chipGroupKisten.removeAllViews()
        if (summary.isEmpty()) {
            b.scrollKisten.visibility = View.GONE
            b.tvCurrentKiste.visibility = View.GONE
            return
        }
        b.scrollKisten.visibility = View.VISIBLE
        summary.forEach { (nr, count) ->
            val chip = Chip(this).apply {
                text = "📦 Kiste $nr · $count Scans"
                isCheckable = false
                setChipBackgroundColorResource(R.color.colorPrimary)
                setTextColor(ContextCompat.getColor(context, android.R.color.white))
            }
            b.chipGroupKisten.addView(chip)
        }
        val nextNr = summary.size + 1
        b.tvCurrentKiste.visibility = View.VISIBLE
        b.tvCurrentKiste.text = "▶ Kiste $nextNr (aktuell)"
    }

    private fun showUnknownEanDialog(ean: String) {
        blockScanner()
        val db = DialogUnknownEanBinding.inflate(LayoutInflater.from(this))
        db.tvEan.text = ean

        val dialog = AlertDialog.Builder(this)
            .setTitle("Unbekannter Artikel")
            .setView(db.root)
            .setCancelable(false)
            .setPositiveButton("Hinzufügen") { _, _ ->
                val name  = db.etArtikelName.text?.toString()?.trim()
                val menge = db.etAnzahl.text?.toString()?.trim()?.toIntOrNull() ?: 1
                vm.addManualItem(ean, name, menge)
                showSnackbar("Hinzugefügt: ${name?.ifBlank { ean } ?: ean}  ×$menge", SnackbarType.WARNING)
                unblockScanner()
            }
            .setNegativeButton("Überspringen") { _, _ -> unblockScanner() }
            .create()

        addScanBurstFilter(db.etArtikelName)
        addScanBurstFilter(db.etAnzahl)
        dialog.show()

        db.etAnzahl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); true
            } else false
        }
    }

    private fun trySave() {
        val lieferant = b.etLieferant.text?.toString()?.trim() ?: ""
        if (lieferant.isEmpty()) {
            b.etLieferant.error = "Lieferant ist erforderlich"
            b.etLieferant.requestFocus()
            return
        }
        val lieferdatum = isoFmt.format(selectedDate.time)
        vm.save(lieferant, lieferdatum, "")
    }

    private fun refocus() {
        b.etScan.post { b.etScan.requestFocus() }
    }

    private fun showKeyboard(view: android.view.View) {
        view.post {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun addScanBurstFilter(et: android.widget.EditText) {
        var burstStart = 0L
        var burstCount = 0
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val now = System.currentTimeMillis()
                if (count > 0) {
                    if (burstCount == 0) burstStart = now
                    burstCount += count
                    if (burstCount >= 4 && now - burstStart < 300) {
                        et.post {
                            et.removeTextChangedListener(this)
                            et.setText("")
                            et.addTextChangedListener(this)
                            burstCount = 0
                        }
                    }
                } else { burstCount = 0 }
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private enum class SnackbarType { SUCCESS, WARNING, ERROR }

    private fun showSnackbar(msg: String, type: SnackbarType) {
        val snack = Snackbar.make(b.root, msg, Snackbar.LENGTH_SHORT)
        val color = when (type) {
            SnackbarType.SUCCESS -> ContextCompat.getColor(this, R.color.snack_success)
            SnackbarType.WARNING -> ContextCompat.getColor(this, R.color.snack_warning)
            SnackbarType.ERROR   -> ContextCompat.getColor(this, R.color.snack_error)
        }
        snack.view.setBackgroundColor(color)
        snack.show()
    }

    private fun registerScanReceiver() {
        val filter = IntentFilter().apply {
            addAction("com.netum.scanner.ACTION_SCAN")
            addAction("android.intent.action.SCAN")
        }
        ContextCompat.registerReceiver(this, scanReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(scanReceiver)
        scanHandler.removeCallbacks(scanRunnable)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.menu_history) {
            startActivity(Intent(this, HistoryActivity::class.java))
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onResume() {
        super.onResume()
        if (!scanBlocked) refocus()
    }
}
