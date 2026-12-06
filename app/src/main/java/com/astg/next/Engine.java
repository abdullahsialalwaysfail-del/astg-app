package com.astg.next;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.channel.ChannelInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs;
import org.schabi.newpipe.extractor.comments.CommentsInfo;
import org.schabi.newpipe.extractor.comments.CommentsInfoItem;
import org.schabi.newpipe.extractor.kiosk.KioskInfo;
import org.schabi.newpipe.extractor.kiosk.KioskList;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.Description;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.SubtitlesStream;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** All calls to the NewPipe engine live here. Run them off the main thread. */
public final class Engine {
    private Engine() { }

    /** Channel page data. */
    public static final class ChannelData {
        public final String url;
        public final String name;
        public final String avatar;
        public final List<VideoEntry> videos;

        ChannelData(final String url, final String name, final String avatar,
                    final List<VideoEntry> videos) {
            this.url = url;
            this.name = name;
            this.avatar = avatar;
            this.videos = videos;
        }
    }

    // ---------- home categories ----------

    /** All category ids (default first). */
    public static List<String> kioskIds() throws Exception {
        final KioskList kioskList = ServiceList.YouTube.getKioskList();
        final String def = kioskList.getDefaultKioskId();
        final List<String> ids = new ArrayList<>(kioskList.getAvailableKiosks());
        // these two categories are broken in the engine right now: hide them
        final java.util.Iterator<String> it = ids.iterator();
        while (it.hasNext()) {
            final String id = it.next().toLowerCase(java.util.Locale.ROOT);
            if (id.contains("podcast") || id.contains("movies")) {
                it.remove();
            }
        }
        Collections.sort(ids);
        ids.remove(def);
        ids.add(0, def);
        return ids;
    }

    public static String kioskTitle(final String id) {
        switch (id) {
            case "Trending":
                return "Trending";
            case "live":
                return "Live";
            case "trending_gaming":
                return "Gaming";
            case "trending_music":
                return "Music";
            case "trending_movies_and_shows":
                return "Movies & shows";
            case "trending_podcasts_episodes":
                return "Podcasts";
            default:
                final String spaced = id.replace('_', ' ').trim();
                return spaced.isEmpty() ? id
                        : Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
        }
    }

    /** Loads more videos for a list (used when the user scrolls to the end). */
    public interface Pager {
        boolean hasMore();

        List<VideoEntry> loadMore() throws Exception;
    }

    /** First page of videos plus a way to load the next pages. */
    public static final class Paged {
        public final List<VideoEntry> items;
        public final Pager pager;

        Paged(final List<VideoEntry> items, final Pager pager) {
            this.items = items;
            this.pager = pager;
        }
    }

    private static List<VideoEntry> entries(final List<? extends InfoItem> items) {
        final List<VideoEntry> out = new ArrayList<>();
        for (final InfoItem item : items) {
            if (item instanceof StreamInfoItem) {
                out.add(VideoEntry.from((StreamInfoItem) item));
            }
        }
        return out;
    }

    public static Paged kioskPaged(final String id) throws Exception {
        final StreamingService yt = ServiceList.YouTube;
        final String url = yt.getKioskList().getListLinkHandlerFactoryByType(id)
                .fromId(id).getUrl();
        final KioskInfo info = KioskInfo.getInfo(yt, url);
        final Pager pager = new Pager() {
            private Page next = info.getNextPage();

            @Override
            public boolean hasMore() {
                return Page.isValid(next);
            }

            @Override
            public List<VideoEntry> loadMore() throws Exception {
                final InfoItemsPage<StreamInfoItem> page = KioskInfo.getMoreItems(yt, url, next);
                next = page.getNextPage();
                return entries(page.getItems());
            }
        };
        return new Paged(entries(info.getRelatedItems()), pager);
    }

    // ---------- search ----------

    public static Paged searchPaged(final String query) throws Exception {
        final StreamingService yt = ServiceList.YouTube;
        final var handler = yt.getSearchQHFactory()
                .fromQuery(query, Collections.emptyList(), "");
        final SearchInfo info = SearchInfo.getInfo(yt, handler);
        final Pager pager = new Pager() {
            private Page next = info.getNextPage();

            @Override
            public boolean hasMore() {
                return Page.isValid(next);
            }

            @Override
            public List<VideoEntry> loadMore() throws Exception {
                final InfoItemsPage<InfoItem> page = SearchInfo.getMoreItems(yt, handler, next);
                next = page.getNextPage();
                return entries(page.getItems());
            }
        };
        return new Paged(entries(info.getRelatedItems()), pager);
    }

    // ---------- shorts ----------

    private static List<VideoEntry> onlyShorts(final List<VideoEntry> in) {
        final List<VideoEntry> out = new ArrayList<>();
        for (final VideoEntry e : in) {
            if (!e.live && e.durationSec > 0 && e.durationSec <= 75) {
                out.add(e);
            }
        }
        return out;
    }

    /** Short videos (up to 75 seconds): search results filtered by length. */
    public static Paged shortsPaged(final String query) throws Exception {
        final Paged first = searchPaged(query);
        final Pager inner = first.pager;
        final Pager pager = new Pager() {
            @Override
            public boolean hasMore() {
                return inner.hasMore();
            }

            @Override
            public List<VideoEntry> loadMore() throws Exception {
                List<VideoEntry> out = new ArrayList<>();
                for (int i = 0; i < 3 && inner.hasMore() && out.isEmpty(); i++) {
                    out = onlyShorts(inner.loadMore());
                }
                return out;
            }
        };
        return new Paged(onlyShorts(first.items), pager);
    }

    // ---------- one video ----------

    private static final long INFO_TTL = 10 * 60 * 1000L;
    private static final Map<String, Object[]> INFO_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, Object[]>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(final Map.Entry<String, Object[]> eldest) {
                    return size() > 8;
                }
            });
    private static final ExecutorService PREFETCH = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r);
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** Loads a video (remembered for 10 minutes, so opening it again is instant). */
    public static StreamInfo load(final String videoUrl) throws Exception {
        final Object[] hit = INFO_CACHE.get(videoUrl);
        if (hit != null && System.currentTimeMillis() - (Long) hit[1] < INFO_TTL) {
            return (StreamInfo) hit[0];
        }
        final StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl);
        INFO_CACHE.put(videoUrl, new Object[]{info, System.currentTimeMillis()});
        return info;
    }

    /** Quietly loads the first videos of a list, so tapping them opens instantly. */
    public static void prefetch(final List<VideoEntry> list, final int count) {
        for (int i = 0; i < Math.min(count, list.size()); i++) {
            final String url = list.get(i).url;
            if (INFO_CACHE.containsKey(url)) {
                continue;
            }
            PREFETCH.execute(() -> {
                try {
                    load(url);
                } catch (final Exception e) {
                    // prefetch is optional
                }
            });
        }
    }

    /** Streams with video and audio together, best first. */
    public static List<VideoStream> muxed(final StreamInfo info) {
        final List<VideoStream> out = new ArrayList<>();
        for (final VideoStream stream : info.getVideoStreams()) {
            if (stream.isUrl()) {
                out.add(stream);
            }
        }
        Collections.sort(out, (a, b) -> height(b) - height(a));
        return out;
    }

    /** Video-only streams (need an audio stream next to them), best first. */
    public static List<VideoStream> videoOnly(final StreamInfo info) {
        final List<VideoStream> out = new ArrayList<>();
        for (final VideoStream stream : info.getVideoOnlyStreams()) {
            if (stream.isUrl()) {
                out.add(stream);
            }
        }
        Collections.sort(out, (a, b) -> {
            final int byHeight = height(b) - height(a);
            if (byHeight != 0) {
                return byHeight;
            }
            return preference(a) - preference(b);
        });
        return out;
    }

    private static int preference(final VideoStream stream) {
        final String codec = codecOf(stream);
        final boolean h264 = codec != null && codec.startsWith("avc");
        final boolean mp4 = stream.getFormat() == MediaFormat.MPEG_4;
        return (h264 ? 0 : 2) + (mp4 ? 0 : 1);
    }

    /** All audio (music) streams, best bitrate first. */
    public static List<AudioStream> audioStreams(final StreamInfo info) {
        final List<AudioStream> out = new ArrayList<>();
        for (final AudioStream audio : info.getAudioStreams()) {
            if (audio.isUrl()) {
                out.add(audio);
            }
        }
        Collections.sort(out, (a, b) -> b.getAverageBitrate() - a.getAverageBitrate());
        return out;
    }

    /** Best M4A (AAC) audio, the kind that can be merged into an mp4 file. */
    public static AudioStream bestM4a(final StreamInfo info) {
        for (final AudioStream audio : audioStreams(info)) {
            if (audio.getFormat() == MediaFormat.M4A) {
                return audio;
            }
        }
        return null;
    }

    /** H.264 mp4 video-only streams, one per height, best first (can be merged). */
    public static List<VideoStream> videoOnlyMp4(final StreamInfo info) {
        final List<VideoStream> out = new ArrayList<>();
        final java.util.Set<Integer> heights = new java.util.HashSet<>();
        for (final VideoStream stream : videoOnly(info)) {
            if (stream.getFormat() != MediaFormat.MPEG_4) {
                continue;
            }
            final String codec = codecOf(stream);
            if (codec != null && !codec.startsWith("avc")) {
                continue;
            }
            final int h = height(stream);
            if (h > 0 && heights.add(h)) {
                out.add(stream);
            }
        }
        return out;
    }

    /** Codec name if the engine provides it (looked up safely). */
    private static String codecOf(final VideoStream stream) {
        try {
            final Object codec = stream.getClass().getMethod("getCodec").invoke(stream);
            return codec == null ? null : codec.toString();
        } catch (final Exception e) {
            return null;
        }
    }

    /** Subtitles the player can use (url based), manual ones first. */
    public static List<SubtitlesStream> subtitles(final StreamInfo info) {
        final List<SubtitlesStream> out = new ArrayList<>();
        final List<SubtitlesStream> all = info.getSubtitles();
        if (all != null) {
            for (final SubtitlesStream s : all) {
                if (s.isUrl() && s.getFormat() != null) {
                    out.add(s);
                }
            }
        }
        Collections.sort(out, (a, b) -> {
            if (a.isAutoGenerated() != b.isAutoGenerated()) {
                return a.isAutoGenerated() ? 1 : -1;
            }
            return a.getDisplayLanguageName().compareToIgnoreCase(b.getDisplayLanguageName());
        });
        return out;
    }

    public static AudioStream bestAudio(final StreamInfo info) {
        AudioStream best = null;
        for (final AudioStream audio : info.getAudioStreams()) {
            if (!audio.isUrl()) {
                continue;
            }
            if (best == null || audio.getAverageBitrate() > best.getAverageBitrate()) {
                best = audio;
            }
        }
        return best;
    }

    public static List<VideoEntry> related(final StreamInfo info) {
        final List<VideoEntry> out = new ArrayList<>();
        for (final InfoItem item : info.getRelatedItems()) {
            if (item instanceof StreamInfoItem) {
                out.add(VideoEntry.from((StreamInfoItem) item));
            }
        }
        return out;
    }

    public static List<CommentEntry> comments(final String videoUrl) throws Exception {
        final CommentsInfo info = CommentsInfo.getInfo(ServiceList.YouTube, videoUrl);
        final List<CommentEntry> out = new ArrayList<>();
        for (final CommentsInfoItem c : info.getRelatedItems()) {
            if (out.size() >= 30) {
                break;
            }
            final Description d = c.getCommentText();
            out.add(new CommentEntry(c.getUploaderName(), pickImage(c.getUploaderAvatars()),
                    d == null ? "" : d.content(),
                    d != null && d.type() == Description.Type.HTML,
                    c.getLikeCount(), c.getTextualUploadDate()));
        }
        return out;
    }

    // ---------- channels ----------

    public static ChannelData channel(final String url) throws Exception {
        final StreamingService yt = ServiceList.YouTube;
        final ChannelInfo info = ChannelInfo.getInfo(yt, url);
        final String avatar = pickImage(info.getAvatars());

        ListLinkHandler videosTab = null;
        for (final ListLinkHandler tab : info.getTabs()) {
            if (tab.getContentFilters().contains(ChannelTabs.VIDEOS)) {
                videosTab = tab;
                break;
            }
        }
        final List<VideoEntry> videos = new ArrayList<>();
        if (videosTab != null) {
            final ChannelTabInfo tabInfo = ChannelTabInfo.getInfo(yt, videosTab);
            for (final InfoItem item : tabInfo.getRelatedItems()) {
                if (item instanceof StreamInfoItem) {
                    videos.add(VideoEntry.from((StreamInfoItem) item)
                            .withUploader(info.getName(), avatar));
                }
            }
        }
        return new ChannelData(info.getUrl(), info.getName(), avatar, videos);
    }

    /** Latest videos of the subscribed channels, mixed together. */
    public static List<VideoEntry> feed(final List<ChannelEntry> subs) {
        final ExecutorService pool = Executors.newFixedThreadPool(4);
        final List<Future<List<VideoEntry>>> futures = new ArrayList<>();
        final int limit = Math.min(subs.size(), 12);
        for (int i = 0; i < limit; i++) {
            final ChannelEntry sub = subs.get(i);
            final Callable<List<VideoEntry>> task = () -> {
                final List<VideoEntry> list = channel(sub.url).videos;
                final List<VideoEntry> firstFew =
                        new ArrayList<>(list.subList(0, Math.min(list.size(), 8)));
                return firstFew;
            };
            futures.add(pool.submit(task));
        }
        final List<List<VideoEntry>> lists = new ArrayList<>();
        for (final Future<List<VideoEntry>> f : futures) {
            try {
                lists.add(f.get());
            } catch (final Exception e) {
                // skip channels that fail
            }
        }
        pool.shutdown();

        final List<VideoEntry> out = new ArrayList<>();
        for (int round = 0; round < 8; round++) {
            for (final List<VideoEntry> list : lists) {
                if (round < list.size()) {
                    out.add(list.get(round));
                }
            }
        }
        return out;
    }

    // ---------- helpers ----------

    public static int height(final VideoStream stream) {
        return parseResolution(stream.getResolution());
    }

    public static String suffix(final MediaFormat format, final String fallback) {
        return format == null ? fallback : format.getSuffix();
    }

    /** Picks a medium sized image url from the engine's image list. */
    public static String pickImage(final List<Image> images) {
        if (images == null || images.isEmpty()) {
            return null;
        }
        Image chosen = null;
        for (final Image image : images) {
            if (chosen == null) {
                chosen = image;
                continue;
            }
            final int h = image.getHeight();
            final int ch = chosen.getHeight();
            final boolean chosenTooSmall = ch < 300;
            if (chosenTooSmall ? h > ch : (h >= 300 && h < ch)) {
                chosen = image;
            }
        }
        return chosen.getUrl();
    }

    private static int parseResolution(final String resolution) {
        if (resolution == null) {
            return 0;
        }
        final StringBuilder digits = new StringBuilder();
        for (final char c : resolution.toCharArray()) {
            if (Character.isDigit(c)) {
                digits.append(c);
            } else if (digits.length() > 0) {
                break;
            }
        }
        try {
            return digits.length() == 0 ? 0 : Integer.parseInt(digits.toString());
        } catch (final NumberFormatException e) {
            return 0;
        }
    }
}
