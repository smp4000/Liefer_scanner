package com.aralwelle.wareneingang.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.aralwelle.wareneingang.data.HistorySession
import com.aralwelle.wareneingang.databinding.ItemHistoryBinding
import java.text.SimpleDateFormat
import java.util.Locale

class HistoryAdapter(
    private val onTap: (HistorySession) -> Unit
) : RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {

    private val sessions = mutableListOf<HistorySession>()

    fun submitList(list: List<HistorySession>) {
        sessions.clear()
        sessions.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(sessions[position])
    }

    override fun getItemCount() = sessions.size

    inner class ViewHolder(private val b: ItemHistoryBinding) : RecyclerView.ViewHolder(b.root) {
        private val inFmt  = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        private val outFmt = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())

        fun bind(session: HistorySession) {
            val dateStr = session.lieferdatum?.let {
                runCatching { outFmt.format(inFmt.parse(it)!!) }.getOrDefault(it)
            } ?: "–"

            b.tvDate.text      = dateStr
            b.tvLieferant.text = session.lieferant ?: "–"
            b.tvPositions.text = "${session.positions} Pos."
            b.root.setOnClickListener { onTap(session) }
        }
    }
}
