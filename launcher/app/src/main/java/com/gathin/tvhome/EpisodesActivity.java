package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.LruCache;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * "All episodes": every episode of one teledrama, opened from one that Home shows. The months stand on the left like the
 * seasons of a series, and an episode plays in the YouTube app. The list (Episodes) is read and asked for on one thread,
 * the small pictures on three others, and both only while this screen is up.
 */
public final class EpisodesActivity extends Activity {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    private static final String YOUTUBE = "com.google.android.youtube.tv";
    private static final int COLUMNS = 3;
    /** Where the selected row stands (dp from the top): there is room for a part of the row above it. */
    private static final int STAND = 120;
    /** The empty space above every month but the first. */
    private static final int GAP = 24;
    /** A key that is held down moves on by one row in this time: quick, and one can still read the days. */
    private static final int STEP_MS = 95;
    /** How hard the spring pulls: a single step takes about 200 ms; while a key is held the rows flow evenly. */
    private static final float STEP = 900f, FLOW = 200f;
    /** Pictures in memory, 0.44 MB each on a screen of 1920x1080, and as files of 20 KB. */
    private static final int PICTURES = 44, PICTURE_FILES = 400;
    private static final float SEEN = 0.66f;

    /**
     * @param item      an episode of the programme
     * @param channelId the YouTube channel it comes from, "UC..."
     */
    static Intent intent(Context ctx, Shelf.Item item, String channelId) {
        return new Intent(ctx, EpisodesActivity.class).putExtra("id", item.id).putExtra("date", item.date)
                .putExtra("channel", item.channel).putExtra("title", item.title).putExtra("channelId", channelId);
    }

    private final ExecutorService worker = background(1), loaders = background(3);
    private final LruCache<String, Bitmap> pictures = new LruCache<>(PICTURES);
    private Shelf.Item from;
    private File cache;
    private volatile boolean visible, offline;

    // Worker thread.
    private Episodes episodes;
    private Episodes.Page known = new Episodes.Page(Collections.emptyList(), COLUMNS);

    // Main thread.
    private Episodes.Page page = known;
    private RecyclerView grid, months;
    private final Rows rows = new Rows();
    private final FloatValueHolder scrolled = new FloatValueHolder();
    private final SpringAnimation glide = new SpringAnimation(scrolled);
    private int glidesTo;
    private int growMs;
    private boolean reduced;
    private String[] words;
    private DateTimeFormatter monthName;
    private LocalDate today;
    /** The month that is marked on the left, and the episode that is or was selected (its id). */
    private YearMonth marked;
    private String selected;
    /** The position to select as soon as its card is there, or -1. */
    private int wanted = -1;
    /** The column that Up and Down keep to. */
    private int column;
    /** The position that Left was pressed at, until another month is chosen: Right goes back to it. */
    private int left = -1;
    /** Any key was pressed: from then on the selection only moves with the keys. */
    private boolean touched;
    /** A key is held down and the rows flow past: no frame and no new pictures until it is released. */
    private boolean flowing;
    private long steppedAt;
    private boolean settle, starting;

    private static ExecutorService background(int threads) {
        return Executors.newFixedThreadPool(threads, task -> new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            task.run();
        }));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_episodes);
        from = new Shelf.Item(extra("id"), extra("date"), extra("channel"), extra("title"));
        cache = new File(getCacheDir(), "episodes");
        if (state != null) selected = state.getString("selected");
        words = getResources().getStringArray(R.array.episode_days);
        monthName = DateTimeFormatter.ofPattern(getString(R.string.episodes_month));
        Config config = Config.load(this);
        reduced = config.reducedMotion;
        growMs = !config.animations || !ValueAnimator.areAnimatorsEnabled() ? 0 : reduced ? Motion.REDUCED_MS : 160;
        showName();

        glide.setSpring(new SpringForce().setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY));
        glide.setMinimumVisibleChange(1f);
        if (reduced) Motion.reduce(glide);
        glide.addUpdateListener((spring, value, speed) -> {
            if (!grid.hasPendingAdapterUpdates()) grid.scrollBy(0, Math.round(value) - scroll());
        });

        months = findViewById(R.id.episodesMonths);
        months.setFocusable(false);   // its rows take the focus, not the list as a whole
        months.setLayoutManager(new Months());
        months.setItemAnimator(null);
        months.setHasFixedSize(true);
        months.setAdapter(new MonthRows());

        grid = findViewById(R.id.episodesGrid);
        grid.setFocusable(false);
        grid.setLayoutManager(rows);
        grid.setItemAnimator(null);
        grid.setHasFixedSize(true);
        grid.setItemViewCacheSize(2 * COLUMNS);   // one more step back shows them as they are
        grid.getRecycledViewPool().setMaxRecycledViews(0, 6 * COLUMNS);   // a jump to another month exchanges all cards
        grid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(@NonNull Rect out, @NonNull View card, @NonNull RecyclerView list, @NonNull RecyclerView.State now) {
                int at = list.getChildLayoutPosition(card), month = page.month(at);
                out.set(0, month > 0 && page.row(at) == page.row(page.months[month]) ? dp(GAP) : 0, 0, 0);
            }
        });
        grid.setAdapter(new Cards());
        grid.getViewTreeObserver().addOnPreDrawListener(() -> {   // the cards are laid out, and nothing is drawn yet
            View card = wanted < 0 ? null : card(wanted);
            if (card != null) {
                wanted = -1;
                card.requestFocus();
            }
            if (settle && grid.getFocusedChild() != null && !grid.hasPendingAdapterUpdates()) glide(grid.getFocusedChild());
            settle &= grid.hasPendingAdapterUpdates();
            return true;
        });
    }

    private String extra(String name) {
        String value = getIntent().getStringExtra(name);
        return value == null ? "" : value;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("selected", selected);   // while an episode plays, Android may take the memory of this screen
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        today = LocalDate.now();
        getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(online, new Handler(Looper.getMainLooper()));
        worker.execute(this::load);
    }

    @Override
    protected void onResume() {
        super.onResume();
        starting = false;
    }

    @Override
    protected void onStop() {
        visible = false;   // what is waiting on the threads ends there
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(online);
        glide.cancel();
        pictures.evictAll();   // the cards on the screen keep theirs, so it is complete when it comes back
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        worker.shutdown();   // what waits there still runs: the tick of the episode that was opened last
        loaders.shutdown();
        super.onDestroy();
    }

    // ---- the list --------------------------------------------------------------------------------

    private final ConnectivityManager.NetworkCallback online = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities is) {
            if (!offline || !is.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return;
            offline = false;
            worker.execute(EpisodesActivity.this::load);
        }
    };

    /** Worker thread: shows what is known, then asks for what is new or missing, page by page, while the screen is up. */
    private void load() {
        if (episodes == null) {
            episodes = new Episodes(new File(getFilesDir(), "episodes"), from, extra("channelId"));
            tidy();
        }
        show(R.string.episodes_loading);
        int note = 0;
        try {
            while (visible && episodes.next()) show(R.string.episodes_loading);
        } catch (IOException noAnswer) {
            NetworkCapabilities is = null;
            ConnectivityManager networks = getSystemService(ConnectivityManager.class);
            if (networks.getActiveNetwork() != null) is = networks.getNetworkCapabilities(networks.getActiveNetwork());
            offline = is == null || !is.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            note = offline ? R.string.episodes_offline : R.string.episodes_no_answer;
        }
        episodes.save();
        show(note != 0 || known.episodes.size() > 1 ? note : known.episodes.isEmpty() ? R.string.episodes_none : R.string.episodes_only);
    }

    /** Worker thread: the pictures of the episodes that were looked at last are enough. */
    private void tidy() {
        File[] files = cache.listFiles();
        if (files == null || files.length <= PICTURE_FILES) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (int i = 0; i < files.length - PICTURE_FILES; i++) files[i].delete();
    }

    /** Worker thread. @param note what stands below the months, or 0 */
    private void show(int note) {
        Episodes.Page old = known, now = new Episodes.Page(episodes.list(), COLUMNS);
        known = now;
        DiffUtil.DiffResult news = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return old.episodes.size(); }
            @Override public int getNewListSize() { return now.episodes.size(); }
            @Override public boolean areItemsTheSame(int a, int b) { return old.episodes.get(a).id.equals(now.episodes.get(b).id); }
            @Override public boolean areContentsTheSame(int a, int b) { return old.episodes.get(a) == now.episodes.get(b); }
        }, false);
        runOnUiThread(() -> show(now, news, note));
    }

    private void show(Episodes.Page now, DiffUtil.DiffResult news, int note) {
        int count = now.episodes.size();
        boolean grown = count != page.episodes.size(), front = count > 0 && !page.episodes.isEmpty() && now.episodes.get(0) != page.episodes.get(0);
        page = now;
        if (front) {   // newer ones came in above: the way to the selected row is another one now
            glide.cancel();
            settle = true;
            left = -1;
        }
        news.dispatchUpdatesTo(grid.getAdapter());
        if (grown) {
            grid.invalidateItemDecorations();   // what was the first row of its month may be so no longer
            months.getAdapter().notifyDataSetChanged();
        }
        String text = note == 0 ? "" : getString(note), many = count == 0 ? "" : getResources().getQuantityString(R.plurals.episodes_count, count, count);
        boolean empty = count == 0 && note != R.string.episodes_loading;
        ((TextView) findViewById(R.id.episodesAbout)).setText(from.channel.isEmpty() || count == 0 ? from.channel + many : from.channel + "\n" + many);
        ((TextView) findViewById(R.id.episodesNote)).setText(empty ? "" : text);
        ((TextView) findViewById(R.id.episodesEmpty)).setText(text);
        findViewById(R.id.episodesEmpty).setVisibility(empty ? View.VISIBLE : View.GONE);
        if (!touched && count > 0) select(before(now));
        loadPictures();
    }

    /** The newest episode, or after Android took the memory of this screen the one that was selected then. */
    private int before(Episodes.Page now) {
        for (int i = 0; i < now.episodes.size(); i++) if (now.episodes.get(i).id.equals(selected) && wasRestored) return i;
        return 0;
    }
