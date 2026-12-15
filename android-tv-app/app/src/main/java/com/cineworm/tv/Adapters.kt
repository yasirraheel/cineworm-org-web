package com.cineworm.tv

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Poster/landscape cards used in rows, section grids and search results.
 * Mixed lists (search) pick the layout per item kind. Focus treatment:
 * scale 1.1, white border (background selector), shadow, meta reveal.
 */
class CardAdapter(
    private val items: List<MediaItem>,
    private val grid: Boolean = false,
    private val onFocused: ((Int) -> Unit)? = null,
    private val onClick: (MediaItem) -> Unit
) : RecyclerView.Adapter<CardAdapter.Holder>() {

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val root: View = view.findViewById(R.id.cardRoot)
        val poster: ImageView = view.findViewById(R.id.ivPoster)
        val title: TextView = view.findViewById(R.id.tvTitle)
        val subtitle: TextView = view.findViewById(R.id.tvSubtitle)
    }

    override fun getItemViewType(position: Int): Int = if (items[position].wide) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val layout = when {
            viewType == 1 && grid -> R.layout.item_wide_card_grid
            viewType == 1 -> R.layout.item_wide_card
            grid -> R.layout.item_card_grid
            else -> R.layout.item_card
        }
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return Holder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.subtitle.text = item.subtitle
        // Meta line is revealed on focus; title always stays readable.
        holder.subtitle.visibility =
            if (item.subtitle.isBlank() || !holder.root.hasFocus()) View.GONE else View.VISIBLE
        // Live logos look better fitted than cropped.
        Ui.loadImage(holder.poster, item.imageUrl, fitCenter = item.kind == ItemKind.LIVE_TV)
        holder.root.contentDescription = item.title
        holder.root.setOnClickListener { onClick(item) }
        Ui.focusScale(holder.root, 1.1f) { hasFocus ->
            holder.subtitle.visibility =
                if (hasFocus && item.subtitle.isNotBlank()) View.VISIBLE else View.GONE
            if (hasFocus) onFocused?.invoke(holder.bindingAdapterPosition)
        }
    }

    override fun onViewRecycled(holder: Holder) {
        super.onViewRecycled(holder)
        holder.root.scaleX = 1f
        holder.root.scaleY = 1f
        holder.root.elevation = 0f
    }
}

/**
 * Vertical stack of horizontal rows with per-row focus memory: moving
 * up/down between rows lands back on the card you last focused in that
 * row, like Netflix on TV.
 */
class RowAdapter(
    private val rows: List<RowData>,
    private val onClick: (MediaItem) -> Unit
) : RecyclerView.Adapter<RowAdapter.Holder>() {

    private val remembered = mutableMapOf<Int, Int>()
    private var lastFocusedRow = -1
    private var redirecting = false

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.tvRowTitle)
        val cards: RecyclerView = view.findViewById(R.id.rvCards)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_row, parent, false)
        return Holder(view)
    }

    override fun getItemCount(): Int = rows.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = rows[position]
        holder.title.text = row.title
        val context = holder.itemView.context
        holder.cards.layoutManager =
            LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        holder.cards.itemAnimator = null
        holder.cards.isFocusable = false
        holder.cards.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        holder.cards.setHasFixedSize(true)
        holder.cards.adapter = CardAdapter(row.items, onFocused = { cardPos ->
            onCardFocused(holder, position, cardPos)
        }, onClick = onClick)
    }

    private fun onCardFocused(holder: Holder, rowPos: Int, cardPos: Int) {
        if (cardPos < 0) return
        val cameFromOtherRow = lastFocusedRow != -1 && lastFocusedRow != rowPos
        lastFocusedRow = rowPos
        val wanted = remembered[rowPos]
        if (cameFromOtherRow && !redirecting && wanted != null && wanted != cardPos) {
            // Restore this row's remembered card if it is on screen.
            val target = holder.cards.findViewHolderForAdapterPosition(wanted)
            if (target != null) {
                redirecting = true
                holder.cards.post {
                    target.itemView.requestFocus()
                    redirecting = false
                }
                return
            }
        }
        remembered[rowPos] = cardPos
    }

    /** Focus the remembered (or first) card of the first row. */
    fun focusFirstRow(recyclerView: RecyclerView) {
        recyclerView.post {
            val holder = recyclerView.findViewHolderForAdapterPosition(0) as? Holder
                ?: return@post
            val pos = remembered[0] ?: 0
            holder.cards.post {
                holder.cards.findViewHolderForAdapterPosition(pos)?.itemView?.requestFocus()
                    ?: holder.cards.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
            }
        }
    }
}

/** On-screen keyboard keys for search (remote friendly). */
class KeyAdapter(
    private val keys: List<String>,
    private val onKey: (String) -> Unit
) : RecyclerView.Adapter<KeyAdapter.Holder>() {

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val label: TextView = view.findViewById(R.id.tvKey)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_key, parent, false)
        return Holder(view)
    }

    override fun getItemCount(): Int = keys.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val key = keys[position]
        holder.label.text = key
        holder.itemView.contentDescription = when (key) {
            KEY_SPACE -> "Space"
            KEY_BACKSPACE -> "Backspace"
            KEY_CLEAR -> "Clear"
            else -> key
        }
        holder.itemView.setOnClickListener { onKey(key) }
        Ui.focusScale(holder.itemView, 1.12f)
    }

    companion object {
        const val KEY_SPACE = "SPACE"
        const val KEY_BACKSPACE = "⌫"
        const val KEY_CLEAR = "CLEAR"

        fun defaultKeys(): List<String> {
            val keys = mutableListOf<String>()
            for (c in 'A'..'Z') keys += c.toString()
            for (c in '0'..'9') keys += c.toString()
            keys += KEY_SPACE
            keys += KEY_BACKSPACE
            keys += KEY_CLEAR
            return keys
        }
    }
}
