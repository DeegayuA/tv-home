package com.gathin.tvhome;

import android.content.SharedPreferences;
import android.service.dreams.DreamService;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Arrays;

/**
 * Screensaver "Lofi": calm pictures (AmbientView) with a small clock, quiet sounds for those who want them
 * (AmbientSound), and the lights behind the TV in the colours of the picture. The remote changes the scene and the
 * sound, and both are remembered.
 */
public class LofiDream extends DreamService {
    /** In the launcher settings: a scene, or all of them one after the other; and what there is to hear. */
    static final String SCENE_KEY = "saver_scene", SOUND_KEY = "saver_sound", ALL = "all";
    static final String[] SCENES = {"rain", "sea", "lanterns", "fire", ALL}, SOUNDS = {"off", "nature", "music"};
    private static final int[] SCENE_NAMES = {R.string.lofi_rain, R.string.lofi_sea, R.string.lofi_lanterns,
            R.string.lofi_fire, R.string.lofi_all};
    private static final int[] SOUND_NAMES = {R.string.lofi_off, R.string.lofi_nature, R.string.lofi_music};
    private static final long BAR_MS = 5_000L, MINUTE_MS = 60_000L;
    /** With "all": how long each scene stays. */
    private static final int SCENE_MINUTES = 5;
    private static final int CLOCK_MOVES_DP = 24;

    private SharedPreferences settings;
    private AmbientView picture;
    private AmbientSound sounds;
    private ClockRefresh refresh;
    private View clock, bar;
    /** The chosen scene (or "all") and sound, and the scene on the screen, by number. */
    private int scene, sound, shown;
    private int minutes, pressed;
    private final Runnable minute = this::everyMinute, hide = () -> bar.animate().alpha(0f).setDuration(600L);

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // the theme's locale, as ClockActivity
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(true);   // the buttons have a use here, see dispatchKeyEvent
        setFullscreen(true);
        setContentView(R.layout.dream_lofi);
        View root = getWindow().getDecorView();
        ClockFormat.apply(root, Config.load(this).clockFormat);
        refresh = new ClockRefresh(root);
        clock = findViewById(R.id.lofiClock);
        bar = findViewById(R.id.lofiBar);
        picture = findViewById(R.id.lofiPicture);
        picture.setColours(Lights.of(this)::home);
        sounds = new AmbientSound(this);
        settings = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        scene = Math.max(0, Arrays.asList(SCENES).indexOf(settings.getString(SCENE_KEY, "rain")));
        sound = Math.max(0, Arrays.asList(SOUNDS).indexOf(settings.getString(SOUND_KEY, "off")));
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        refresh.start();
        picture.start();
        clock.postDelayed(minute, MINUTE_MS);
        play();
        showBar();
    }

    @Override
    public void onDreamingStopped() {
        stop();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        if (picture != null) stop();
        super.onDetachedFromWindow();
    }

    private void stop() {
        clock.removeCallbacks(minute);
        bar.removeCallbacks(hide);
        refresh.stop();
        picture.stop();
        sounds.stop();
    }

    /** Left and Right: another scene. OK, Play/Pause and Mute: another sound. Any other button ends it. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        boolean press = event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0;
        switch (key) {
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                return super.dispatchKeyEvent(event);
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (press) {
                    scene = next(scene, key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1, SCENES.length);
                    settings.edit().putString(SCENE_KEY, SCENES[scene]).apply();
                    minutes = 0;
                    play();
                    showBar();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_MUTE:
                if (press) {
                    sound = next(sound, 1, SOUNDS.length);
                    settings.edit().putString(SOUND_KEY, SOUNDS[sound]).apply();
                    play();
                    showBar();
                }
                return true;
            default:
                // Only when it is let go: what lies below would act on it otherwise. And only when it was pressed
                // here: the button that started the screensaver is let go here too.
                if (press) pressed = key;
                else if (event.getAction() == KeyEvent.ACTION_UP && pressed == key) wakeUp();
                return true;
        }
    }

    private void play() {
        if (scene < AmbientView.SCENES.length) shown = scene;
        String name = AmbientView.SCENES[shown];
        picture.setScene(name);
        if (sound == 0) sounds.stop();
        else sounds.play(name, SOUNDS[sound]);
    }

    private void showBar() {
        this.<ImageView>findViewById(R.id.lofiSoundIcon)
                .setImageResource(sound == 0 ? R.drawable.ic_sound_off : R.drawable.ic_sound_on);
        this.<TextView>findViewById(R.id.lofiSound).setText(SOUND_NAMES[sound]);
        this.<TextView>findViewById(R.id.lofiScene).setText(SCENE_NAMES[scene]);
        bar.animate().alpha(1f).setDuration(200L);
        bar.removeCallbacks(hide);
        bar.postDelayed(hide, BAR_MS);
    }

    private void everyMinute() {
        clock.postDelayed(minute, MINUTE_MS);
        // A clock that stands in one place for hours can leave its shadow on the screen.
        float dp = CLOCK_MOVES_DP * clock.getResources().getDisplayMetrics().density;
        clock.animate().translationX((float) Math.random() * dp).translationY((float) Math.random() * dp).setDuration(2_000L);
        if (SCENES[scene].equals(ALL) && ++minutes % SCENE_MINUTES == 0) {
            shown = next(shown, 1, AmbientView.SCENES.length);
            play();
        }
    }

    /** The place after (1) or before (-1) this one; behind the last comes the first. */
    static int next(int place, int by, int count) {
        return Math.floorMod(place + by, count);
    }
}
