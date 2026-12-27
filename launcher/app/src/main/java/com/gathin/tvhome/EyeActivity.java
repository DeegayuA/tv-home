package com.gathin.tvhome;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * "Camera": which camera looks at the screen, and the lesson in which it learns the screen (Eye.Lesson). The drawn TV shows
 * what the camera sees: its own picture to aim it by, and once it has learnt the screen, what the lights would see.
 */
public final class EyeActivity extends RowsActivity {
    /** The address of the camera in the network, kept while the one in the USB socket is chosen. */
    private static final String BEFORE_KEY = "eye_address_before";
    /** The drawn TV gets a picture so often at most. */
    private static final long PICTURE_MS = 100L;
    private static final long CHECK_MS = 1_000L;
    /** A lesson ends without a picture for so long, or when it takes longer than that. */
    private static final long SILENT_MS = 10_000L, LONGEST_MS = 180_000L;
    /** Without its mark for so long, the camera has lost the screen. */
    private static final long LOST_MS = 4_000L;
    /** The camera's own picture on the drawn TV is no wider than this. */
    private static final int WIDE = 320;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable check = this::check;
    private Lights lights;
    private Row learn, use;
    private ImageView tv;
    private View icon, mark;
    private EyeFeed feed;
    private EyeFeed.Trouble trouble = EyeFeed.Trouble.NOTHING;
    /** What the row "Learn the screen" says after a lesson that failed, or while the camera does not find its mark; 0: all is well. */
    private int problem;
    /** Android was asked for the camera: not again by itself, or a No would bring the question back for ever. */
    private boolean asked;
    private long began;

    // The feed's thread reads these too.
    /** The number of the feed whose pictures count. */
    private volatile int feeds;
    private volatile Eye known;
    /** Only while a lesson runs. */
    private volatile Board board;
    /** When the last picture came, when the drawn TV got its last one, and when the mark was in it last. */
    private volatile long came, drawn, found;

    @Override
    void fill() {
        this.<TextView>findViewById(R.id.settingsTitle).setText(R.string.lightspage_eye);
        findViewById(R.id.version).setVisibility(View.GONE);
        lights = Lights.of(this);
        icon = findViewById(R.id.settingsIcon);
        tv = findViewById(R.id.settingsPicture);
        tv.setScaleType(ImageView.ScaleType.FIT_CENTER);   // who aims the camera has to see the edges of its picture
        new Row(R.string.eye_camera, R.drawable.lights_camera,
                () -> trouble == EyeFeed.Trouble.NOTHING ? R.string.eye_aim : line(trouble), this::server, by -> other(), () -> {
                    if (EyeColours.address(this).isEmpty() && !allowed()) allow();
                    else ask();
                });
        learn = new Row(R.string.eye_learn, R.drawable.lights_tv, () -> problem != 0 ? problem : R.string.eye_learn_says,
                () -> getString(known == null ? R.string.eye_start : R.string.eye_again), null, this::learn);
        use = new Row(R.string.eye_use, R.drawable.lights_bulb, () -> R.string.eye_use_says, () -> onOff(EyeColours.on(this)),
                by -> EyeColours.on(this, !EyeColours.on(this)), null);
    }

    /** What is wrong with the camera, for people; 0: nothing. */
    private int line(EyeFeed.Trouble trouble) {
        return trouble == EyeFeed.Trouble.NO_CAMERA ? R.string.eye_no_camera
                : trouble == EyeFeed.Trouble.NOT_ALLOWED ? R.string.eye_not_allowed
                : trouble == EyeFeed.Trouble.NO_ANSWER
                ? EyeColours.address(this).isEmpty() ? R.string.eye_usb_silent : R.string.eye_no_answer : 0;
    }

    /** After a lesson that worked, what came out of it. */
    @Override
    String says(Row row) {
        Eye eye = known;
        if (row != learn || problem != 0 || eye == null) return super.says(row);
        return getString(R.string.eye_learnt, eye.seesEdges(), eye.late / 1000f);
    }

    @Override
    void draw() {
        enable(use, known != null);
        if (trouble != EyeFeed.Trouble.NOTHING) pictures(false);
    }

    /** The drawn TV shows the pictures of the camera, or the picture of the row while none come. */
    private void pictures(boolean come) {
        tv.setAlpha(come ? 1f : 0f);
        icon.setVisibility(come ? View.GONE : View.VISIBLE);
    }

    @Override
    void look(boolean picture) {
    }

    /** Home does not have to be built again for any of this. */
    @Override
    void changed() {
    }

    @Override
    protected void onStart() {
        known = EyeColours.known(this);
        super.onStart();
        start();
        refresh();   // what was wrong before does not count any more
        handler.postDelayed(check, CHECK_MS);
        findViewById(android.R.id.content).post(this::mark);   // once the page has its size
    }

    @Override
    protected void onStop() {
        end(0);
        handler.removeCallbacks(check);
        feeds++;   // what the old feed still has on its way does not count
        feed.close();
        feed = null;
        super.onStop();
    }

    // ---- the camera -------------------------------------------------------------------------------

    /** Opens the chosen camera, and closes the one before. */
    private void start() {
        end(0);
        if (feed != null) feed.close();
        int number = ++feeds;
        trouble = EyeFeed.Trouble.NOTHING;
        problem = 0;
        found = SystemClock.uptimeMillis();
        pictures(false);
        String address = EyeColours.address(this);
        if (address.isEmpty() && !asked && !allowed()) allow();
        feed = new EyeFeed(this, address, (picture, time) -> see(number, picture, time));
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void allow() {
        asked = true;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] names, int[] answers) {
        if (feed == null) return;   // the page is not to be seen: onStart opens the camera
        start();
        refresh();
    }

    private String server() {
        String address = EyeColours.address(this);
        if (address.isEmpty()) return getString(R.string.eye_usb);
        String host = Uri.parse(address).getHost();   // without the password that some cameras have in their address
        return host == null ? getString(R.string.eye_network) : host;
    }

    /** From the USB socket to the network, or back. */
    private void other() {
        boolean usb = EyeColours.address(this).isEmpty();
        String before = choices.getString(BEFORE_KEY, "");
        if (usb && before.isEmpty()) ask();
        else take(usb ? before : "");
    }

    private void take(String address) {
        EyeColours.address(this, address);
        if (!address.isEmpty()) choices.edit().putString(BEFORE_KEY, address).apply();
        asked = false;
        start();
    }

    /** Asks for the address of the camera in the network. The tick of the keyboard on the screen saves too. */
    private void ask() {
        EditText address = new EditText(this);
        address.setSingleLine();
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint(R.string.eye_hint);
        address.setText(choices.getString(BEFORE_KEY, ""));
        AlertDialog ask = new AlertDialog.Builder(this)
                .setTitle(R.string.eye_ask)
                .setMessage(R.string.eye_about)
                .setView(address)
                .setPositiveButton(android.R.string.ok, null)   // its work is set below: a wrong address keeps the question open
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        Runnable save = () -> {
            String typed = EyeFeed.address(address.getText().toString());
            if (typed.isEmpty()) {
                Toast.makeText(this, R.string.eye_wrong, Toast.LENGTH_LONG).show();
                return;
            }
            ask.dismiss();
            if (feed == null) return;   // the page has gone meanwhile
            take(typed);
            refresh();
        };
        ask.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> save.run());
        address.setOnEditorActionListener((v, action, event) -> {
            if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) save.run();   // a real key comes twice: down and up
            return true;
        });
    }

    /** Every second: does the camera still deliver, and does it still see the screen that it has learnt? */
    private void check() {
        handler.postDelayed(check, CHECK_MS);
        EyeFeed.Trouble now = feed.trouble();
        boolean lost = board == null && known != null && now == EyeFeed.Trouble.NOTHING && came - found > LOST_MS;
        if (board != null) {
            long time = SystemClock.uptimeMillis();
            if (time - came > SILENT_MS) end(now == EyeFeed.Trouble.NOTHING ? R.string.eye_blind : line(now));
            else if (time - began > LONGEST_MS) end(R.string.eye_blind);
        }
        int says = problem;
        if (now != trouble && now == EyeFeed.Trouble.NOTHING || !lost && problem == R.string.eye_lost) problem = 0;
        if (lost && problem == 0) problem = R.string.eye_lost;
        if (now == trouble && problem == says) return;
        trouble = now;
        refresh();
    }

    /** Every picture of the camera, on the feed's own thread. */
    private void see(int number, Eye.Picture picture, long time) {
        if (number != feeds) return;
        long now = SystemClock.uptimeMillis();
        came = now;
        Board shown = board;
        if (shown != null) {
            Eye.Lesson lesson = shown.lesson;
            if (lesson.see(picture, time)) {
                // The TV changes only now, after the calculation, and the pictures that came during it are still waiting to be read.
                long done = SystemClock.uptimeMillis();
                lesson.begins(done + (done - time));
                shown.postInvalidate();
            }
            if (lesson.done() || lesson.failed != null) runOnUiThread(() -> finish(shown));
            return;
        }
        if (now - drawn < PICTURE_MS) return;
        drawn = now;
        Eye eye = known;
        int[] screen = eye == null ? null : eye.look(picture);
        if (screen != null) found = now;
        Bitmap bitmap = screen == null ? small(picture) : bitmap(screen, 96, 54);
        runOnUiThread(() -> {
            if (number != feeds || board != null) return;
            tv.setImageBitmap(bitmap);
            pictures(true);
        });
    }

    /** The camera's own picture, small. */
    private static Bitmap small(Eye.Picture picture) {
        int wide = Math.min(WIDE, picture.wide()), high = Math.max(1, wide * picture.high() / picture.wide());
        int[] out = new int[wide * high];
        for (int i = 0; i < out.length; i++) {
            out[i] = picture.at(i % wide * picture.wide() / wide, i / wide * picture.high() / high);
        }
        return bitmap(out, wide, high);
    }

    private static Bitmap bitmap(int[] colours, int wide, int high) {
        for (int i = 0; i < colours.length; i++) colours[i] |= 0xFF000000;
        return Bitmap.createBitmap(colours, wide, high, Bitmap.Config.ARGB_8888);
    }

    /** Puts the grey mark where the camera has learnt to look for it. */
    private void mark() {
        ViewGroup page = findViewById(android.R.id.content);
        if (mark != null) page.removeView(mark);
        mark = null;
        if (known == null || page.getWidth() == 0) return;
        Rect at = EyeColours.mark(known, page.getWidth(), page.getHeight());
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(at.width(), at.height(), Gravity.TOP | Gravity.LEFT);
        place.leftMargin = at.left;
        place.topMargin = at.top;
        mark = new EyeColours.Mark(this);
        page.addView(mark, place);
    }

    // ---- the lesson -------------------------------------------------------------------------------

    private void learn() {
        problem = line(trouble);
        if (problem != 0) {   // without a camera nobody has to look at stripes
            if (trouble == EyeFeed.Trouble.NOT_ALLOWED) allow();
            refresh();
            return;
        }
        Board fresh = new Board(this);
        int whole = ViewGroup.LayoutParams.MATCH_PARENT;
        addContentView(fresh, new ViewGroup.LayoutParams(whole, whole));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (lights.known()) lights.setUp(new int[Math.max(1, lights.count())]);   // dark: the camera must see only the screen
        began = came = SystemClock.uptimeMillis();
        board = fresh;   // from now on the lesson belongs to the feed's thread
    }

    /** The lesson has come to its end by itself. */
    private void finish(Board shown) {
        if (shown != board) return;   // somebody has left it, or this was told twice
        Eye.Lesson lesson = shown.lesson;
        String failed = lesson.failed;
        if (failed == null) {
            EyeColours.learnt(this, lesson.eye);
            known = lesson.eye;
        }
        end(failed == null ? 0 : failed.equals("small") ? R.string.eye_small
                : failed.equals("moved") ? R.string.eye_moved : R.string.eye_blind);
        mark();
    }

    /** Takes the stripes away, whatever has ended them. problem: what went wrong, or 0. */
    private void end(int problem) {
        Board shown = board;
        if (shown == null) return;
        found = SystemClock.uptimeMillis();   // nobody has looked for the mark meanwhile
        board = null;
        Eye.Lesson lesson = shown.lesson;
        Log.i("TvHome.Eye", "the lesson is over at " + lesson.percent() + "%: " + (lesson.done() ? "learnt" : lesson.failed)
                + ", after " + (found - began) + " ms, sees " + lesson.eye.seesEdges() + "% of the edge, " + lesson.eye.late + " ms late");
        ((ViewGroup) shown.getParent()).removeView(shown);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (lights.known()) lights.setUp(null);
        this.problem = problem;
        refresh();
    }

    /** During the lesson only Back does something. It ends when the button comes up: else the page would hear that. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (board == null) return super.dispatchKeyEvent(event);
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) end(0);
        return true;
    }

    /** What the TV shows during the lesson, on the whole screen. */
    private static final class Board extends View {
        final Eye.Lesson lesson = new Eye.Lesson();
        private final Paint paint = new Paint();   // without soft edges: every pixel belongs to one place

        Board(Context ctx) {
            super(ctx);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int now = lesson.now, width = getWidth(), height = getHeight();
            for (int y = 0; y < Eye.HIGH; y++) {
                for (int x = 0; x < Eye.WIDE; x++) {
                    paint.setColor(0xFF000000 | Eye.Lesson.colour(now, x, y));
                    canvas.drawRect(x * width / Eye.WIDE, y * height / Eye.HIGH,
                            (x + 1) * width / Eye.WIDE, (y + 1) * height / Eye.HIGH, paint);
                }
            }
            if (!Eye.Lesson.marks(now)) return;
            part(canvas, Eye.GROUND, 0);
            for (int s = 0; s < Eye.SQUARES.length; s++) part(canvas, Eye.SQUARES[s], Eye.Lesson.mark(now, s));
        }

        /** A part of the place where the mark is. */
        private void part(Canvas canvas, float[] part, int colour) {
            float wide = (float) getWidth() / Eye.WIDE, high = (float) getHeight() / Eye.HIGH;
            float left = lesson.eye.mark % Eye.WIDE + part[0], top = lesson.eye.mark / Eye.WIDE + part[1];
            paint.setColor(0xFF000000 | colour);
            canvas.drawRect(Math.round(left * wide), Math.round(top * high),
                    Math.round((left + part[2]) * wide), Math.round((top + part[3]) * high), paint);
        }
    }
}
