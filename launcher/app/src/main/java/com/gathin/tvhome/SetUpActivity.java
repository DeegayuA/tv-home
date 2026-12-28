package com.gathin.tvhome;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * "Set up this TV": what only the owner can allow, each step with the page or the question of Android that does it. TVs
 * keep these pages in different places and some have none; tools/install.sh does the same from a computer. Nothing runs
 * here: the TV is asked how it stands when this page comes up, and again each time the owner comes back to it.
 */
public final class SetUpActivity extends Activity {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    private static final String SAVER = "com.gathin.tvhome.LofiDream", LIGHTS = "com.gathin.tvhome.LightsActivity";
    /** Android's TV settings have this page, but do not say so to other apps. */
    static final ComponentName SAVER_PAGE = new ComponentName("com.android.tv.settings",
            "com.android.tv.settings.device.display.daydream.DaydreamActivity");

    /** One line of the page. */
    private final class Step {
        final ViewGroup row;
        final TextView why, state;
        final CharSequence reason;
        /** What to choose on the page that opens. */
        final String how;
        final IntSupplier look;
        final String elsewhere;
        /** What stands at the left while this step is selected. */
        String hint;
        /** Its state, one of three texts; 0 before the first look. */
        int now;
        /** Android does not ask for this right any more. */
        boolean refused;

        /**
         * @param elsewhere what to say when this TV has no page for the step
         * @param look      says how the TV stands, as one of the three texts
         * @param open      opens what solves the step; false when this TV has nothing for it
         */
        Step(int id, String how, String elsewhere, IntSupplier look, Predicate<Step> open) {
            row = findViewById(id);
            ViewGroup words = (ViewGroup) row.getChildAt(1);
            why = (TextView) words.getChildAt(1);
            state = (TextView) row.getChildAt(2);
            reason = why.getText();
            this.how = hint = how;
            this.look = look;
            this.elsewhere = elsewhere;
            steps.add(this);
            ((TextView) row.getChildAt(0)).setText(String.format(Locale.getDefault(), "%d", steps.size()));
            row.setVisibility(View.VISIBLE);
            row.setOnClickListener(v -> {
                if (!open.test(this)) say(R.string.set_up_computer, elsewhere);
            });
            row.setOnFocusChangeListener((v, focused) -> {
                if (focused) hintView.setText(hint);
                v.animate().scaleX(focused ? 1.02f : 1f).scaleY(focused ? 1.02f : 1f).setDuration(growMs);
            });
        }

        void say(int line, String more) {
            why.setText(line);
            hint = more;
            if (row.isFocused()) hintView.setText(hint);
        }

        CharSequence name() {
            return ((TextView) ((ViewGroup) row.getChildAt(1)).getChildAt(0)).getText();
        }

        boolean isOpen() {
            return now == R.string.set_up_open;
        }

        void read() {
            int before = now;
            try {
                now = look.getAsInt();
            } catch (SecurityException secret) {   // a TV that keeps the answer to itself
                now = R.string.set_up_open;
            }
            if (now == before) return;
            boolean done = now == R.string.set_up_done;
            state.setText(now);
            state.setTextColor(done ? 0xFF7BE09A : 0x99FFFFFF);
            state.setCompoundDrawablesRelativeWithIntrinsicBounds(done ? R.drawable.setup_done : 0, 0, 0, 0);
            if (!isOpen()) {   // whatever was in the way has been solved
                refused = false;
                why.setText(reason);
                hint = how;
            }
            if (!done || before == 0) return;
            state.setAlpha(0f);
            state.setScaleX(0.8f);
            state.setScaleY(0.8f);
            state.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ringMs());
        }
    }

    private final List<Step> steps = new ArrayList<>();
    private TextView hintView;
    private ProgressBar ring;
    private int growMs;
    /** This app is the home of the TV; its helper for the Home button is on; the TV's own home goes before any other, whatever
     *  somebody chooses (Google TV). */
    private boolean home, helper, outranks;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_set_up);
        hintView = findViewById(R.id.setUpHow);
        ring = findViewById(R.id.setUpRing);
        Config config = Config.load(this);
        growMs = !config.animations ? 0 : config.reducedMotion ? Motion.REDUCED_MS : 160;

        String app = getString(R.string.app_name), ask = getString(R.string.set_up_ask_how);
        // Where the TV keeps its own home, the helper sends the Home button here. On all others this one shall be chosen: then
        // the TV's own does not come up first. The helper also tells the lights what is on.
        new Step(R.id.setUpHome, getString(R.string.set_up_home_how, app), "",
                () -> helper && outranks ? R.string.set_up_not_needed : stateOf(home), this::openHome);
        new Step(R.id.setUpButton, getString(R.string.set_up_button_how, getString(R.string.home_key_name)), lookFor(R.string.set_up_accessibility),
                () -> home && !helper && !Lights.of(this).on() ? R.string.set_up_not_needed : stateOf(helper),
                step -> agreed(step, R.string.set_up_button_consent, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        new Step(R.id.setUpLists, ask, lookFor(R.string.quick_apps),
                () -> stateOf(OwnLists.allowed(this)), step -> ask(step, OwnLists.PERMISSION));
        if (Build.VERSION.SDK_INT >= 27) new Step(R.id.setUpPlaying, getString(R.string.set_up_playing_how, app), lookFor(R.string.set_up_notifications),
                () -> stateOf(NowPlaying.allowed(this)),
                step -> agreed(step, R.string.set_up_playing_consent, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        new Step(R.id.setUpFilms, ask, lookFor(R.string.quick_apps),
                () -> stateOf(checkSelfPermission(films()[0]) == PackageManager.PERMISSION_GRANTED), step -> ask(step, films()));
        new Step(R.id.setUpSaver, getString(R.string.set_up_saver_how, saverName()), lookFor(R.string.set_up_saver),
                () -> stateOf(isSaver()),
                step -> openSystem(step.how, new Intent("android.settings.DREAM_SETTINGS"), new Intent().setComponent(SAVER_PAGE)));
        Intent lights = new Intent().setClassName(this, LIGHTS);
        if (lights.resolveActivityInfo(getPackageManager(), 0) != null) new Step(R.id.setUpLights, getString(R.string.set_up_lights_how), "",
                () -> stateOf(Lights.of(this).on()), step -> open(lights));
        ring.setMax(steps.size() * 100);
    }

    /** Reads every state again. The next open step is selected, or the same one while it is still open. */
    @Override
    protected void onResume() {
        super.onResume();
        findViewById(android.R.id.content).setAlpha(1f);
        readHome();
        helper = helperOn();
        int ready = 0, at = 0;
        for (Step step : steps) {
            step.read();
            if (!step.isOpen()) ready++;
            if (step.row.isFocused()) at = steps.indexOf(step);
        }
        if (outranked()) refuseHome(steps.get(0));
        for (int i = 0; i < steps.size() && !steps.get(at).isOpen(); i++) at = (at + 1) % steps.size();
        steps.get(at).row.requestFocus();

        boolean all = ready == steps.size();
        hintView.setText(all ? getString(R.string.set_up_ready) : steps.get(at).hint);
        ((TextView) findViewById(R.id.setUpCount)).setText(all ? getString(R.string.set_up_all) : getString(R.string.set_up_progress, ready, steps.size()));
        ObjectAnimator.ofInt(ring, "progress", ready * 100).setDuration(ringMs()).start();
    }

    /** Where a TV has it that does not let apps open the page. */
    private String lookFor(int word) {
        return getString(R.string.set_up_look_for, getString(word));
    }

    private int ringMs() {
        return growMs * 3 / 2;
    }

    // ---- how the TV stands -----------------------------------------------------------------------

    private static int stateOf(boolean done) {
        return done ? R.string.set_up_done : R.string.set_up_open;
    }

    private void readHome() {
        ResolveInfo now = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        String app = now == null ? "" : now.activityInfo.packageName;
        home = getPackageName().equals(app);
        outranks = !home && now != null && (now.priority > 0 || getString(R.string.stock_home_redirect).equals(app));
    }

    /** The owner has chosen this home and the TV opens its own all the same: Google TV gives its own a higher rank. */
    private boolean outranked() {
        if (home || Build.VERSION.SDK_INT < 29) return false;
        RoleManager roles = getSystemService(RoleManager.class);
        return roles != null && roles.isRoleHeld(RoleManager.ROLE_HOME);
    }

    private boolean helperOn() {
        return helperOn(this);
    }

    private static boolean helperOn(Context ctx) {
        return chosen(ctx, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).anyMatch(new ComponentName(ctx, HomeKeyService.class)::equals);
    }

    /** True once, on a TV where this app is new and nobody has set it up from a computer: then this page comes by itself. */
    static boolean isDue(Context ctx) {
        SharedPreferences settings = ctx.getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        if (settings.getBoolean("set_up_seen", false)) return false;
        settings.edit().putBoolean("set_up_seen", true).apply();
        try {
            PackageInfo app = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return app.firstInstallTime == app.lastUpdateTime && !helperOn(ctx);
        } catch (PackageManager.NameNotFoundException | SecurityException unknown) {
            return false;
        }
    }

    /** Any screen saver of this app will do: the owner may like the clock better. */
    private boolean isSaver() {
        return Settings.Secure.getInt(getContentResolver(), "screensaver_enabled", 1) != 0
                && chosen("screensaver_components").anyMatch(saver -> getPackageName().equals(saver.getPackageName()));
    }

    /** The parts of apps that one of Android's settings names. */
    private Stream<ComponentName> chosen(String setting) {
        return chosen(this, setting);
    }

    private static Stream<ComponentName> chosen(Context ctx, String setting) {
        String list = Settings.Secure.getString(ctx.getContentResolver(), setting);
        return list == null ? Stream.empty()
                : Stream.of(list.split("[:,]")).map(ComponentName::unflattenFromString).filter(part -> part != null);
    }

    /** What the TV calls this app's screen saver in its list. */
    private String saverName() {
        PackageManager pm = getPackageManager();
        try {
            return pm.getServiceInfo(new ComponentName(this, SAVER), 0).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException onlyTheClock) {
            return getString(R.string.dream_name);
        }
    }

    /** What "My films" needs to see the films of other apps; before Android 11 also to keep films of its own. */
    private static String[] films() {
        return Build.VERSION.SDK_INT >= 33 ? new String[]{Manifest.permission.READ_MEDIA_VIDEO}
                : Build.VERSION.SDK_INT >= 30 ? new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}
                : new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE};
    }

    // ---- what solves a step ----------------------------------------------------------------------

    /** Not through HomeSettingsActivity, which does not tell when the TV has no such page. Android 8 and 9 only have an
     *  empty one. Android 14 shows a panel that lets this page through, so it is dark until onResume. */
    private boolean openHome(Step step) {
        if (openSystem(step.how, new Intent(Settings.ACTION_HOME_SETTINGS))) findViewById(android.R.id.content).setAlpha(0f);
        else refuseHome(step);
        return true;
    }

    private void refuseHome(Step step) {
        step.say(R.string.set_up_home_refused, getString(R.string.set_up_home_refused_how));
    }

    /** Android's question. It asks twice at most. After that only the app's page helps, as it does to take a right back. */
    private boolean ask(Step step, String... rights) {
        if (step.isOpen() && !step.refused) {
            try {
                requestPermissions(rights, steps.indexOf(step));
                return true;
            } catch (ActivityNotFoundException notHere) {   // a TV that cannot ask
                return false;
            }
        }
        Intent page = SystemSettings.appInfo(this, getPackageName());
        return page != null && openSystem(getString(R.string.set_up_permissions_how), page);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] rights, int[] answers) {
        // No answer at all: something else came in front of the question.
        if (answers.length == 0 || answers[0] == PackageManager.PERMISSION_GRANTED || shouldShowRequestPermissionRationale(rights[0])) return;
        Step step = steps.get(request);
        step.refused = true;
        step.say(R.string.set_up_refused, getString(R.string.set_up_permissions_how));
    }

    /** Says what the app will see and why, and opens Android's page only after "Agree": Google Play asks for that, and Back
     *  is no yes. Who comes to switch it off is not asked. */
    private boolean agreed(Step step, int what, Intent page) {
        if (step.now == R.string.set_up_done) return openSystem(step.how, page);
        new AlertDialog.Builder(this)
                .setTitle(step.name())
                .setMessage(what)
                .setPositiveButton(R.string.set_up_agree, (dialog, which) -> {
                    if (!openSystem(step.how, page)) step.say(R.string.set_up_computer, step.elsewhere);
                })
                .setNegativeButton(R.string.set_up_not_now, null)
                .show();
        return true;
    }

    /** With a reminder of what to choose there: this page is out of sight then. */
    private boolean openSystem(String how, Intent... pages) {
        if (!open(pages)) return false;
        Toast.makeText(this, how, Toast.LENGTH_LONG).show();
        return true;
    }

    /** Pages that are only there for a test of Android close at once. One that is not found may only be hidden from us. */
    private boolean isEmpty(Intent page) {
        ResolveInfo found = getPackageManager().resolveActivity(page, 0);
        return found != null && found.activityInfo.name.matches(".*(Stub|CTSDummy).*");
    }

    /** Opens the first of these pages that this TV has. */
    private boolean open(Intent... pages) {
        for (Intent page : pages) {
            if (isEmpty(page)) continue;
            try {
                startActivity(page);
                return true;
            } catch (ActivityNotFoundException | SecurityException notHere) {   // then the next one
            }
        }
        return false;
    }
}
