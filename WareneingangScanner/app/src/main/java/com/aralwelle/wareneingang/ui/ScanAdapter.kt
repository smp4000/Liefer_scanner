package com.aralwelle.wareneingang.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.aralwelle.wareneingang.data.ScanItem
import com.aralwelle.wareneingang.databinding.ItemScanBinding

class ScanAdapter(
    private val onIncrement: (String) -> Unit,  // id
    private val onDecrement: (String) -> Unit,
    private val onRemove:    (String) -> Unit
) : RecyclerView.Adapter<ScanAdapter.ViewHolder>() {

    private val items = mutableListOf<ScanItem>()

    fun submitList(newItems: List<ScanItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemScanBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], position + 1)
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(private val b: ItemScanBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: ScanItem, nr: Int) {
            b.tvNr.text          = "$nr."
            b.tvEan.text         = item.ean
            b.tvArticleName.text = item.articleName ?: "Unbekannt"
            b.tvMenge.text       = "Menge: ${item.menge}"

            b.btnPlus.setOnClickListener  { onIncrement(item.id) }
            b.btnMinus.setOnClickListener { onDecrement(item.id) }
            b.btnRemove.setOnClickListener { onRemove(item.id) }
        }
    }
}
