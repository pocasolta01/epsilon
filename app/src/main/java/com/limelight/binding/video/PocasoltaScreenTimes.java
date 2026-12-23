package com.limelight.binding.video;

import android.annotation.TargetApi;
import android.hardware.SyncFence;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.view.SurfaceControl;
import android.view.SurfaceView;

import com.limelight.LimeLog;

import java.util.ArrayDeque;

/**
 * When each frame really reached the screen (Android 15+).
 *
 * MediaCodec's OnFrameRenderedListener can't be used for this: unless a system setting that is off by default is on
 * (media_native/render_metrics_enabled), it repeats the time the frame was released with, at once, also for frames
 * that a newer one replaced before the screen drew them (CCodecBufferChannel::renderOutputBuffer).
 *
 * Here an empty transaction travels with every frame. The system answers with the moment it took it (latch) and a fence
 * that opens when that picture was on the screen. Frames that share one moment: only the last was seen.
 */
@TargetApi(35)
final class PocasoltaScreenTimes {
    interface Listener {
        /** In order. ptsUs: the frame; presentNs: System.nanoTime()'s clock. */
        void onScreen(long ptsUs, long presentNs);
    }

    private static final class Waiting {
        final long ptsUs;
        final SyncFence fence;

        Waiting(long ptsUs, SyncFence fence) {
            this.ptsUs = ptsUs;
            this.fence = fence;
        }
    }

    private static final int MAX_WAITING = 32;

    private final SurfaceView view;
    private final Listener listener;
    private final HandlerThread thread = new HandlerThread("Video - Screen times", Process.THREAD_PRIORITY_DEFAULT);
    private final Handler handler;
    private final ArrayDeque<Waiting> waiting = new ArrayDeque<>();   // handler thread only
    private volatile boolean broken;

    /** null = this Android can't tell. */
    static PocasoltaScreenTimes create(SurfaceView view, Listener listener) {
        return Build.VERSION.SDK_INT >= 35 && view != null ? new PocasoltaScreenTimes(view, listener) : null;
    }

    private PocasoltaScreenTimes(SurfaceView view, Listener listener) {
        this.view = view;
        this.listener = listener;
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    /** Renderer thread, right before the frame is released to the screen. */
    void beforeRelease(long ptsUs) {
        if (broken) {
            return;
        }
        try {
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            t.addTransactionCompletedListener(handler::post, stats -> onTaken(ptsUs, stats.getPresentFence()));
            view.applyTransactionToFrame(t);
        } catch (RuntimeException e) {   // the surface is going away
            broken = true;
            LimeLog.info("No screen times: " + e);
        }
    }

    private void onTaken(long ptsUs, SyncFence fence) {
        waiting.add(new Waiting(ptsUs, fence));
        // This picture isn't on the screen yet, the ones before it usually are
        while (!waiting.isEmpty()) {
            Waiting w = waiting.peek();
            long t = w.fence.isValid() ? w.fence.getSignalTime() : SyncFence.SIGNAL_TIME_INVALID;
            if (t == SyncFence.SIGNAL_TIME_PENDING && waiting.size() <= MAX_WAITING) {
                break;
            }
            waiting.poll();
            w.fence.close();
            if (t != SyncFence.SIGNAL_TIME_INVALID && t != SyncFence.SIGNAL_TIME_PENDING) {
                listener.onScreen(w.ptsUs, t);
            }
        }
    }

    void stop() {
        broken = true;
        handler.post(() -> {
            while (!waiting.isEmpty()) {
                waiting.poll().fence.close();
            }
        });
        thread.quitSafely();
    }
}
