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

import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Big YouTube-style video cards. */
public final class VideoAdapter extends RecyclerView.Adapter<VideoAdapter.Holder> {

    /** Called when a card is tapped. */
    public interface OnVideoClick {
        void onVideo(StreamInfoItem item);
    }

    private final List<StreamInfoItem> items = new ArrayList<>();
    private final OnVideoClick listener;

    public VideoAdapter(final OnVideoClick listener) {
        this.listener = listener;
    }

    public void setItems(final List<StreamInfoItem> newItems) {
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
        final StreamInfoItem item = items.get(position);
        holder.title.setText(item.getName());
        holder.subtitle.setText(subtitle(item));

        if (item.getStreamType() == StreamType.LIVE_STREAM) {
            holder.duration.setText("LIVE");
            holder.duration.setVisibility(View.VISIBLE);
        } else if (item.getDuration() > 0) {
            holder.duration.setText(formatDuration(item.getDuration()));
            holder.duration.setVisibility(View.VISIBLE);
        } else {
            holder.duration.setVisibility(View.GONE);
        }

        final ColorDrawable placeholder = new ColorDrawable(0xFF1A1A1A);
        Glide.with(holder.thumb).load(Engine.pickImage(item.getThumbnails()))
                .placeholder(placeholder).centerCrop().into(holder.thumb);
        Glide.with(holder.avatar).load(Engine.pickImage(item.getUploaderAvatars()))
                .placeholder(placeholder).centerCrop().into(holder.avatar);

        holder.itemView.setOnClickListener(v -> listener.onVideo(item));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static String subtitle(final StreamInfoItem item) {
        final StringBuilder sb = new StringBuilder();
        if (item.getUploaderName() != null) {
            sb.append(item.getUploaderName());
        }
        if (item.getViewCount() >= 0) {
            append(sb, formatCount(item.getViewCount()) + " views");
        }
        if (item.getTextualUploadDate() != null) {
            append(sb, item.getTextualUploadDate());
        }
        return sb.toString();
    }

    private static void append(final StringBuilder sb, final String text) {
        if (sb.length() > 0) {
            sb.append(" \u2022 ");
        }
        sb.append(text);
    }

    private static String formatCount(final long count) {
        if (count >= 1_000_000_000L) {
            return String.format(Locale.US, "%.1fB", count / 1_000_000_000.0);
        } else if (count >= 1_000_000L) {
            return String.format(Locale.US, "%.1fM", count / 1_000_000.0);
        } else if (count >= 1_000L) {
            return String.format(Locale.US, "%.1fK", count / 1_000.0);
        }
        return String.valueOf(count);
    }

    private static String formatDuration(final long seconds) {
        final long h = seconds / 3600;
        final long m = (seconds % 3600) / 60;
        final long s = seconds % 60;
        if (h > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        }
        return String.format(Locale.US, "%d:%02d", m, s);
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
