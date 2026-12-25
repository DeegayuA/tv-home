package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * What plays on this TV now, in whatever app, and where in it we are. An app tells Android what it plays, for the play
 * button of the remote (a media session), and Android passes it on to an app that may see the notifications. Here that
 * is GuardRevival, which reads none of them. Nothing runs by itself: Android calls when an app says something new.
 *
 * All methods are for the main thread.
 */
final class NowPlaying {
    /** A new video arrives in pieces: that it plays, then its title. They are told together, after this time. */
    private static final long TOGETHER_MS = 150L;
    /** Further than this from the reckoned position is a jump, and not only an app that is a little late. */
    private static final long JUMP_MS = 700L;
    /** Lengths that differ by less belong to the same video: apps and pages round them. */
    static final long SAME_LENGTH_MS = 3_000L;
    private static final int ART_PIXELS = 96;

    /** One video or song, as its app has described it last. */
    static final class Track {
        final String pkg, title, artist;
        /** 0 when the app does not say it, as for live television. */
        final long durationMs;
        final boolean playing;
        /** How fast it plays, 1 is normal. */
        final float speed;
        /** The cover, small and in normal memory, or null. It often arrives a moment after the title. */
        final Bitmap art;
        private final long position, updated;

        Track(String pkg, String title, String artist, long durationMs, boolean playing, float speed, long position,
              long updated, Bitmap art) {
            this.pkg = pkg;
            this.title = title;
            this.artist = artist;
            this.durationMs = Math.max(0, durationMs);
            this.playing = playing;
            this.speed = speed;
            this.position = position;
            this.updated = updated;
            this.art = art;
        }

        /** Where it is now. Apps only say it when something happens, so the time since then is added. */
        long positionMs() {
            return positionMs(SystemClock.elapsedRealtime());
        }

        long positionMs(long now) {
            long at = playing ? position + (long) ((now - updated) * speed) : position;
            return Math.max(0, durationMs > 0 ? Math.min(at, durationMs) : at);
        }

        /** Nothing has happened since that one, only time has passed. */
        boolean goesOnFrom(Track before, long now) {
            return before != null && pkg.equals(before.pkg) && title.equals(before.title) && artist.equals(before.artist)
                    && playing == before.playing && speed == before.speed
                    && Math.abs(durationMs - before.durationMs) < SAME_LENGTH_MS
                    && Math.abs(positionMs(now) - before.positionMs(now)) < JUMP_MS
                    && (art == before.art || art != null && before.art != null && art.sameAs(before.art));
        }

        /** Of several apps the one that plays, else one that is paused; of equals the one that spoke last. */
        static Track best(List<Track> tracks) {
            Track best = null;
            for (Track t : tracks) {
                if (best == null || (t.playing == best.playing ? t.updated > best.updated : t.playing)) best = t;
            }
            return best;
        }
    }

    /** One app that has something to play. */
    private final class Session extends MediaController.Callback {
        final MediaController app;
        private PlaybackState state;
        private String title, artist;
        private long durationMs;
        private Bitmap art;

        Session(MediaController app) {
            this.app = app;
            app.registerCallback(this);
            state = app.getPlaybackState();
            describe(app.getMetadata());
        }

        @Override public void onPlaybackStateChanged(PlaybackState now) {
            state = now;
            tellSoon();
        }

        @Override public void onMetadataChanged(MediaMetadata now) {
            describe(now);
            tellSoon();
        }

        private void describe(MediaMetadata about) {
            title = text(about, MediaMetadata.METADATA_KEY_TITLE);
            if (title.isEmpty()) title = text(about, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            artist = text(about, MediaMetadata.METADATA_KEY_ARTIST);
            durationMs = about == null ? 0 : about.getLong(MediaMetadata.METADATA_KEY_DURATION);
            art = small(about == null ? null : about.getDescription().getIconBitmap());
        }

        /** null when nothing is on: it was stopped, or the app is only ready for a phone to play through it. */
        Track track() {
            int now = state == null ? PlaybackState.STATE_NONE : state.getState();
            boolean playing = now == PlaybackState.STATE_PLAYING;
            if (now == PlaybackState.STATE_NONE || now == PlaybackState.STATE_STOPPED || now == PlaybackState.STATE_ERROR
                    || !playing && title.isEmpty()) return null;
            long updated = state.getLastPositionUpdateTime();
            return new Track(app.getPackageName(), title, artist, durationMs, playing, state.getPlaybackSpeed(),
                    state.getPosition(), updated > 0 ? updated : SystemClock.elapsedRealtime(), art);
        }
    }

    private final MediaSessionManager manager;
    private final ComponentName helper;
    private final Consumer<Track> changed;
    private final Handler main = new Handler(Looper.getMainLooper(), message -> {
        tell();
        return true;
    });
    private final MediaSessionManager.OnActiveSessionsChangedListener apps = this::listenTo;
    private final List<Session> sessions = new ArrayList<>();
    private Track told;

    /**
     * @param changed runs on the main thread when something else plays, when it is paused or goes on, after a jump, and
     *                when the cover has arrived; not while it simply plays. null: nothing plays any more.
     */
    NowPlaying(Context ctx, Consumer<Track> changed) {
        manager = ctx.getApplicationContext().getSystemService(MediaSessionManager.class);
        helper = helper(ctx);
        this.changed = changed;
    }

    /** Whether the installer or the set-up page has let the helper see the notifications. Without that Android does not
     *  say what plays. */
    static boolean allowed(Context ctx) {
        try {   // Android 8.0 has no other question for it
            ctx.getSystemService(MediaSessionManager.class).getActiveSessions(helper(ctx));
            return true;
        } catch (SecurityException notAllowed) {
            return false;
        }
    }

    private static ComponentName helper(Context ctx) {
        return new ComponentName(ctx, GuardRevival.class);
    }

    /** Tells what plays already, if anything does, and from then on every change. */
    void start() {
        try {
            manager.addOnActiveSessionsChangedListener(apps, helper);
            listenTo(manager.getActiveSessions(helper));
        } catch (SecurityException notAllowed) {   // see allowed()
        }
    }

    void stop() {
        manager.removeOnActiveSessionsChangedListener(apps);
        listenTo(null);
        main.removeMessages(0);
        told = null;
    }

    private void listenTo(List<MediaController> now) {
        for (Session s : sessions) s.app.unregisterCallback(s);
        sessions.clear();
        if (now != null) for (MediaController app : now) sessions.add(new Session(app));
        tellSoon();
    }

    private void tellSoon() {
        if (!main.hasMessages(0)) main.sendEmptyMessageDelayed(0, TOGETHER_MS);
    }

    private void tell() {
        List<Track> tracks = new ArrayList<>();
        for (Session s : sessions) {
            Track track = s.track();
            if (track != null) tracks.add(track);
        }
        Track now = Track.best(tracks);
        if (now == null ? told == null : now.goesOnFrom(told, SystemClock.elapsedRealtime())) return;
        told = now;
        changed.accept(now);
    }

    private static String text(MediaMetadata about, String key) {
        String text = about == null ? null : about.getString(key);
        return text == null ? "" : text;
    }

    /** A copy of its own: the app's picture can have millions of pixels, or live in the graphics memory. */
    private static Bitmap small(Bitmap art) {
        if (art == null) return null;
        float scale = Math.min(1f, (float) ART_PIXELS / Math.max(art.getWidth(), art.getHeight()));
        return Bitmap.createScaledBitmap(art, Math.max(1, Math.round(art.getWidth() * scale)),
                Math.max(1, Math.round(art.getHeight() * scale)), true).copy(Bitmap.Config.ARGB_8888, false);
    }
}
