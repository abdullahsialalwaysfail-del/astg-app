package com.astg.next;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.ArrayList;
import java.util.List;

/** The list on the Downloads tab. */
public final class DownloadAdapter extends RecyclerView.Adapter<DownloadAdapter.Holder> {

    /** Button and tap actions. */
    public interface Actions {
        void onToggle(DownloadItem item);

        void onRemove(DownloadItem item);

        void onOpen(DownloadItem item);
    }

    private final List<DownloadItem> items = new ArrayList<>();
    private final Actions actions;

    public DownloadAdapter(final Actions actions) {
        this.actions = actions;
        setHasStableIds(true);
    }

    public void setItems(final List<DownloadItem> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @Override
    public long getItemId(final int position) {
        return items.get(position).id;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull final ViewGroup parent, final int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_download, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull final Holder h, final int position) {
        final DownloadItem item = items.get(position);
        h.title.setText(item.fileName);
        h.status.setText(statusText(h.itemView, item));

        final boolean indeterminate = item.state == DownloadItem.MERGING
                || item.state == DownloadItem.QUEUED
                || (item.state == DownloadItem.DOWNLOADING && item.total <= 0);
        if (item.state == DownloadItem.DONE) {
            h.progress.setVisibility(View.GONE);
        } else {
            h.progress.setVisibility(View.VISIBLE);
            if (h.progress.isIndeterminate() != indeterminate) {
                h.progress.setVisibility(View.INVISIBLE);
                h.progress.setIndeterminate(indeterminate);
                h.progress.setVisibility(View.VISIBLE);
            }
            if (!indeterminate) {
                final int pct = item.total > 0
                        ? (int) Math.min(100, item.done * 100 / item.total) : 0;
                h.progress.setProgressCompat(pct, false);
            }
        }

        final boolean running = item.state == DownloadItem.DOWNLOADING
                || item.state == DownloadItem.QUEUED;
        if (item.state == DownloadItem.DONE || item.state == DownloadItem.MERGING) {
            h.toggle.setVisibility(View.GONE);
        } else {
            h.toggle.setVisibility(View.VISIBLE);
            h.toggle.setImageResource(running ? R.drawable.ic_pause : R.drawable.ic_play);
        }
        h.toggle.setOnClickListener(v -> actions.onToggle(item));
        h.remove.setOnClickListener(v -> actions.onRemove(item));
        h.itemView.setOnClickListener(v -> {
            if (item.state == DownloadItem.DONE) {
                actions.onOpen(item);
            }
        });
    }

    private static String statusText(final View view, final DownloadItem item) {
        final int pct = item.total > 0 ? (int) Math.min(100, item.done * 100 / item.total) : 0;
        final String size = item.total > 0
                ? Fmt.bytes(item.done) + " / " + Fmt.bytes(item.total) : Fmt.bytes(item.done);
        switch (item.state) {
            case DownloadItem.QUEUED:
                return view.getContext().getString(R.string.dl_waiting);
            case DownloadItem.DOWNLOADING:
                return pct + "%  \u2022  " + size
                        + (item.speed > 0 ? "  \u2022  " + Fmt.bytes(item.speed) + "/s" : "");
            case DownloadItem.PAUSED:
                return view.getContext().getString(R.string.dl_paused, pct);
            case DownloadItem.MERGING:
                return view.getContext().getString(R.string.merging);
            case DownloadItem.DONE:
                return view.getContext().getString(R.string.dl_done,
                        Fmt.bytes(item.total > 0 ? item.total : item.done));
            default:
                return view.getContext().getString(R.string.dl_failed,
                        String.valueOf(item.error));
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    /** View holder for one download. */
    static final class Holder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView status;
        final LinearProgressIndicator progress;
        final ImageButton toggle;
        final ImageButton remove;

        Holder(@NonNull final View view) {
            super(view);
            title = view.findViewById(R.id.dlTitle);
            status = view.findViewById(R.id.dlStatus);
            progress = view.findViewById(R.id.dlProgress);
            toggle = view.findViewById(R.id.dlToggle);
            remove = view.findViewById(R.id.dlRemove);
        }
    }
}
