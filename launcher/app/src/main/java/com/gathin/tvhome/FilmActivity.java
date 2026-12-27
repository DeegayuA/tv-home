package com.gathin.tvhome;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.accessibility.CaptioningManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.CueGroup;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.DefaultTrackNameProvider;
import androidx.media3.ui.SubtitleView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * This app's own player, for the films in the TV's memory or on a USB stick, and for those that a media server at home
 * gives by an address (ServersActivity). The TV's player, and every
 * android.media.MediaPlayer there, sends Dolby Digital Plus wrapped for 192 kHz and takes the time from it as if that were
 * 48 kHz: the picture stands still every second (TCL C645). Media3 hands this sound over as streaming apps do. The picture
 * goes straight to the screen, so 4K, HDR and Dolby Vision arrive as they are. The lights do not look at it (PageLight says why): they read the file (FilmColours).
 *
 * A film that this TV cannot play here goes back to the page that asked, with RESULT_FIRST_USER, for another player.
 */
@SuppressLint("UnsafeOptInUsageError")   // most of Media3 is not final: build.gradle names one version
public class FilmActivity extends Activity implements Player.Listener {
    /** In Config.SETTINGS_NAME: the languages that were chosen last. "": no subtitles. */
    private static final String SUBTITLES_KEY = "film_subtitles", SOUND_KEY = "film_sound";
    /** With a film from a media server: its name, for its address says none, and the address of its subtitles (.srt) or
     *  nothing. */
    static final String TITLE = "title", SUBTITLES = "subtitles";
    private static final long BAR_MS = 4_000L, TICK_MS = 500L;
    /** So much of the screen is below the upper edge of the bar: meanwhile the subtitles stand above it. */
    private static final float BAR_HIGH = 0.36f;
    /** Several presses make one jump. */
    private static final long JUMP_MS = 350L;
    /** So long a film has to play until its clock is compared with a real one. */
    private static final long CHECK_MS = 8_000L;

    /** What plays: a file, or an http or https address at home. */
    private Uri address;
    /** The file. null for a film from a media server: there is nothing beside it to look for, and nothing to read. */
    private File film;
    /** Under this the place of the film is kept: the path of the file, or the whole address. */
    private String key;
    /** places: where each film was left, by its key. */
    private SharedPreferences settings, places;
    private View root, bar, line, buttons;
    private TextView time;
    private AspectRatioFrameLayout frame;
    private SurfaceView picture;
    private SubtitleView words;
    private AlertDialog list;
    private PageLight light;
    /** The colours out of the file, while this TV does not give its picture away; else null. */
    private FilmColours colours;

    /** null under the screen saver, in standby, and when the page closes. */
    private ExoPlayer player;
    /** Where the next player begins, and whether it plays at once. */
    private long at;
    private boolean goesOn;
    /** Where a jump leads whose keys are still being pressed, or -1. */
    private long target = -1;
    /** Dolby did not work as it is: the TV gets ordinary sound. */
    private boolean plain;
    /** The subtitles that a media server named cannot be fetched: the film plays without them. */
    private boolean bare;
    /** How many files with subtitles lie beside the film, and whether this player knows which subtitles it begins with. */
    private int files;
    private boolean chosen;
    /** Since when it plays (0: it does not), and how long it has played before that. */
    private long since, watched;
    /** Since when the film is compared with a real clock, and where it was then. */
    private long checked, checkedAt;
    private boolean shown;
    private final Runnable hide = this::hide, tick = this::tick, land = this::land, check = this::check;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_film);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE);
        address = getIntent().getData();
        film = String.valueOf(address.getScheme()).startsWith("http") ? null : new File(address.getPath());
        key = film == null ? address.toString() : film.getPath();
        settings = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        places = getSharedPreferences("film_places", MODE_PRIVATE);
        at = places.getLong(key, 0);
        goesOn = state == null;   // else the TV had ended this app while the page waited
        AsyncTask.SERIAL_EXECUTOR.execute(() -> {   // forgets films that are gone, but not those on a stick that is out
            for (String path : places.getAll().keySet()) {
                if (!path.startsWith("/")) continue;   // an address: nobody can ask a server that is off what it still has
                File old = new File(path);
                if (!old.exists() && old.getParentFile().exists()) places.edit().remove(path).apply();
            }
        });

        root = findViewById(R.id.filmRoot);
        bar = findViewById(R.id.filmBar);
        line = findViewById(R.id.filmLine);
        line.setPivotX(0);
        buttons = findViewById(R.id.filmButtons);
        time = findViewById(R.id.filmTime);
        frame = findViewById(R.id.filmFrame);
        picture = findViewById(R.id.filmPicture);
        words = findViewById(R.id.filmWords);
        words.setUserDefaultTextSize();
        // Somebody who needs other subtitles has said so in the TV's settings. The usual ones here have no black box.
        if (getSystemService(CaptioningManager.class).isEnabled()) words.setUserDefaultStyle();
        else words.setStyle(new CaptionStyleCompat(Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null));

        String title = film == null ? getIntent().getStringExtra(TITLE) : VideoInfo.title(film.getName());
        this.<TextView>findViewById(R.id.filmTitle).setText(title);
        // For a screen reader and Switch Access, as in TubeActivity: without the bar the page is one button.
        setTitle(title);
        root.setContentDescription(title);
        root.setDefaultFocusHighlightEnabled(false);
        click(R.id.filmRoot, this::toggle);
        click(R.id.filmSubtitles, () -> choose(R.string.film_subtitles, C.TRACK_TYPE_TEXT, SUBTITLES_KEY));
        click(R.id.filmSound, () -> choose(R.string.film_sound, C.TRACK_TYPE_AUDIO, SOUND_KEY));
        click(R.id.filmBeginning, this::begin);
        light = new PageLight(this, true, this::blind);
    }

    private void click(int id, Runnable action) {
        findViewById(id).setOnClickListener(v -> {
            if (player != null) action.run();   // else the page closes just now
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        open();
    }

    @Override
    protected void onResume() {
        super.onResume();
        light.start();
    }

    @Override
    protected void onPause() {
        light.stop();
        if (colours != null) colours.close();
        colours = null;
        if (isFinishing()) close();   // not in onStop: "My films" is back before that, and asks what was watched
        super.onPause();
    }

    /** The film ends, and gives its memory back. Behind Home and other apps nothing is left; under the screen saver and in
     *  standby the page waits, and the film stands still when somebody comes back. */
    @Override
    protected void onStop() {
        super.onStop();
        close();
        goesOn = false;
        if (!HomeKeyService.dreams() && getSystemService(PowerManager.class).isInteractive()) finish();
    }

    @Override
    protected void onDestroy() {
        light.close();
        super.onDestroy();
    }

    // ---- the player ------------------------------------------------------------------------------

    private void open() {
        DefaultRenderersFactory parts = new DefaultRenderersFactory(this) {
            @Override
            @SuppressWarnings("deprecation")   // this one does not ask what the TV can do, and so takes ordinary sound only
            protected AudioSink buildAudioSink(Context context, boolean floats, boolean speeds) {
                return plain ? new DefaultAudioSink.Builder().build() : super.buildAudioSink(context, floats, speeds);
            }
        };
        player = new ExoPlayer.Builder(this, parts.setEnableDecoderFallback(true))
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setSeekParameters(new SeekParameters(2_000_000, 2_000_000))   // to a whole picture nearby: that is quick
                .setLoadControl(new DefaultLoadControl.Builder()   // a TV has 2 GB for everything
                        .setBufferDurationsMs(5_000, 10_000, 500, 1_000)
                        .setTargetBufferBytes(32 << 20)
                        .setPrioritizeTimeOverSizeThresholds(false).build())
                .build();
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)   // until onTracksChanged knows what there is
                .setPreferredAudioLanguage(settings.getString(SOUND_KEY, null)).build());
        chosen = false;

        File folder = film == null ? null : film.getParentFile();
        List<MediaItem.SubtitleConfiguration> beside = new ArrayList<>();
        if (folder != null) for (String name : FilmRules.with(film.getName(), folder.list())) {
            File file = new File(folder, name);
            if (file.equals(film) || !file.canRead()) continue;
            beside.add(new MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(file)).setMimeType(MimeTypes.APPLICATION_SUBRIP)
                    .setLanguage(language(film.getName(), name)).setLabel(name).build());
        }
        String sent = bare ? null : getIntent().getStringExtra(SUBTITLES);   // a media server names them with the film
        if (sent != null) {
            beside.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(sent)).setMimeType(MimeTypes.APPLICATION_SUBRIP)
                    .setLabel(getString(R.string.film_subtitles)).build());
        }
        files = beside.size();
        player.setVideoSurfaceView(picture);
        player.addListener(this);
        player.setMediaItem(new MediaItem.Builder().setUri(film == null ? address : Uri.fromFile(film))
                .setSubtitleConfigurations(beside).build(), at);
        player.setPlayWhenReady(goesOn);
        player.prepare();
        showBar();
    }

    /** Remembers where the film is, and counts how much of it was watched. */
    private void close() {
        if (player == null) return;
        onIsPlayingChanged(false);
        long length = length();
        at = where();
        goesOn = player.getPlayWhenReady();
        for (Runnable later : new Runnable[]{hide, tick, land, check}) root.removeCallbacks(later);
        target = -1;
        if (list != null) list.dismiss();
        player.removeListener(this);
        player.release();
        player = null;
        words.setCues(null);

        if (chosen) {   // else nothing of the film has come yet, and its place stays as it was
            long place = goOn(at, length);
            if (place > 0) places.edit().putLong(key, place).apply();
            else places.edit().remove(key).apply();
        }
        if (film != null && FilmRules.folder().equals(film.getParentFile())) {   // the films of other apps have no rule
            double share = length > 0 ? (double) watched / length : 0;
            long now = System.currentTimeMillis();
            AsyncTask.SERIAL_EXECUTOR.execute(() -> FilmRules.of(this).watched(film.getName(), share, now));
        }
        watched = 0;
    }

    /** Another player shall try it, from the place that close() remembers. A film that stood still, after standby or the
     *  screen saver, only closes: else another player would start by itself, with sound. */
    private void cannot() {
        close();
        if (goesOn) setResult(RESULT_FIRST_USER);
        finish();
    }

    /** The TV does not get on with Dolby as it is: the same film from the same place, with ordinary sound. */
    private void plainSound() {
        close();
        plain = true;
        open();
    }

    /** Subtitles that are gone end the whole film in this player, though the film is there: the same film from the same
     *  place, without them. */
    private void withoutSubtitles() {
        close();
        bare = true;
        open();
    }

    /** Whether what could not be fetched is this address, the one of the subtitles, and so not the film. */
    private static boolean missing(Throwable error, String address) {
        for (Throwable cause = error; address != null && cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpDataSource.HttpDataSourceException
                    && address.equals(String.valueOf(((HttpDataSource.HttpDataSourceException) cause).dataSpec.uri))) return true;
        }
        return false;
    }

    private void toggle() {
        player.setPlayWhenReady(!player.getPlayWhenReady());
    }

    private void begin() {
        root.removeCallbacks(land);
        target = 0;
        land();
        player.play();
        leave();
    }

    private void jump(long by) {
        long length = length();
        if (length <= 0 || !player.isCurrentMediaItemSeekable()) {   // such a film would begin anew
            showBar();   // the button was heard
            return;
        }
        target = Math.max(0, Math.min(length - 1000, where() + by));
        root.removeCallbacks(land);
        root.postDelayed(land, JUMP_MS);
        showBar();
    }

    private void land() {
        player.seekTo(target);
        target = -1;
    }

    private long where() {
        return target >= 0 ? target : player.getCurrentPosition();
    }

    /** 0 while nobody knows it. */
    private long length() {
        return Math.max(0, player.getDuration());
    }

    @Override
    public void onIsPlayingChanged(boolean plays) {
        long now = SystemClock.elapsedRealtime();
        if (since != 0) watched += now - since;
        since = plays ? now : 0;
        root.setKeepScreenOn(plays);   // paused for long: the screen saver may come
        if (shown) showBar();
        compare();
        tell();
    }

    @Override
    public void onPlayWhenReadyChanged(boolean plays, int reason) {
        showBar();
    }

    @Override
    public void onPlaybackStateChanged(int state) {
        if (state == Player.STATE_ENDED) finish();
        else if (state == Player.STATE_READY && player.getCurrentTracks().isEmpty()) cannot();   // it knows nothing in this file
        else {
            tick();   // now it may know its length
            tell();   // and the lights with it: of a film that stands still when its page opens they hear nothing else
        }
    }

    @Override
    public void onPositionDiscontinuity(Player.PositionInfo from, Player.PositionInfo to, int reason) {
        tick();
        compare();
        tell();
    }

    @Override
    public void onVideoSizeChanged(VideoSize size) {
        if (size.height > 0) frame.setAspectRatio(size.width * size.pixelWidthHeightRatio / size.height);
    }

    @Override
    public void onCues(CueGroup group) {
        words.setCues(group.cues);
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        Log.w("FilmActivity", plain ? "with ordinary sound" : "with the sound as it is", error);
        boolean sound = error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
                || error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
                || error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED;
        if (sound && !plain) plainSound();
        else if (!bare && missing(error, getIntent().getStringExtra(SUBTITLES))) withoutSubtitles();
        else if (film == null && (error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)) {
            // The server is gone, and not the film: another player would not get it either.
            Toast.makeText(this, R.string.servers_failed, Toast.LENGTH_LONG).show();
            close();
            finish();
        } else cannot();
    }

    /** The film goes by the clock of its sound. Whether that is right shows after some seconds without a jump or a pause. */
    private void compare() {
        root.removeCallbacks(check);
        if (since == 0 || plain) return;
        checked = SystemClock.elapsedRealtime();
        checkedAt = player.getCurrentPosition();
        root.postDelayed(check, CHECK_MS);
    }

    private void check() {
        long moved = player.getCurrentPosition() - checkedAt, real = SystemClock.elapsedRealtime() - checked;
        if (!wrongClock(moved, real)) return;
        Log.w("FilmActivity", "the film moved " + moved + " ms in " + real);
        plainSound();
    }

    // ---- subtitles and sound ---------------------------------------------------------------------

    /** One line in a list. */
    private static final class Track {
        final Tracks.Group group;
        final int index;
        final Format format;
        final String language;

        Track(Tracks.Group group, int index) {
            this.group = group;
            this.index = index;
            format = group.getTrackFormat(index);
            // Forced subtitles (only the foreign parts) are another choice than the full ones in the same language.
            language = (format.language == null ? C.LANGUAGE_UNDETERMINED : format.language)
                    + (group.getType() == C.TRACK_TYPE_TEXT && (format.selectionFlags & C.SELECTION_FLAG_FORCED) != 0 ? " forced" : "");
        }
    }

    /** What the film has of this kind and the TV can play. */
    private List<Track> tracks(int type) {
        List<Track> all = new ArrayList<>();
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != type) continue;
            for (int i = 0; i < group.length; i++) if (group.isTrackSupported(i, true)) all.add(new Track(group, i));
        }
        return all;
    }

    @Override
    public void onTracksChanged(Tracks tracks) {
        if (tracks.isEmpty()) return;   // it has not looked yet
        List<String> sounds = new ArrayList<>(), heard = new ArrayList<>();   // the languages it has, and those this TV can play
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            sounds.add(new Track(group, 0).language);
            if (group.isSupported(true)) heard.add(new Track(group, 0).language);
        }
        String wish = settings.getString(SOUND_KEY, null);
        // The film's own sound has to play: another language or a commentary is no replacement that nobody is told of.
        if (!tracks.isTypeSupported(C.TRACK_TYPE_VIDEO, true)
                || !sounds.isEmpty() && !heard.contains(sounds.contains(wish) ? wish : sounds.get(0))) {
            cannot();
            return;
        }
        compare();
        if (chosen) return;
        chosen = true;
        List<Track> all = tracks(C.TRACK_TYPE_TEXT);
        List<String> languages = new ArrayList<>();
        for (Track one : all) languages.add(one.language);
        findViewById(R.id.filmSubtitles).setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);
        findViewById(R.id.filmSound).setVisibility(tracks.containsType(C.TRACK_TYPE_AUDIO) ? View.VISIBLE : View.GONE);
        int first = subtitles(settings.getString(SUBTITLES_KEY, null), languages, all.size() - files);   // the files come last
        if (first >= 0) use(C.TRACK_TYPE_TEXT, all.get(first));
    }

    /** @param track null: nothing of this kind */
    private void use(int type, Track track) {
        TrackSelectionParameters.Builder wish = player.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(type, track == null);
        if (track != null) wish.setOverrideForType(new TrackSelectionOverride(track.group.getMediaTrackGroup(), track.index));
        player.setTrackSelectionParameters(wish.build());
    }

    /** The film goes on behind the list. */
    private void choose(int title, int type, String key) {
        List<Track> tracks = tracks(type);
        if (type == C.TRACK_TYPE_TEXT) tracks.add(0, null);   // off
        String[] names = new String[tracks.size()];
        int now = 0;
        for (int i = 0; i < names.length; i++) {
            Track track = tracks.get(i);
            names[i] = track == null ? getString(R.string.off) : name(track.format);
            if (track != null && track.group.isTrackSelected(track.index)) now = i;
        }
        // The look of this app's other lists: this page has an old theme.
        list = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle(title)
                .setSingleChoiceItems(names, now, (dialog, i) -> {
                    Track track = tracks.get(i);
                    settings.edit().putString(key, track == null ? "" : track.language).apply();
                    use(type, track);
                    dialog.dismiss();
                }).setOnDismissListener(dialog -> leave())
                // The film goes on behind the list: its buttons stay its own, or Android gives them to the music of another app.
                .setOnKeyListener((dialog, code, event) -> (code >= KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                        && code <= KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || code == KeyEvent.KEYCODE_MEDIA_PLAY
                        || code == KeyEvent.KEYCODE_MEDIA_PAUSE) && dispatchKeyEvent(event))
                .show();
    }

    private String name(Format format) {
        String name = new DefaultTrackNameProvider(getResources()).getTrackName(format);
        // Two in the same language differ in this only.
        if (format.label != null && !name.contains(format.label)) name += " \u00B7 " + format.label;
        return !MimeTypes.AUDIO_E_AC3_JOC.equals(format.sampleMimeType) ? name
                : name + " \u00B7 " + getString(R.string.film_atmos);
    }

    // ---- the lights ------------------------------------------------------------------------------

    /** Nobody looks at the picture (PageLight says why). The file can be read, and the player knows where it is in it.
     *  A film from a media server has no file: the wall keeps the colours of Home for it. */
    private void blind() {
        if (film == null) return;   // a film from a media server is no file that could be read beside the player
        if (colours == null) colours = new FilmColours(this, Lights.of(this)::scene, this::tell);
        tell();
    }

    private void tell() {
        // Not the first time before the film plays or its length is known: by the length FilmColours tells it from another
        // file of that name. Once it has the file it hears everything: also the pause of a film whose length nobody knows.
        if (colours == null || player == null || since == 0 && length() == 0 && !colours.found()) return;
        colours.play(new NowPlaying.Track(getPackageName(), film.getName(), "", length(), since != 0, 1,
                player.getCurrentPosition(), SystemClock.elapsedRealtime(), null));
        colours.show(true);
    }

    // ---- the bar and the keys --------------------------------------------------------------------

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (player == null) return super.dispatchKeyEvent(event);
        boolean press = event.getAction() == KeyEvent.ACTION_DOWN, first = press && event.getRepeatCount() == 0;
        boolean step = press && event.getRepeatCount() % 5 == 0;   // held, some TVs say it 20 times a second
        switch (event.getKeyCode()) {   // the buttons have these while one of them is selected
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (!buttons.hasFocus()) break;
                if (press) showBar();   // a little longer
                return super.dispatchKeyEvent(event);
        }
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (first) toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (first) player.play();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_STOP:
                if (first) player.pause();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                if (step) jump(-far(event.getRepeatCount()));
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (step) jump(far(event.getRepeatCount()));
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (first) leave();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (first) {
                    buttons.requestFocus();
                    showBar();
                }
                return true;
            case KeyEvent.KEYCODE_INFO:   // twice or held, see HomeKeyService
                return true;
            default:
                return super.dispatchKeyEvent(event);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (buttons.hasFocus()) leave();
        else super.onBackPressed();
    }

    /** From the buttons back to the film. */
    private void leave() {
        root.requestFocus();
        showBar();
    }

    /** It stays until the film plays, and while it is paused. For the buttons there is more time. */
    private void showBar() {
        shown = true;
        bar.animate().alpha(1).setDuration(200L);
        words.setBottomPaddingFraction(BAR_HIGH);
        root.removeCallbacks(hide);
        if (since != 0) root.postDelayed(hide, buttons.hasFocus() ? 3 * BAR_MS : BAR_MS);
        tick();
    }

    private void hide() {
        shown = false;
        if (buttons.hasFocus()) root.requestFocus();
        bar.animate().alpha(0).setDuration(600L);
        words.setBottomPaddingFraction(SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION);
    }

    private void tick() {
        root.removeCallbacks(tick);
        if (player == null) return;
        long now = where(), length = length();
        String text = DateUtils.formatElapsedTime(now / 1000);
        time.setText(length == 0 ? text : getString(R.string.tube_time, text, DateUtils.formatElapsedTime(length / 1000)));
        line.setScaleX(length == 0 ? 0 : Math.min(1, now / (float) length));
        if (shown && since != 0) root.postDelayed(tick, TICK_MS);
    }

    // ---- plain functions (FilmActivityTest) -------------------------------------------------------

    /** Where a film goes on that was left there: a little earlier, or at its beginning (0). In ms.
     *  @param length 0 when nobody knows it */
    static long goOn(long at, long length) {
        return at < 60_000 || length > 0 && at * 100 > length * 95 ? 0 : at - 5_000;
    }

    /** How far one step of a jump goes, in ms: the longer the key is held, the farther.
     *  @param repeats KeyEvent.getRepeatCount() */
    static long far(int repeats) {
        return repeats < 10 ? 10_000 : repeats < 50 ? 30_000 : 60_000;
    }

    /** The subtitles that a film begins with, or -1 for none.
     *  @param chosen    the language of last time, "" for none, or null when nobody has ever chosen
     *  @param languages of all its subtitles
     *  @param files     from there on they are files beside the film: somebody has put them there to be read */
    static int subtitles(String chosen, List<String> languages, int files) {
        return chosen != null ? languages.indexOf(chosen) : files < languages.size() ? files : -1;
    }

    /** "en" for "Film.en.srt" beside "Film.mkv", or null when the name does not say it. */
    static String language(String film, String subtitles) {
        int from = film.lastIndexOf('.') + 1, to = subtitles.length() - 4;
        if (from >= to) return null;
        for (String part : subtitles.substring(from, to).toLowerCase(Locale.ROOT).split("\\.")) {
            if (part.matches("[a-z]{2,3}(-[a-z0-9]{2,4})?")) return part;
        }
        return null;
    }

    /** @param moved how far the film went in this real time, both in ms */
    static boolean wrongClock(long moved, long real) {
        return moved * 10 < real * 6 || moved * 10 > real * 14;
    }
}
