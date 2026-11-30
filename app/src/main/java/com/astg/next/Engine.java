package com.astg.next;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.kiosk.KioskInfo;
import org.schabi.newpipe.extractor.kiosk.KioskList;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** All calls to the NewPipe engine live here. Run them off the main thread. */
public final class Engine {
    private Engine() { }

    /** Trending videos (YouTube default kiosk). */
    public static List<VideoEntry> trending() throws Exception {
        final StreamingService yt = ServiceList.YouTube;
        final KioskList kioskList = yt.getKioskList();
        final String kioskId = kioskList.getDefaultKioskId();
        final String url = kioskList.getListLinkHandlerFactoryByType(kioskId)
                .fromId(kioskId).getUrl();
        final KioskInfo info = KioskInfo.getInfo(yt, url);
        final List<VideoEntry> out = new ArrayList<>();
        for (final StreamInfoItem item : info.getRelatedItems()) {
            out.add(VideoEntry.from(item));
        }
        return out;
    }

    /** Search videos. */
    public static List<VideoEntry> search(final String query) throws Exception {
        final StreamingService yt = ServiceList.YouTube;
        final SearchInfo info = SearchInfo.getInfo(yt, yt.getSearchQHFactory()
                .fromQuery(query, Collections.emptyList(), ""));
        final List<VideoEntry> out = new ArrayList<>();
        for (final InfoItem item : info.getRelatedItems()) {
            if (item instanceof StreamInfoItem) {
                out.add(VideoEntry.from((StreamInfoItem) item));
            }
        }
        return out;
    }

    /** Loads everything about one video (streams, description, related videos). */
    public static StreamInfo load(final String videoUrl) throws Exception {
        return StreamInfo.getInfo(ServiceList.YouTube, videoUrl);
    }

    /** Streams that contain video and audio together, best quality first. */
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

    /** The audio stream with the highest bitrate. */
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

    /** Related videos shown under the player. */
    public static List<VideoEntry> related(final StreamInfo info) {
        final List<VideoEntry> out = new ArrayList<>();
        for (final InfoItem item : info.getRelatedItems()) {
            if (item instanceof StreamInfoItem) {
                out.add(VideoEntry.from((StreamInfoItem) item));
            }
        }
        return out;
    }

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
