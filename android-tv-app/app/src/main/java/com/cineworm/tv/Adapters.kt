package com.cineworm.tv

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

class CardAdapter(
    private val items: List<MediaItem>,
    private val wide: Boolean,
    private val onClick: (MediaItem) -> Unit
) : RecyclerView.Adapter<CardAdapter.Holder>() {

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val root: View = view.findViewById(R.id.cardRoot)
        val poster: ImageView = view.findViewById(R.id.ivPoster)
        val title: TextView = view.findViewById(R.id.tvTitle)
        val subtitle: TextView = view.findViewById(R.id.tvSubtitle)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val layout = if (wide) R.layout.item_news_card else R.layout.item_card
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return Holder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.subtitle.text = item.subtitle
        holder.subtitle.visibility = if (item.subtitle.isBlank()) View.GONE else View.VISIBLE
        Glide.with(holder.poster.context)
            .load(item.imageUrl.ifBlank { null })
            .placeholder(android.R.color.darker_gray)
            .centerCrop()
            .into(holder.poster)

        holder.root.setOnClickListener { onClick(item) }
        // Remote focus: grow the focused card so it is clear from the sofa.
        holder.root.setOnFocusChangeListener { view, hasFocus ->
            val scale = if (hasFocus) 1.08f else 1.0f
            view.animate().scaleX(scale).scaleY(scale).setDuration(120).start()
            view.elevation = if (hasFocus) 12f else 0f
            view.bringToFront()
        }
    }
}

class RowAdapter(
    private val rows: List<RowData>,
    private val onClick: (MediaItem) -> Unit
) : RecyclerView.Adapter<RowAdapter.Holder>() {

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
        holder.cards.layoutManager =
            LinearLayoutManager(holder.itemView.context, LinearLayoutManager.HORIZONTAL, false)
        holder.cards.adapter = CardAdapter(row.items, row.kind == ItemKind.NEWS, onClick)
        holder.cards.isFocusable = false
        holder.cards.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    }
}
