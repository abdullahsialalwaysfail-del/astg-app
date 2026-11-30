package com.astg.next;

import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/** Big YouTube-style video cards. */
public final class VideoAdapter extends RecyclerView.Adapter<VideoAdapter.Holder> {

    /** Called when a card is tapped. */
    public interface OnVideoClick {
        void onVideo(VideoEntry item);
    }

    private final List<VideoEntry> items = new ArrayList<>();
    private final OnVideoClick listener;

    public VideoAdapter(final OnVideoClick listener) {
        this.listener = listener;
    }

    public void setItems(final List<VideoEntry> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull final ViewGroup parent, final int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_video, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull final Holder holder, final int position) {
        final VideoEntry item = items.get(position);
        holder.title.setText(item.title);
        holder.subtitle.setText(subtitle(item));

        if (item.live) {
            holder.duration.setText("LIVE");
            holder.duration.setVisibility(View.VISIBLE);
        } else if (item.durationSec > 0) {
            holder.duration.setText(Fmt.duration(item.durationSec));
            holder.duration.setVisibility(View.VISIBLE);
        } else {
            holder.duration.setVisibility(View.GONE);
        }

        final ColorDrawable placeholder = new ColorDrawable(0xFF1A1A1A);
        Glide.with(holder.thumb).load(item.thumb)
                .placeholder(placeholder).centerCrop().into(holder.thumb);
        Glide.with(holder.avatar).load(item.avatar)
                .placeholder(placeholder).centerCrop().into(holder.avatar);

        holder.itemView.setOnClickListener(v -> listener.onVideo(item));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static String subtitle(final VideoEntry item) {
        final StringBuilder sb = new StringBuilder();
        if (item.uploader != null) {
            sb.append(item.uploader);
        }
        if (item.views >= 0) {
            append(sb, Fmt.count(item.views) + " views");
        }
        if (item.dateText != null && !item.dateText.isEmpty()) {
            append(sb, item.dateText);
        }
        return sb.toString();
    }

    private static void append(final StringBuilder sb, final String text) {
        if (sb.length() > 0) {
            sb.append(" \u2022 ");
        }
        sb.append(text);
    }

    /** View holder for one card. */
    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView thumb;
        final ImageView avatar;
        final TextView title;
        final TextView subtitle;
        final TextView duration;

        Holder(@NonNull final View view) {
            super(view);
            thumb = view.findViewById(R.id.thumb);
            avatar = view.findViewById(R.id.avatar);
            title = view.findViewById(R.id.title);
            subtitle = view.findViewById(R.id.subtitle);
            duration = view.findViewById(R.id.duration);
        }
    }
}
