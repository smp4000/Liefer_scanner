package com.aralwelle.wareneingang

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.aralwelle.wareneingang.databinding.ActivityHistoryBinding
import com.aralwelle.wareneingang.ui.HistoryAdapter
import com.aralwelle.wareneingang.viewmodel.HistoryViewModel
import com.google.android.material.snackbar.Snackbar

class HistoryActivity : AppCompatActivity() {

    private lateinit var b: ActivityHistoryBinding
    private val vm: HistoryViewModel by viewModels()
    private lateinit var adapter: HistoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        title = "Verlauf"

        adapter = HistoryAdapter { session ->
            val url = "https://lieferung.aral-welle.com/print.php?session_id=${session.sessionId}"
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
        b.recyclerView.adapter = adapter

        vm.sessions.observe(this) { list ->
            adapter.submitList(list)
            b.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }

        vm.loading.observe(this) { loading ->
            b.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        }

        vm.error.observe(this) { msg ->
            msg ?: return@observe
            Snackbar.make(b.root, msg, Snackbar.LENGTH_LONG).show()
        }

        vm.loadHistory()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
