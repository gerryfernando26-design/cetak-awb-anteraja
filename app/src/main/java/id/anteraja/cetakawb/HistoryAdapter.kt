package id.anteraja.cetakawb

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class HistoryAdapter(
    private val onLoadClicked: (HistoryRecord) -> Unit,
    private val onReprintClicked: (HistoryRecord) -> Unit,
    private val onSelectionChanged: (Set<String>) -> Unit
) : RecyclerView.Adapter<HistoryAdapter.HistoryViewHolder>() {

    private var items: List<HistoryRecord> = emptyList()
    private val selectedIds = mutableSetOf<String>()

    fun submitList(newItems: List<HistoryRecord>) {
        items = newItems
        val validIds = newItems.map { it.id }.toSet()
        selectedIds.retainAll(validIds)
        notifyDataSetChanged()
        onSelectionChanged(selectedIds.toSet())
    }

    fun getSelectedIds(): Set<String> = selectedIds.toSet()

    fun selectAllVisible() {
        for (item in items) {
            selectedIds.add(item.id)
        }
        notifyDataSetChanged()
        onSelectionChanged(selectedIds.toSet())
    }

    fun clearSelection() {
        selectedIds.clear()
        notifyDataSetChanged()
        onSelectionChanged(selectedIds.toSet())
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_history_record, parent, false)
        return HistoryViewHolder(view)
    }

    override fun onBindViewHolder(holder: HistoryViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class HistoryViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val cbSelect: CheckBox = itemView.findViewById(R.id.cbHistorySelect)
        private val tvDate: TextView = itemView.findViewById(R.id.tvHistoryDate)
        private val tvBarcodeType: TextView = itemView.findViewById(R.id.tvHistoryBarcodeType)
        private val tvAwb: TextView = itemView.findViewById(R.id.tvHistoryAwb)
        private val tvBuyer: TextView = itemView.findViewById(R.id.tvHistoryBuyer)
        private val tvAlamat: TextView = itemView.findViewById(R.id.tvHistoryAlamat)
        private val btnLoad: Button = itemView.findViewById(R.id.btnHistoryLoad)
        private val btnReprint: Button = itemView.findViewById(R.id.btnHistoryReprint)

        fun bind(record: HistoryRecord) {
            cbSelect.setOnCheckedChangeListener(null)
            cbSelect.isChecked = selectedIds.contains(record.id)
            cbSelect.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    selectedIds.add(record.id)
                } else {
                    selectedIds.remove(record.id)
                }
                onSelectionChanged(selectedIds.toSet())
            }

            tvDate.text = record.formattedDate()
            tvBarcodeType.text = record.barcodeType.label.uppercase()
            tvAwb.text = record.awb
            tvBuyer.text = if (record.buyer.isNotBlank()) {
                "Nama: ${record.buyer}"
            } else {
                "Nama: -"
            }
            tvAlamat.text = if (record.alamat.isNotBlank()) {
                "Alamat: ${record.alamat}"
            } else {
                "Alamat: -"
            }

            btnLoad.setOnClickListener { onLoadClicked(record) }
            btnReprint.setOnClickListener { onReprintClicked(record) }
        }
    }
}
