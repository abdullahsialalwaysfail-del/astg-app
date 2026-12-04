package com.astg.next;

import android.text.Html;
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

/** Simple comment list. */
public final class CommentAdapter extends RecyclerView.Adapter<CommentAdapter.Holder> {
    private final List<CommentEntry> items = new ArrayList<>();

    public void setItems(final List<CommentEntry> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull final ViewGroup parent, final int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_comment, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull final Holder holder, final int position) {
        final CommentEntry c = items.get(position);
        final StringBuilder head = new StringBuilder(c.author == null ? "" : c.author);
        if (c.date != null && !c.date.isEmpty()) {
            head.append("  \u2022  ").append(c.date);
        }
        holder.author.setText(head);
        holder.text.setText(c.html
                ? Html.fromHtml(c.text, Html.FROM_HTML_MODE_LEGACY) : c.text);
        if (c.likes > 0) {
            holder.likes.setText(Fmt.count(c.likes) + " likes");
            holder.likes.setVisibility(View.VISIBLE);
        } else {
            holder.likes.setVisibility(View.GONE);
        }
        holder.text.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        Glide.with(holder.avatar).load(c.avatar).centerCrop().into(holder.avatar);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    /** View holder for one comment. */
    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView avatar;
        final TextView author;
        final TextView text;
        final TextView likes;

        Holder(@NonNull final View view) {
            super(view);
            avatar = view.findViewById(R.id.commentAvatar);
            author = view.findViewById(R.id.commentAuthor);
            text = view.findViewById(R.id.commentText);
            likes = view.findViewById(R.id.commentLikes);
        }
    }
}
