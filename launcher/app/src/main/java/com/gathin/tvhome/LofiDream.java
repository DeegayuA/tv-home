package com.gathin.tvhome;

import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.service.dreams.DreamService;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Arrays;

/**
 * Screensaver "Lofi": calm pictures (AmbientView) or lofi videos (LofiVideo) with a small clock, quiet sounds for those
 * who want them (AmbientSound), and the lights behind the TV in the colours of the picture. The remote changes the scene
 * and the sound, and both are remembered; the rest is chosen on a page of its own (SaverSettingsActivity).
 */
public class LofiDream extends DreamService {
    /** In the launcher settings: a scene, or all the drawn ones one after the other; and what there is to hear. */
    static final String SCENE_KEY = "saver_scene", SOUND_KEY = "saver_sound", VIDEO = "video", ALL = "all", WEATHER = "weather",
            SONGS = "songs";
    /** The drawn ones, the kinds of videos (VIDEOS), all videos, the songs that were played on this TV (Songs), all drawn ones. */
    static final String[] SCENES = {"rain", "sea", "lanterns", "fire", WEATHER, VIDEO, "colours", "calm", "oled", "nature", "city", "drive", "ocean", "space",
            "fireplace", "cartoon", "videos", SONGS, ALL}, SOUNDS = {"off", "nature", "music"};
    static final int[] SCENE_NAMES = {R.string.lofi_rain, R.string.lofi_sea, R.string.lofi_lanterns,
            R.string.lofi_fire, R.string.lofi_weather, R.string.lofivideo_name, R.string.lofivideo_colours, R.string.lofivideo_calm,
            R.string.lofivideo_oled, R.string.lofivideo_nature, R.string.lofivideo_city,
            R.string.lofivideo_drive, R.string.lofivideo_ocean, R.string.lofivideo_space, R.string.lofivideo_fireplace,
            R.string.lofivideo_cartoon, R.string.lofivideo_all, R.string.songs_name, R.string.lofi_all};
    /** The videos of each kind, in the order of SCENES from VIDEO on. */
    private static final int[][] VIDEOS = {{R.array.lofi_videos}, {R.array.colour_videos},
            {R.array.nature_videos, R.array.ocean_videos, R.array.space_videos, R.array.fireplace_videos}, {R.array.oled_videos},
            {R.array.nature_videos}, {R.array.city_videos}, {R.array.drive_videos}, {R.array.ocean_videos},
            {R.array.space_videos}, {R.array.fireplace_videos}, {R.array.cartoon_videos}};
    static final int[] SOUND_NAMES = {R.string.lofi_off, R.string.lofi_nature, R.string.lofi_music};
    /** How bright the picture is, in percent; and 0: clock, weather and date, 1: only the clock, 2: neither. */
    static final String BRIGHTNESS_KEY = "saver_brightness", CLOCK_KEY = "saver_clock";
    static final int[] BRIGHTNESS = {100, 80, 60, 40, 25};

    private Show show;
    private int[] colours;   // of Home, from before

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // the theme's locale, as ClockActivity
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(true);   // the buttons have a use here, see Show.key
        setFullscreen(true);
        setContentView(R.layout.dream_lofi);
        colours = Lights.of(this).colours();
        show = new Show(getWindow(), this::wakeUp);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        show.start();
    }

    @Override
    public void onDreamingStopped() {
        show.stop();
        Lights.of(this).restore(colours);
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        if (show != null) show.stop();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return show != null && show.key(event) || super.dispatchKeyEvent(event);
    }

    static float brightness(SharedPreferences settings) {
        return Math.max(25, Math.min(100, settings.getInt(BRIGHTNESS_KEY, 100))) / 100f;
    }

    /** The lights see a copy of the picture from below the veil: it gets as dark as the screen. */
    static void dim(Bitmap seen, float brightness) {
        if (brightness < 1) new Canvas(seen).drawColor(Color.argb(Math.round(255 * (1 - brightness)), 0, 0, 0));
    }

    /** The first video of a kind (its id at YouTube), or null for a drawn scene. Of the lofi videos where the kind has no
     *  list of its own. */
    static String example(Resources resources, String scene) {
        int kind = Arrays.asList(SCENES).indexOf(scene) - AmbientView.SCENES.length;
        if (kind < 0 || scene.equals(ALL)) return null;
        return resources.getStringArray(VIDEOS[kind < VIDEOS.length ? kind : 0][0])[0].split("\\|", 2)[0];
    }

    /** The place after (1) or before (-1) this one; behind the last comes the first. */
    static int next(int place, int by, int count) {
        return Math.floorMod(place + by, count);
    }

    /** What the screensaver and SaverActivity share: everything in dream_lofi.xml. For the main thread. */
    static final class Show {
        /** Which sound comes back when it is switched on again. */
        private static final String LAST_SOUND_KEY = "saver_sound_last";
        private static final long BAR_MS = 5_000L, MINUTE_MS = 60_000L, STEADY_MS = 2_000L;
        /** The sound of a video has ended by then. AmbientSound would take it for another app's, and stay silent. */
        private static final long QUIET_MS = 1_500L;
        /** With "all": how long each scene stays. Also how often a video that did not play is tried again. */
        private static final int SCENE_MINUTES = 5;
        /** With the data saver "for half an hour": how long videos play. */
        private static final int DATA_MINUTES = 30;
        private static final int CLOCK_MOVES_DP = 24;
        /** What stands still in a drawn picture (the moon) wanders by this part of the screen. A video fills the screen to
         *  its edges and changes by itself (LofiVideo). */
        private static final float PICTURE_MOVES = 0.05f;

        private final Window window;
        private final ViewGroup root;
        private final Runnable leave;
        private final SharedPreferences settings;
        private final Lights lights;
        private final AmbientView picture;
        private final AmbientSound sounds;
        private final ClockRefresh refresh;
        private final View clock, bar;
        private final TextView name;
        private final Runnable minute = this::everyMinute, hear = this::hear, hide = this::hideBar, look = this::everyLook;
        private TvLight.Steady steady;
        /** null: a drawn scene is all there is, because it was chosen or because no video plays. */
        private LofiVideo video;
        /** The chosen scene (or "all") and sound, and the drawn scene that is shown last, by number. */
        private int scene, sound, lastSound, shown;
        private int minutes, pressed, watched;
        /** When OK went down: held for RemoteKeys.HOLD_MS it gives a bookmark. Not getDownTime: over HDMI-CEC every repeat
         *  has its own. */
        private long pressedAt;
        /** drawing: AmbientView runs. missing: the videos were chosen, and none plays. */
        private boolean running, drawing, missing;
        private boolean told;
        /** The sound is on only because songs play, and nobody has chosen it. */
        private boolean forced;
        private final TextView weather;

        /** @param leave closes the screen saver */
        Show(Window window, Runnable leave) {
            this.window = window;
            this.leave = leave;
            root = window.getDecorView().findViewById(R.id.lofiRoot);
            settings = root.getContext().getSharedPreferences(Config.SETTINGS_NAME, android.content.Context.MODE_PRIVATE);
            ClockFormat.apply(root, Config.load(root.getContext()).clockFormat);
            refresh = new ClockRefresh(root);
            clock = root.findViewById(R.id.lofiCorner);
            weather = root.findViewById(R.id.lofiWeather);
            bar = root.findViewById(R.id.lofiBar);
            name = root.findViewById(R.id.lofiScene);
            lights = Lights.of(root.getContext());
            picture = root.findViewById(R.id.lofiPicture);
            picture.setColours(this::tell);
            picture.setScaleX(1 + PICTURE_MOVES);
            picture.setScaleY(1 + PICTURE_MOVES);
            float brightness = brightness(settings);
            picture.setBrightness(brightness);
            View veil = root.findViewById(R.id.lofiVeil);
            veil.setAlpha(1 - brightness);
            veil.setVisibility(brightness < 1 ? View.VISIBLE : View.GONE);
            if (settings.getInt(CLOCK_KEY, 0) == 2) clock.setVisibility(View.GONE);
            if (settings.getInt(CLOCK_KEY, 0) == 0) root.findViewById(R.id.lofiDate).setVisibility(View.VISIBLE);
            sounds = new AmbientSound(root.getContext());
            scene = Math.max(0, Arrays.asList(SCENES).indexOf(settings.getString(SCENE_KEY, "rain")));
            sound = Math.max(0, Arrays.asList(SOUNDS).indexOf(settings.getString(SOUND_KEY, "off")));
            if (SCENES[scene].equals(WEATHER) && !settings.contains(SOUND_KEY)) sound = SOUNDS.length - 1;   // music
            lastSound = sound > 0 ? sound
                    : Math.max(1, Arrays.asList(SOUNDS).indexOf(settings.getString(LAST_SOUND_KEY, "nature")));
        }

        void start() {
            if (running) return;
            running = true;
            told = false;
            showWeather();
            lights.saver(true);
            refresh.start();
            clock.postDelayed(minute, MINUTE_MS);
            steady = new TvLight.Steady();
            everyLook();
            play();
            showBar();
        }

        /** Gives everything back. Safe at any moment, and twice. */
        void stop() {
            if (!running) return;
            running = false;
            lights.saver(false);
            clock.removeCallbacks(minute);
            clock.removeCallbacks(look);
            clock.removeCallbacks(hear);
            bar.removeCallbacks(hide);
            refresh.stop();
            closeVideo();
            hidePicture();
            sounds.stop();
        }

        /**
         * Left and Right: another scene. Up and Down: another video or another sound. OK, Play/Pause and Mute: sound on
         * or off. OK held on a video from YouTube: its bookmark. Any other button ends it. false: the button is not for
         * the screen saver.
         */
        boolean key(KeyEvent event) {
            int key = event.getKeyCode();
            boolean press = event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0;
            switch (key) {
                case KeyEvent.KEYCODE_VOLUME_UP:
                case KeyEvent.KEYCODE_VOLUME_DOWN:
                    return false;
                case KeyEvent.KEYCODE_INFO:   // twice: the lights, see HomeKeyService
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (press && running) {
                        scene = next(scene, key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1, SCENES.length);
                        settings.edit().putString(SCENE_KEY, SCENES[scene]).apply();
                        play();
                        showBar();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (press && running) {
                        if (!videos()) setSound(next(lastSound - 1, 1, SOUNDS.length - 1) + 1);
                        else if (video == null) openVideo();   // perhaps one plays now
                        else video.next(key == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                        showBar();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    // Held: the bookmark. Let go before that: the sound, as with the buttons below. Only an OK that went
                    // down here counts: the one that started the screen saver is let go here too.
                    if (press) {
                        pressed = key;
                        pressedAt = event.getEventTime();
                    } else if (pressed == key && running) {
                        boolean held = event.getEventTime() - pressedAt >= RemoteKeys.HOLD_MS;
                        if (event.getAction() != KeyEvent.ACTION_UP && !held) return true;
                        pressed = 0;   // one hold is one bookmark, and letting go after it changes nothing more
                        if (held && video != null && video.likes()) video.like();
                        else setSound(sound == 0 ? lastSound : 0);
                        showBar();
                    }
                    return true;
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                case KeyEvent.KEYCODE_MEDIA_PLAY:
                case KeyEvent.KEYCODE_MEDIA_PAUSE:
                case KeyEvent.KEYCODE_VOLUME_MUTE:
                case KeyEvent.KEYCODE_MUTE:
                    if (press && running) {
                        setSound(sound == 0 ? lastSound : 0);
                        showBar();
                    }
                    return true;
                default:
                    // Only when it is let go: what lies below would act on it otherwise. And only when it was pressed
                    // here: the button that started the screensaver is let go here too.
                    if (press) pressed = key;
                    else if (event.getAction() == KeyEvent.ACTION_UP && pressed == key) leave.run();
                    return true;
            }
        }

        private boolean videos() {
            return scene >= AmbientView.SCENES.length && !SCENES[scene].equals(ALL);
        }

        /** "Your songs" is chosen, and there are some. With none it is what the lofi videos are. */
        private boolean songs() {
            return SCENES[scene].equals(SONGS) && Songs.list(root.getContext()).length > 0;
        }

        /** Shows the chosen scene. */
        private void play() {
            minutes = 0;
            missing = false;
            // Songs are there to be heard, whatever is chosen for the other scenes. OK silences them as it does everything.
            // That is not saved: the other scenes are as loud as before.
            boolean songs = songs();
            if (songs && sound == 0) {
                sound = lastSound;
                forced = true;
            } else if (!songs && forced) {
                sound = 0;
                forced = false;
            }
            if (video != null) video.sound(sound != 0);   // the player stays for the next kind, and would stay as it was
            if (videos()) {
                clock.removeCallbacks(hear);
                sounds.stop();
                openVideo();
                return;
            }
            if (scene < AmbientView.SCENES.length) shown = scene;
            draw();
        }

        // ---- the drawn scenes ---------------------------------------------------------------------

        private void draw() {
            boolean loud = video != null;
            closeVideo();
            showPicture();
            clock.removeCallbacks(hear);
            clock.postDelayed(hear, loud ? QUIET_MS : 0);
        }

        private void showPicture() {
            picture.setScene(AmbientView.SCENES[shown]);
            if (drawing) return;
            drawing = true;
            picture.setVisibility(View.VISIBLE);
            picture.start();
        }

        /** The graphics chip and its memory are for the video, or for what comes after the screen saver. */
        private void hidePicture() {
            if (!drawing) return;
            drawing = false;
            picture.stop();
            picture.setVisibility(View.GONE);
        }

        // ---- the videos ---------------------------------------------------------------------------

        /** A drawn scene stays until a video plays: neither a slow network nor none at all leaves the screen black. */
        private void openVideo() {
            watched = 0;
            int kind = scene - AmbientView.SCENES.length;
            if (SCENES[scene].equals(SONGS)) kind = songs() ? -1 : 0;
            if (kind >= 0 && forced) {   // the songs are gone: the lofi videos are as loud as somebody chose
                sound = 0;
                forced = false;
            }
            int[] lists = kind < 0 ? new int[]{LofiVideo.SONGS} : kind < VIDEOS.length ? VIDEOS[kind]
                    : Arrays.stream(VIDEOS).flatMapToInt(Arrays::stream).distinct().toArray();
            boolean own = kind == 0 || kind == VIDEOS.length;   // the owner's films are among the lofi videos
            if (video != null) {
                video.show(own, lists);
                return;
            }
            showPicture();
            video = new LofiVideo(root.getContext(), window, lights::home, this::videoPlays, this::noVideo);
            root.addView(video, root.indexOfChild(picture) + 1);
            video.start(sound != 0, own, lists);
        }

        /** Also when another video follows. */
        private void videoPlays() {
            missing = false;
            clock.removeCallbacks(hear);
            sounds.stop();
            hidePicture();
            setName();
            if (video != null) lights.song(video.title());   // another video gets another music effect
        }

        private void noVideo() {
            boolean known = missing;   // tried again, and still nothing: nobody has to read that every few minutes
            missing = true;
            minutes = 0;
            draw();
            if (!known) showBar();
        }

        private void closeVideo() {
            LofiVideo old = video;
            video = null;
            if (old == null) return;
            old.stop();
            root.removeView(old);
        }

        // ---- sound and bar ------------------------------------------------------------------------

        private void setSound(int now) {
            sound = now;
            forced = false;
            if (sound != 0) lastSound = sound;
            settings.edit().putString(SOUND_KEY, SOUNDS[sound]).putString(LAST_SOUND_KEY, SOUNDS[lastSound]).apply();
            clock.removeCallbacks(hear);
            hear();
        }

        private void hear() {
            if (video != null) video.sound(sound != 0);
            if (sound == 0) sounds.stop();
            else if (video == null && !forced) sounds.play(heard(), SOUNDS[sound]);   // forced is for the songs only
        }

        /** The weather sounds like the rain, or like a quiet evening. */
        private String heard() {
            String scene = AmbientView.SCENES[shown];
            return !scene.equals(WEATHER) ? scene : Weather.sky(root.getContext())[1] > 0 ? "rain" : "lanterns";
        }

        /** Beside the clock, and in the scene. */
        private void showWeather() {
            if (settings.getInt(CLOCK_KEY, 0) == 0) Weather.show(weather);
            picture.setWeather(Weather.sky(root.getContext()));
        }

        /** The first colours as Home does: they light up dark lights. The next ones follow the picture at once. */
        private void tell(int[] colours) {
            if (told) lights.live(colours);
            else lights.home(colours);
            told = true;
        }

        private void setName() {
            String title = video == null ? "" : video.title();
            if (title.isEmpty()) name.setText(missing ? R.string.lofi_no_video : SCENE_NAMES[scene]);
            else name.setText(video.liked() ? name.getContext().getString(R.string.lofivideo_liked, title) : title);
        }

        private void showBar() {
            setName();
            root.<ImageView>findViewById(R.id.lofiSoundIcon)
                    .setImageResource(sound == 0 ? R.drawable.ic_sound_off : R.drawable.ic_sound_on);
            // A video has its own sound, neither nature nor our music.
            root.<TextView>findViewById(R.id.lofiSound)
                    .setText(sound != 0 && videos() && !missing ? R.string.lofi_on : SOUND_NAMES[sound]);
            root.<TextView>findViewById(R.id.lofiHelpSound).setText(video == null || !video.likes() ? R.string.lofi_help_sound
                    : video.liked() ? R.string.lofivideo_help_unlike : R.string.lofivideo_help_like);
            root.<TextView>findViewById(R.id.lofiHelpOther)
                    .setText(videos() ? R.string.lofivideo_help : R.string.lofi_help_other);
            bar.animate().alpha(1f).setDuration(200L);
            bar.removeCallbacks(hide);
            bar.postDelayed(hide, BAR_MS);
        }

        private void hideBar() {
            bar.animate().alpha(0f).setDuration(600L);
        }

        private void everyLook() {
            clock.postDelayed(look, STEADY_MS);
            steady.look();
        }

        private void everyMinute() {
            clock.postDelayed(minute, MINUTE_MS);
            // What stands in one place for hours can leave its shadow on the screen.
            float dp = CLOCK_MOVES_DP * root.getResources().getDisplayMetrics().density;
            clock.animate().translationX((float) Math.random() * dp).translationY((float) Math.random() * dp).setDuration(2_000L);
            if (drawing) wander();
            showWeather();
            if (video != null && settings.getInt(LofiVideo.DATA_KEY, 0) == 2 && ++watched >= DATA_MINUTES) {
                draw();   // until somebody asks for a video again
                return;
            }
            boolean all = SCENES[scene].equals(ALL);
            if (!all && !missing || ++minutes % SCENE_MINUTES != 0) return;
            if (all) {
                shown = next(shown, 1, AmbientView.SCENES.length);
                draw();
            } else {
                openVideo();
            }
        }

        private void wander() {
            picture.animate().translationX(((float) Math.random() - 0.5f) * PICTURE_MOVES * root.getWidth())
                    .translationY(((float) Math.random() - 0.5f) * PICTURE_MOVES * root.getHeight()).setDuration(2_000L);
        }
    }
}
