package com.gathin.tvhome;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.AsyncTask;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * "Home servers", behind its tile in "My films": the media servers that answer in the home network (Dlna), their folders,
 * and their films in this app's own player. The network is asked only while this page is open, and only the server that
 * somebody opens is spoken to. Which folders were opened is kept nowhere.
 */
public final class ServersActivity extends RowsActivity {
    private static final int PLAY_REQUEST = 1;
    /** So many entries of a folder at a time. Two thousand rows at once stood still for four seconds on a TV, and Android
     *  lays all of them out again whenever one of them changes. */
    static final int PART = 100;

    /** A folder that is open, or the top of a server. */
    private static final class Level {
        final String title;
        final List<Dlna.Entry> entries;
        /** The row that led further down: Back comes out on it. */
        int at;
        /** The first entry on the screen: a long folder is shown in parts. */
        int first;

        Level(String title, List<Dlna.Entry> entries) {
            this.title = title;
            this.entries = entries;
        }
    }

    private TextView title;
    /** null while the network is asked. */
    private List<Dlna.Server> servers;
    private Dlna.Server server;
    /** The row of the server that was opened. */
    private int at;
    /** From the top of the server down to the folder on the screen. Empty: the list of servers. */
    private final List<Level> path = new ArrayList<>();
    /** The server or folder that is being read: its row says so. */
    private Object loading;
    /** Counts the questions: an answer to any but the last one comes too late, and is dropped. */
    private int asked;
    /** What our own player got last. */
    private Dlna.Entry film;
    private boolean starting;

    @Override
    void fill() {
        title = findViewById(R.id.settingsTitle);
        findViewById(R.id.version).setVisibility(View.GONE);
        search();
    }

    @Override
    protected void onResume() {
        super.onResume();
        starting = false;
    }

    private void search() {
        int question = ++asked;
        servers = null;
        show();
        // Without it many TVs do not hear the answers: their Wi-Fi drops what is not addressed to them alone (Lights).
        WifiManager wifi = getApplicationContext().getSystemService(WifiManager.class);
        WifiManager.MulticastLock ear = wifi == null ? null : wifi.createMulticastLock("servers");
        AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
            List<Dlna.Server> found;
            try {
                if (ear != null) ear.acquire();
                found = Dlna.find(3000);
            } catch (RuntimeException noWifi) {
                found = new ArrayList<>();
            } finally {
                if (ear != null && ear.isHeld()) ear.release();
            }
            List<Dlna.Server> answer = found;
            runOnUiThread(() -> {
                if (isDestroyed() || question != asked) return;   // left meanwhile
                servers = answer;
                show();
            });
        });
    }

    /** OK on a server or a folder. Until the answer is there the page stays as it is, and after a failure too. */
    private void open(Dlna.Server from, String id, String name, Object row, int place) {
        if (loading == row) return;   // OK was pressed twice: the first question still runs
        int question = ++asked;
        loading = row;
        refresh();
        AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
            List<Dlna.Entry> found = null;
            try {
                found = Dlna.list(from, id);
            } catch (IOException | RuntimeException noAnswer) {   // what a server sends is not ours to trust
            }
            List<Dlna.Entry> answer = found;
            runOnUiThread(() -> {
                if (isDestroyed() || question != asked) return;   // somebody went back, or on to another folder
                loading = null;
                if (answer == null) {
                    refresh();
                    Toast.makeText(this, R.string.servers_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                if (path.isEmpty()) at = place;
                else path.get(path.size() - 1).at = place;
                server = from;
                path.add(new Level(name, answer));
                show();
            });
        });
    }

    /** The rows of where the page is now. */
    private void show() {
        clear();
        Level level = path.isEmpty() ? null : path.get(path.size() - 1);
        title.setText(level == null ? getString(R.string.servers_title) : level.title);
        if (level == null && servers == null) {
            row(getText(R.string.servers_looking), R.drawable.ic_wifi, R.string.servers_looking_says, () -> "", () -> { });
        } else if (level == null && servers.isEmpty()) {
            row(getText(R.string.servers_again), R.drawable.ic_wifi, R.string.servers_none, () -> "", this::search);
        } else if (level == null) {
            for (int i = 0; i < servers.size(); i++) {
                Dlna.Server one = servers.get(i);
                int place = i;
                row(one.name, R.drawable.ic_house, R.string.servers_open_says, () -> loading == one ? getString(R.string.servers_loading) : "",
                        () -> open(one, "0", one.name, one, place));
            }
        } else if (level.entries.isEmpty()) {
            row(getText(R.string.servers_empty), R.drawable.ic_films, R.string.servers_back_says, () -> "", () -> { });
        } else {
            int first = level.first, end = Math.min(level.entries.size(), first + PART);
            if (first > 0) part(level, first - PART, R.string.servers_before);
            for (int i = first; i < end; i++) {
                Dlna.Entry entry = level.entries.get(i);
                int place = row(i, first);
                if (entry.folder) {
                    row(entry.title, R.drawable.ic_films, R.string.servers_open_says,
                            () -> loading == entry ? getString(R.string.servers_loading) : "",
                            () -> open(server, entry.id, entry.title, entry, place));
                } else {
                    String length = length(entry.millis);
                    row(entry.title, R.drawable.ic_play, R.string.servers_play_says, () -> length, () -> play(entry));
                }
            }
            if (end < level.entries.size()) part(level, end, R.string.servers_more);
        }
        select(level == null ? at : level.at);
    }

    /** The name gets the whole row, for it is long and nothing is chosen here; at the end stands the length or "Loading…". */
    private void row(CharSequence name, int icon, int says, Supplier<String> value, Runnable open) {
        Row row = new Row(name, icon, () -> says, value, null, open);
        row.value.getLayoutParams().width = ViewGroup.LayoutParams.WRAP_CONTENT;
    }

    /** The row that leads to another part of a long folder, the one that begins with this entry. At its end stands which
     *  entries that part holds. */
    private void part(Level level, int first, int name) {
        String which = getString(R.string.servers_part, first + 1, Math.min(level.entries.size(), first + PART),
                level.entries.size());
        row(getText(name), R.drawable.ic_films, R.string.servers_open_says, () -> which, () -> {
            asked++;   // a folder that is still being read must not open under another part
            loading = null;
            level.at = rowAfter(level.first, first);
            level.first = first;
            show();
        });
    }

    /** The row of an entry in the part that begins with first: above it stands the row that leads back, but not in the
     *  first part. (ServersActivityTest) */
    static int row(int entry, int first) {
        return entry - first + (first > 0 ? 1 : 0);
    }

    /** The row that has the focus in a new part: its first entry after a step down, its last one after a step back up.
     *  (ServersActivityTest) */
    static int rowAfter(int from, int to) {
        return row(to > from ? to : to + PART - 1, to);
    }

    /** "1:42", or nothing when the server does not say it. (ServersActivityTest) */
    static String length(long millis) {
        long minutes = Math.max(1, millis / 60_000);   // a short clip is not "0:00"
        return millis <= 0 ? "" : String.format(Locale.ROOT, "%d:%02d", minutes / 60, minutes % 60);
    }

    @Override
    @SuppressWarnings("deprecation")   // its successor needs Android 13
    public void onBackPressed() {
        asked++;   // nobody waits for the folder that is being read
        loading = null;
        if (path.isEmpty()) {
            super.onBackPressed();
            return;
        }
        path.remove(path.size() - 1);
        show();
    }

    /** In our own player. A film that this one cannot play comes back (onActivityResult). */
    private void play(Dlna.Entry entry) {
        if (starting || entry.url == null) return;   // OK was pressed twice
        starting = true;
        film = entry;
        asked++;   // a folder that is still being read must not open under the film
        loading = null;
        refresh();
        startActivityForResult(new Intent(this, FilmActivity.class).setData(Uri.parse(entry.url))
                .putExtra(FilmActivity.TITLE, entry.title).putExtra(FilmActivity.SUBTITLES, entry.subtitles), PLAY_REQUEST);
    }

    /** VLC plays nearly everything, and goes on where the film stopped. */
    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PLAY_REQUEST || result != RESULT_FIRST_USER || film == null) return;
        try {
            startActivity(VideosActivity.player(Uri.parse(film.url), VideosActivity.VLC, VideosActivity.place(this, film.url))
                    .putExtra("title", film.title));
        } catch (ActivityNotFoundException | SecurityException notOnThisTv) {
            Toast.makeText(this, R.string.servers_cannot, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    void draw() {
    }

    @Override
    void look(boolean picture) {
    }

    @Override
    void changed() {
    }
}
