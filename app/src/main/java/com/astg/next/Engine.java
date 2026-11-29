package com.astg.next;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.kiosk.KioskInfo;
import org.schabi.newpipe.extractor.kiosk.KioskList;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** All calls to the NewPipe engine live here. Run them off the main thread. */
public final class Engine {
    private Engine() { }

    /** Trending videos (YouTube default kiosk). */
    public static List<StreamInfoItem> trending() throws Exception {
        final StreamingService yt = ServiceList.YouTube;
        final KioskList kioskList = yt.getKioskList();
        final String kioskId = kioskList.getDefaultKioskId();
        final String url = kioskList.getListLinkHandlerFactoryByType(kioskId)
                .fromId(kioskId).getUrl();
        final KioskInfo info = KioskInfo.getInfo(yt, url);
        return new ArrayList<>(info.getRelatedItems());
    }

    /** Search videos. */
    public static List<StreamInfoItem> search(final String query) throws Exception {
        final StreamingService yt = ServiceList.YouTube;
        final SearchInfo info = SearchInfo.getInfo(yt, yt.getSearchQHFactory()
                .fromQuery(query, Collections.emptyList(), ""));
        final List<StreamInfoItem> out = new ArrayList<>();
        for (final InfoItem item : info.getRelatedItems()) {
            if (item instanceof StreamInfoItem) {
                out.add((StreamInfoItem) item);
            }
        }
        return out;
    }

    /** Finds a playable url for a video page url. */
    public static String resolvePlayableUrl(final String videoUrl) throws Exception {
        final StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl);

        VideoStream best = null;
        int bestRes = -1;
        for (final VideoStream stream : info.getVideoStreams()) {
            if (!stream.isUrl()) {
                continue;
            }
            final int res = parseResolution(stream.getResolution());
            if (res > bestRes) {
                bestRes = res;
                best = stream;
            }
        }
        if (best != null) {
            return best.getContent();
        }
        final String hls = info.getHlsUrl();
        if (hls != null && !hls.isEmpty()) {
            return hls;
        }
        throw new IOException("No playable stream found for this video");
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
