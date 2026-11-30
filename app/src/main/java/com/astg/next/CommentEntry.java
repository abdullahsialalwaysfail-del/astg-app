package com.astg.next;

/** One comment under a video. */
public final class CommentEntry {
    public final String author;
    public final String avatar;
    public final String text;
    public final boolean html;
    public final int likes;
    public final String date;

    public CommentEntry(final String author, final String avatar, final String text,
                        final boolean html, final int likes, final String date) {
        this.author = author;
        this.avatar = avatar;
        this.text = text;
        this.html = html;
        this.likes = likes;
        this.date = date;
    }
}
