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
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.LruCache;
import android.view.KeyEvent;
import android.view.SoundEffectConstants;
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
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoField;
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

    private static final int COLUMNS = 3;
    /** Where the selected row stands (dp from the top): there is room for a part of the row above it. */
    private static final int STAND = 120;
    /** The height of item_episode. */
    private static final int CARD = 180;
    /** The empty space above every month but the first. */
    private static final int GAP = 24;
    /** A key that is held down moves on by one row in this time: quick, and one can still read the days. */
    private static final int STEP_MS = 95;
    /** How hard the spring pulls: a single step takes about 200 ms; while a key is held the rows flow evenly. */
    private static final float STEP = 900f, FLOW = 200f;
    /** Pictures in memory, 0.44 MB each on a screen of 1920x1080, and as files of 20 KB. */
    private static final int PICTURES = 44, PICTURE_FILES = 400;
    /** The picture of an episode that was opened before, and the months that are not shown, are a little darker. */
    private static final float SEEN = 0.66f, OTHER = 0.66f;

    /**
     * @param item      an episode of the programme
     * @param channelId the YouTube channel it comes from, "UC...", or null when that is not known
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
    /** Android took the memory of this screen meanwhile: it opens at the episode that was selected then. */
    private boolean restored;
    /** A key was pressed while something was selected: from then on the selection only moves with the keys. */
    private boolean touched;
    /** A key is held down and the rows flow past: no new pictures until it is released. */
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
        restored = selected != null;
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
            } else if (wanted >= 0 && !grid.hasPendingAdapterUpdates()) {
                jump(wanted);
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
        settle = true;   // onStop may have stopped the rows on their way
        LocalDate day = LocalDate.now();
        if (today != null && !today.equals(day)) worker.execute(() -> episodes = null);   // the TV slept here: "Today" is another day
        today = day;
        getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(online, new Handler(Looper.getMainLooper()));
        worker.execute(this::load);
    }

    @Override
    protected void onResume() {
        super.onResume();
        starting = false;
        flowing = false;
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
        boolean grown = count != page.episodes.size(), here = wanted >= 0 || grid.hasFocus();
        int before = place(page), at = place(now);
        page = now;
        if (before != at) {   // others came in above: the way to the selected row is another one now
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
        if (count > 0 && !touched) {
            select(restored ? Math.max(0, at) : 0);
        } else if (count > 0 && here) {   // its card may be a new one
            wanted = Math.max(0, at);
            grid.invalidate();
        } else if (count == 0) {
            wanted = -1;
        }
        loadPictures();
    }

    /** The name in both scripts, as the titles write it. */
    private void showName() {
        String name = Episodes.name(from.title), latin = Episodes.latin(name), local = Episodes.local(name);
        ((TextView) findViewById(R.id.episodesName)).setText(!latin.isEmpty() ? latin : !name.isEmpty() ? name : from.name);
        TextView second = findViewById(R.id.episodesLocalName);
        second.setText(local);
        second.setVisibility(latin.isEmpty() || local.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ---- the selection ---------------------------------------------------------------------------

    /** Where the episode that is or was selected stands in this list, or -1. */
    private int place(Episodes.Page in) {
        for (int i = 0; i < in.episodes.size(); i++) if (in.episodes.get(i).id.equals(selected)) return i;
        return -1;
    }

    private View card(int position) {
        RecyclerView.ViewHolder card = grid.findViewHolderForAdapterPosition(position);
        return card == null ? null : card.itemView;
    }

    private void select(int position) {
        column = page.column(position);
        go(position);
    }

    /** Selects an episode at once, or in the next frame when its card has to be made first. */
    private void go(int position) {
        selected = page.episodes.get(position).id;
        View card = card(position);
        wanted = card == null ? position : -1;
        if (card != null) card.requestFocus();
        else grid.invalidate();
    }

    /** All arrow keys are handled here: Up and Down keep to their column, and every step ends where it is expected. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (getCurrentFocus() != null) touched = true;
        int code = event.getKeyCode();
        int right = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0;
        int down = code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 0;
        if (right == 0 && down == 0) return super.dispatchKeyEvent(event);
        if (event.getAction() != KeyEvent.ACTION_DOWN) {
            if (flowing) {
                flowing = false;
                loadPictures();
            }
            return true;
        }
        boolean held = event.getRepeatCount() > 0;
        if (page.episodes.isEmpty() || held && event.getEventTime() - steppedAt < STEP_MS) return true;
        steppedAt = event.getEventTime();
        flowing = held;
        View month = months.getFocusedChild(), card = grid.getFocusedChild();
        boolean moved;
        if (wanted < 0 && month != null) {
            moved = moveMonth(months.getChildAdapterPosition(month), right, down, held);
        } else {
            int at = wanted >= 0 ? wanted : card == null ? -1 : grid.getChildAdapterPosition(card);
            if (at < 0) select(Math.max(0, place(page)));   // nothing is selected: this key brings the selection back
            moved = at >= 0 && moveCard(at, right, down, held);
        }
        if (moved) {
            grid.playSoundEffect(SoundEffectConstants.getContantForFocusDirection(right > 0 ? View.FOCUS_RIGHT
                    : right < 0 ? View.FOCUS_LEFT : down > 0 ? View.FOCUS_DOWN : View.FOCUS_UP));
        }
        return true;
    }

    private boolean moveCard(int at, int right, int down, boolean held) {
        int to = page.move(at, column, right, down);
        if (to == at) return false;
        if (to >= 0) {
            if (right != 0) select(to);
            else go(to);
            return true;
        }
        RecyclerView.ViewHolder month = held ? null : months.findViewHolderForAdapterPosition(page.month(at));   // a held Left stops here
        if (month == null) return false;
        left = at;
        wanted = -1;
        return month.itemView.requestFocus();
    }

    /** Up and Down show another month at once, Right goes over to its episodes. */
    private boolean moveMonth(int at, int right, int down, boolean held) {
        if (at < 0 || right < 0 || held && right > 0) return false;
        if (right > 0) {
            enter(at);
            return true;
        }
        RecyclerView.ViewHolder next = months.findViewHolderForAdapterPosition(at + down);
        if (next == null) return false;   // the first or the last one
        left = -1;
        next.itemView.requestFocus();
        mark(at + down);
        jump(page.months[at + down]);
        return true;
    }

    /** To the episode that Left was pressed at, or to the newest one of the month. */
    private void enter(int month) {
        boolean back = left >= 0 && left < page.episodes.size() && page.month(left) == month;
        select(back ? left : page.months[month]);
        left = -1;
    }

    private YearMonth monthOf(int position) {
        return YearMonth.from(page.episodes.get(position).day);
    }

    /** The month whose episodes are shown is white on the left, the others are grey. */
    private void mark(int month) {
        YearMonth now = monthOf(page.months[month]);
        if (now.equals(marked)) return;
        marked = now;
        for (int i = 0; i < months.getChildCount(); i++) {
            View row = months.getChildAt(i);
            int at = months.getChildAdapterPosition(row);
            if (at >= 0) row.setAlpha(at == month ? 1f : OTHER);
        }
        if (!months.hasFocus()) months.scrollToPosition(month);
    }

    // ---- scrolling -------------------------------------------------------------------------------

    /** How far below the top of the first card this one stands. */
    private int y(int position) {
        return page.row(position) * dp(CARD) + page.month(position) * dp(GAP);
    }

    /** How far the list is scrolled now, by any card that is there. */
    private int scroll() {
        View card = grid.getChildAt(0);
        int at = card == null ? -1 : grid.getChildLayoutPosition(card);
        return at < 0 || at >= page.episodes.size() ? 0 : grid.getPaddingTop() + y(at) - card.getTop();
    }

    /** How far it has to be scrolled for this episode to stand in its place; less at both ends of the list. */
    private int goal(int position) {
        int end = grid.getPaddingTop() + y(page.episodes.size() - 1) + dp(CARD) + grid.getPaddingBottom() - grid.getHeight();
        return Math.max(0, Math.min(end, grid.getPaddingTop() + y(position) - dp(STAND)));
    }

    private void glide(View card) {
        int at = grid.getChildAdapterPosition(card);
        if (at < 0 || grid.hasPendingAdapterUpdates()) {
            settle = true;   // once the cards are where they belong
            return;
        }
        int to = goal(at);
        if (growMs == 0) {
            grid.scrollBy(0, to - scroll());
            return;
        }
        if (!glide.isRunning()) {
            if (to == scroll()) return;
            scrolled.setValue(scroll());
        }
        if (!reduced) glide.getSpring().setStiffness(flowing ? FLOW : STEP);
        glide.animateToFinalPosition(to);
    }

    /** Shows the rows around an episode far away, without the way there. */
    private void jump(int position) {
        glide.cancel();
        settle = false;
        int month = page.month(position), gap = month > 0 && page.row(position) == page.row(page.months[month]) ? dp(GAP) : 0;
        rows.scrollToPositionWithOffset(position, y(position) - gap - goal(position));
    }

    private final class Rows extends GridLayoutManager {
        Rows() {
            super(EpisodesActivity.this, COLUMNS);
            setSpanSizeLookup(new SpanSizeLookup() {
                @Override public int getSpanSize(int position) { return page.span(position); }
                @Override public int getSpanIndex(int position, int columns) { return page.column(position); }
                @Override public int getSpanGroupIndex(int position, int columns) { return page.row(position); }
            });
        }

        /** One more row on both sides, so that the next card is there before the key is pressed. */
        @Override protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State now, @NonNull int[] extra) {
            extra[0] = extra[1] = dp(CARD + GAP);
        }

        // glide() scrolls to the selected card, and nobody else.
        @Override public boolean onRequestChildFocus(@NonNull RecyclerView list, @NonNull RecyclerView.State now, @NonNull View card, View focused) {
            return true;
        }

        @Override public boolean requestChildRectangleOnScreen(@NonNull RecyclerView list, @NonNull View card, @NonNull Rect part, boolean immediate, boolean hidden) {
            return false;
        }
    }

    private final class Months extends LinearLayoutManager {
        Months() {
            super(EpisodesActivity.this);
        }

        /** The months before and after the selected one stay in sight, so there is always one to go on to. */
        @Override public boolean requestChildRectangleOnScreen(@NonNull RecyclerView list, @NonNull View row, @NonNull Rect part, boolean immediate, boolean hidden) {
            part.inset(0, -row.getHeight());
            return super.requestChildRectangleOnScreen(list, row, part, true, hidden);
        }
    }

    // ---- pictures --------------------------------------------------------------------------------

    /** For all cards that have none yet, also after there was no internet. */
    private void loadPictures() {
        for (int i = 0; i < grid.getChildCount(); i++) load((Card) grid.getChildViewHolder(grid.getChildAt(i)));
    }

    private void load(Card card) {
        if (card.episode == null || card.pictured || !visible) return;
        String id = card.episode.id;
        Bitmap ready = pictures.get(id);
        if (ready != null) {
            card.show(ready);
            return;
        }
        if (flowing || card.loading != null) return;
        card.loading = loaders.submit(() -> {
            Bitmap picture = visible ? picture(id) : null;
            runOnUiThread(() -> {
                if (picture != null && visible) pictures.put(id, picture);
                if (card.episode == null || !card.episode.id.equals(id)) return;   // the card shows another episode by now
                card.loading = null;
                if (picture != null) card.show(picture);
            });
        });
    }

    /** Loader thread: from the cache, or the first time from YouTube; null when there is none. */
    private Bitmap picture(String id) {
        File file = new File(cache, id + ".jpg");
        try {
            if (file.exists()) {
                file.setLastModified(System.currentTimeMillis());   // tidy() keeps those that were looked at last
            } else {
                cache.mkdirs();
                Shelf.write(file, Episodes.get("https://i.ytimg.com/vi/" + id + "/hqdefault.jpg", null));
            }
        } catch (IOException noAnswer) {
            return null;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inDensity = 480;   // it is 480 wide, and as wide as the card in memory
        options.inTargetDensity = dp(192);
        Bitmap picture = BitmapFactory.decodeFile(file.getPath(), options);
        if (picture == null) file.delete();   // broken: a new one next time
        return picture;
    }

    // ---- playing ---------------------------------------------------------------------------------

    private void play(Card card) {
        Episodes.Episode episode = card.episode;
        if (starting || episode == null) return;   // OK was pressed twice
        starting = true;
        try {
            startActivity(Shelf.play(this, episode.id, episode.title));
        } catch (ActivityNotFoundException | SecurityException notOnThisTv) {
            starting = false;
            Toast.makeText(this, R.string.episodes_not_opened, Toast.LENGTH_LONG).show();
            return;
        }
        episode.opened = true;
        card.tick();
        worker.execute(() -> episodes.opened(episode.id));
    }

    // ---- the cards -------------------------------------------------------------------------------

    private final class Card extends RecyclerView.ViewHolder {
        final ImageView picture;
        final View opened;
        final TextView name, day;
        Episodes.Episode episode;
        boolean pictured;
        Future<?> loading;

        Card(View view) {
            super(view);
            picture = view.findViewById(R.id.episodePicture);
            opened = view.findViewById(R.id.episodeOpened);
            name = view.findViewById(R.id.episodeName);
            day = view.findViewById(R.id.episodeDay);
            view.findViewById(R.id.episodeBox).setClipToOutline(true);
            view.setOnClickListener(v -> play(this));
            view.setOnFocusChangeListener((v, focused) -> {
                v.animate().scaleX(focused ? 1.06f : 1f).scaleY(focused ? 1.06f : 1f).setDuration(growMs);
                int at = grid.getChildAdapterPosition(v);
                if (!focused || at < 0) return;
                selected = page.episodes.get(at).id;
                mark(page.month(at));
                glide(v);
            });
        }

        void show(Bitmap bitmap) {
            picture.setImageBitmap(bitmap);
            pictured = true;
        }

        void tick() {
            opened.setVisibility(episode.opened ? View.VISIBLE : View.GONE);
            picture.setAlpha(episode.opened ? SEEN : 1f);
        }

        void clear() {
            if (loading != null) loading.cancel(false);
            loading = null;
            episode = null;
            pictured = false;
            picture.setImageBitmap(null);
        }
    }

    private final class Cards extends RecyclerView.Adapter<Card> {
        @Override public int getItemCount() {
            return page.episodes.size();
        }

        @NonNull @Override public Card onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Card(getLayoutInflater().inflate(R.layout.item_episode, parent, false));
        }

        @Override public void onBindViewHolder(@NonNull Card card, int position) {
            Episodes.Episode episode = page.episodes.get(position);
            if (card.episode != null && !card.episode.id.equals(episode.id)) card.clear();
            card.episode = episode;
            card.name.setText(episode.number.isEmpty() ? episode.words() : getString(R.string.episodes_number, episode.number));
            card.day.setText(episode.exact ? EpisodeDate.text(episode.day, today, words) : monthName.format(episode.day));
            card.tick();
            load(card);
        }

        @Override public void onViewAttachedToWindow(@NonNull Card card) {
            load(card);   // one that comes back as it was, from before its picture was there
        }

        @Override public void onViewRecycled(@NonNull Card card) {
            card.clear();
        }
    }

    private static final class MonthRow extends RecyclerView.ViewHolder {
        final TextView name, count;

        MonthRow(View view) {
            super(view);
            name = view.findViewById(R.id.monthName);
            count = view.findViewById(R.id.monthCount);
        }
    }

    private final class MonthRows extends RecyclerView.Adapter<MonthRow> {
        MonthRows() {
            setHasStableIds(true);   // the focus stays on its month when older ones come in
        }

        @Override public int getItemCount() {
            return page.months.length;
        }

        @Override public long getItemId(int position) {
            return monthOf(page.months[position]).getLong(ChronoField.PROLEPTIC_MONTH);
        }

        @NonNull @Override public MonthRow onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            MonthRow row = new MonthRow(getLayoutInflater().inflate(R.layout.item_month, parent, false));
            row.itemView.setOnClickListener(v -> {
                int at = months.getChildAdapterPosition(v);
                if (at >= 0) enter(at);
            });
            return row;
        }

        @Override public void onBindViewHolder(@NonNull MonthRow row, int position) {
            YearMonth month = monthOf(page.months[position]);
            row.name.setText(monthName.format(month));
            row.count.setText(String.valueOf(page.episodesIn(position)));
            row.itemView.setAlpha(month.equals(marked) ? 1f : OTHER);
        }
    }
}
