package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

/**
 * A YouTube video in YouTube's own player, but on a page of this app. Nobody can see the picture of YouTube's app: it
 * only gives small pictures, one for every few seconds of a video (TubeColours). Here the window belongs to this app, so
 * the lights behind the TV see every moment of it (LofiVideo.watch).
 *
 * Info, held on a video in YouTube's app, leads here and to the same second (Watching.real). Back, or Info held again,
 * leads back. What it costs: the picture has no HDR and at most 1080p, YouTube may show advertisements, as nobody is
 * signed in here, and some videos play in YouTube's app only.
 */
public class TubeActivity extends Activity {
    /** The video's id, its title, and where it begins in ms. */
    static final String ID = "id", TITLE = "title", AT = "at";
    /** The page that is on the screen, and the one that waits under the screen saver or in standby; or null. */
    static TubeActivity shown, waits;

    private static final int STEP_SECONDS = 10;
    private static final long BAR_MS = 4_000L;
    /** Several presses make one jump. What the player says about its time until it is there is old. */
    private static final long JUMP_MS = 350L, DEAF_MS = 1_500L;

    private LofiVideo video;
    private View bar, line;
    private TextView time;
    private String id, title;
    /** Where the video is and how long it is, in seconds. 0: it has not said so yet. */
    private float at, length;
    private long deafUntil;
    /** over: it has waited, and the video goes on in YouTube's app. */
    private boolean plays, over;
    private final Runnable jump = () -> video.order("seek " + at), hide = () -> bar.animate().alpha(0).setDuration(600L);

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        id = String.valueOf(getIntent().getStringExtra(ID));
        title = getIntent().getStringExtra(TITLE);
        if (!id.matches("[\\w-]{11}")) {
            finish();
            return;
        }
        if (state != null) {   // the TV had ended this app while the page waited
            at = state.getFloat(AT);
            over = true;
            return;
        }
        setContentView(R.layout.activity_tube);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE);
        bar = findViewById(R.id.tubeBar);
        line = findViewById(R.id.tubeLine);
        line.setPivotX(0);
        time = findViewById(R.id.tubeTime);
        this.<TextView>findViewById(R.id.tubeTitle).setText(title);
        video = new LofiVideo(this, getWindow(), colours -> {   // not once another app comes: that one has colours of its own
            if (shown == this) Lights.of(this).scene(colours);
        }, () -> { }, this::refused);
        ViewGroup root = findViewById(R.id.tubeRoot);
        root.addView(video, 0);
        // A screen reader and Switch Access take OK themselves and need something to press: the page is one button.
        setTitle(title);
        root.setContentDescription(title);
        root.setOnClickListener(v -> video.order(plays ? "pause" : "play"));
        root.setDefaultFocusHighlightEnabled(false);
        video.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        long from = Math.max(0, getIntent().getLongExtra(AT, 0));
        at = from / 1000f;
        tick();
        video.watch(id, from, this::hear);
    }

    @Override
    protected void onResume() {
        super.onResume();
        shown = this;
        handOver();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        handOver();
    }

    /** Only with the screen to itself: the app whose button woke the TV may have come first, and then this page just ends.
     *  So it does when Home or normal television comes in a moment: YouTube's app opens in two steps, and the second one
     *  would go over them. */
    private void handOver() {
        if (!over || !hasWindowFocus()) return;
        if (HomeKeyService.comesByItself()) finish();
        else back();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putFloat(AT, at);   // in seconds, unlike the one in the intent
    }

    @Override
    protected void onPause() {
        if (shown == this) shown = null;   // here, as what comes next asks before this page has stopped
        super.onPause();
    }

    /** The video ends, and gives its memory back. Behind Home and other apps nothing else is left either; under the screen
     *  saver and in standby the page waits, as only it knows the second: YouTube's app stands where Info was held. */
    @Override
    protected void onStop() {
        super.onStop();
        if (video != null) video.stop();
        if (HomeKeyService.dreams() || !getSystemService(PowerManager.class).isInteractive()) waits = this;
        else finish();
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        waits = null;
        over = true;
    }

    @Override
    protected void onDestroy() {
        if (waits == this) waits = null;
        super.onDestroy();
    }

    /** What the page says about the player (lofi_player.html). */
    private void hear(String word) {
        String[] parts = word.split(" ");
        if (parts[0].equals("time")) {
            if (parts.length < 3 || SystemClock.uptimeMillis() < deafUntil) return;
            float now = Float.parseFloat(parts[1]), whole = Float.parseFloat(parts[2]);
            if (plays && now > at - STEP_SECONDS) at = now;   // else it still loads (0), or this is an advertisement's own time
            length = whole > 0 ? Math.max(whole, at) : 0;     // of a live stream the page knows only how long it was
            tick();
        } else if (word.equals("state 0")) {   // the end: YouTube's app has the next one
            back();
        } else if (word.equals("state 1") || word.equals("state 2")) {
            plays = word.equals("state 1");
            bar.setKeepScreenOn(plays);   // paused for long: the screen saver may come
            showBar();
        }
    }

    private void refused() {
        Toast.makeText(this, R.string.tube_refused, Toast.LENGTH_LONG).show();
        if (length > 0) back();   // it has played here, and the internet has gone: on from this second
        else finish();            // YouTube's app is below, where it was
    }

    /** Goes on in YouTube's app, at the same second. */
    void back() {
        if (isFinishing()) return;
        Intent there = Shelf.play(this, id, title == null ? "" : title);
        there.setData(Uri.parse(there.getDataString() + "&t=" + (int) at + "s"));
        try {
            startActivity(there);
        } catch (ActivityNotFoundException nothingPlaysIt) {   // then only this page closes
        }
        finish();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        back();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (video == null) return super.dispatchKeyEvent(event);
        boolean press = event.getAction() == KeyEvent.ACTION_DOWN, first = press && event.getRepeatCount() == 0;
        boolean step = press && event.getRepeatCount() % 5 == 0;   // held, some TVs say it 20 times a second
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (first) video.order(plays ? "pause" : "play");
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (first) video.order("play");
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_STOP:
                if (first) video.order("pause");
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                if (step) jump(-STEP_SECONDS);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (step) jump(STEP_SECONDS);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (first) showBar();
                return true;
            case KeyEvent.KEYCODE_INFO:   // twice or held, see HomeKeyService
                return true;
            default:
                return super.dispatchKeyEvent(event);
        }
    }

    private void jump(int seconds) {
        if (length <= 0) return;
        at = Math.max(0, Math.min(length - 1, at + seconds));
        deafUntil = SystemClock.uptimeMillis() + DEAF_MS;
        bar.removeCallbacks(jump);
        bar.postDelayed(jump, JUMP_MS);
        tick();
        showBar();
    }

    private void tick() {
        time.setText(length <= 0 ? DateUtils.formatElapsedTime((long) at) : getString(R.string.tube_time,
                DateUtils.formatElapsedTime((long) at), DateUtils.formatElapsedTime((long) length)));
        line.setScaleX(length <= 0 ? 0 : Math.min(1, at / length));
    }

    /** It stays until the video plays, and while it is paused. */
    private void showBar() {
        bar.animate().alpha(1).setDuration(200L);
        bar.removeCallbacks(hide);
        if (plays) bar.postDelayed(hide, BAR_MS);
    }
}
