package com.astg.next;

import android.content.ContentValues;
import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;

/** Merging video + audio, and saving finished files to Downloads/ASTG. */
public final class FileSaver {
    private FileSaver() { }

    // ---------- merge ----------

    private static int selectTrack(final MediaExtractor extractor, final String mimePrefix)
            throws IOException {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            final String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(mimePrefix)) {
                return i;
            }
        }
        throw new IOException("No " + mimePrefix + " track found");
    }

    public static void mux(final File video, final File audio, final File out)
            throws IOException {
        final MediaExtractor videoEx = new MediaExtractor();
        final MediaExtractor audioEx = new MediaExtractor();
        MediaMuxer muxer = null;
        try {
            videoEx.setDataSource(video.getAbsolutePath());
            audioEx.setDataSource(audio.getAbsolutePath());
            final int videoTrack = selectTrack(videoEx, "video/");
            final int audioTrack = selectTrack(audioEx, "audio/");
            final MediaFormat videoFormat = videoEx.getTrackFormat(videoTrack);
            if (!"video/avc".equals(videoFormat.getString(MediaFormat.KEY_MIME))) {
                throw new IOException("This video format can not be merged on this phone");
            }
            muxer = new MediaMuxer(out.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            final int outVideo = muxer.addTrack(videoFormat);
            final int outAudio = muxer.addTrack(audioEx.getTrackFormat(audioTrack));
            muxer.start();
            copySamples(videoEx, videoTrack, muxer, outVideo);
            copySamples(audioEx, audioTrack, muxer, outAudio);
            muxer.stop();
        } finally {
            if (muxer != null) {
                try {
                    muxer.release();
                } catch (final RuntimeException e) {
                    // ignore
                }
            }
            videoEx.release();
            audioEx.release();
        }
    }

    private static void copySamples(final MediaExtractor extractor, final int track,
                                    final MediaMuxer muxer, final int outTrack) {
        extractor.selectTrack(track);
        final ByteBuffer buffer = ByteBuffer.allocate(4 * 1024 * 1024);
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            final int size = extractor.readSampleData(buffer, 0);
            if (size < 0) {
                break;
            }
            info.offset = 0;
            info.size = size;
            info.presentationTimeUs = extractor.getSampleTime();
            info.flags = (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                    ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
            muxer.writeSampleData(outTrack, buffer, info);
            extractor.advance();
        }
        extractor.unselectTrack(track);
    }

    // ---------- save ----------

    /** Copies the file into Downloads/ASTG. Returns a content uri (or a path on old Android). */
    public static String save(final Context context, final File file, final String displayName,
                              final String mime) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            final ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/ASTG");
            final Uri uri = context.getContentResolver()
                    .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IOException("Could not create the file in Downloads");
            }
            try (OutputStream os = context.getContentResolver().openOutputStream(uri)) {
                copy(file, os);
            }
            return uri.toString();
        }
        final File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "ASTG");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Could not create the ASTG folder");
        }
        final File target = new File(dir, displayName);
        try (OutputStream os = new FileOutputStream(target)) {
            copy(file, os);
        }
        return target.getAbsolutePath();
    }

    private static void copy(final File file, final OutputStream os) throws IOException {
        if (os == null) {
            throw new IOException("Could not open the output file");
        }
        try (InputStream is = new FileInputStream(file)) {
            final byte[] buffer = new byte[64 * 1024];
            int n;
            while ((n = is.read(buffer)) != -1) {
                os.write(buffer, 0, n);
            }
        }
    }
}
