package com.lumacontrol.filtro;

import android.content.Context;
import android.net.Uri;
import android.os.*;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.effect.Presentation;
import androidx.media3.transformer.*;
import com.google.common.collect.ImmutableList;
import java.io.File;
import java.util.concurrent.*;

/** Re-encodes a video to 720p H.264 before saving it (much lighter in Google Photos). Null if it fails → original is saved. */
class Compress {
    static File to720(Context c, Uri src) {
        File out = new File(c.getCacheDir(), "c_" + System.nanoTime() + ".mp4");
        HandlerThread ht = new HandlerThread("compress"); ht.start();
        CountDownLatch done = new CountDownLatch(1); boolean[] ok = {false};
        new Handler(ht.getLooper()).post(() -> {
            try {
                Transformer t = new Transformer.Builder(c).setLooper(ht.getLooper()).setVideoMimeType(MimeTypes.VIDEO_H264)
                    .addListener(new Transformer.Listener() {
                        @Override public void onCompleted(Composition comp, ExportResult r) { ok[0] = true; done.countDown(); }
                        @Override public void onError(Composition comp, ExportResult r, ExportException e) { done.countDown(); }
                    }).build();
                EditedMediaItem emi = new EditedMediaItem.Builder(MediaItem.fromUri(src))
                    .setEffects(new Effects(ImmutableList.of(), ImmutableList.of(Presentation.createForHeight(720)))).build();
                t.start(emi, out.getAbsolutePath());
            } catch (Exception e) { done.countDown(); }
        });
        try { done.await(10, TimeUnit.MINUTES); } catch (InterruptedException ignored) {}
        ht.quitSafely();
        if (ok[0] && out.length() > 0) return out;
        out.delete(); return null;
    }
}
