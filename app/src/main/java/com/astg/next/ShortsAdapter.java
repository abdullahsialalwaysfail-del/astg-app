package com.astg.next;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/** One full-screen page per short video. */
public final class ShortsAdapter extends RecyclerView.Adapter<ShortsAdapter.Holder> {

    /** What the buttons on a page do. */
    public interface Actions {
        void onTap();

        void onSave(VideoEntry entry);

        void onShare(VideoEntry entry);

        void onMute();
    }

    private final List<VideoEntry> items = new ArrayList<>();
    private final Actions actions;
    private boolean muted;

    public ShortsAdapter(final Actions actions) {
        this.actions = actions;
    }

    public void addAll(final List<VideoEntry> more) {
        final int start = items.size();
        items.addAll(more);
        notifyItemRangeInserted(start, more.size());
    }

    public VideoEntry get(final int position) {
        return items.get(position);
    }

    public List<VideoEntry> items() {
        return items;
    }

    public void setMuted(final boolean value) {
        muted = value;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull final ViewGroup parent, final int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_short, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull final Holder h, final int position) {
        final VideoEntry e = items.get(position);
        h.title.setText(e.title);
        h.channel.setText(e.uploader == null ? "" : e.uploader);
        h.thumb.setVisibility(View.VISIBLE);
        Glide.with(h.thumb).load(e.thumb).centerCrop().into(h.thumb);
        h.mute.setImageResource(muted ? R.drawable.ic_volume_off : R.drawable.ic_volume_on);
        h.itemView.setOnClickListener(v -> actions.onTap());
        h.save.setOnClickListener(v -> actions.onSave(e));
        h.share.setOnClickListener(v -> actions.onShare(e));
        h.mute.setOnClickListener(v -> actions.onMute());
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    /** Views of one page. */
    public static final class Holder extends RecyclerView.ViewHolder {
        public final ImageView thumb;
        public final PlayerView playerView;
        final TextView title;
        final TextView channel;
        final ImageButton save;
        final ImageButton share;
        final ImageButton mute;

        Holder(@NonNull final View view) {
            super(view);
            thumb = view.findViewById(R.id.shortThumb);
            playerView = view.findViewById(R.id.shortPlayer);
            title = view.findViewById(R.id.shortTitle);
            channel = view.findViewById(R.id.shortChannel);
            save = view.findViewById(R.id.shortSave);
            share = view.findViewById(R.id.shortShare);
            mute = view.findViewById(R.id.shortMute);
        }
    }
}
