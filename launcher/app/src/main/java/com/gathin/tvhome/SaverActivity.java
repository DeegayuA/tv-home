package com.gathin.tvhome;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

/** The screensaver LofiDream at once, from its page (SaverSettingsActivity). */
public class SaverActivity extends Activity {
    /** It is on the screen: Home is in front and nobody presses a button, but the lights are of use. */
    static boolean shown;

    private LofiDream.Show show;
    private int[] colours;
    /** Nobody came for hours: now the TV may sleep, and its lights and the internet with it. */
    private final Runnable enough = () -> getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.dream_lofi);
        // Else the TV's own screen saver comes over this one, or standby.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE);
        show = new LofiDream.Show(getWindow(), this::finish);
    }

    @Override
    protected void onResume() {
        super.onResume();
        shown = true;
        colours = Lights.of(this).colours();
        show.start();
        getWindow().getDecorView().postDelayed(enough, 4 * 3_600_000L);
    }

    @Override
    protected void onPause() {
        shown = false;
        show.stop();
        getWindow().getDecorView().removeCallbacks(enough);
        Lights.of(this).home(colours);   // Home shows the picture from before, and does not tell its colours again
        super.onPause();
        finish();   // never left behind in the back stack
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return show.key(event) || super.dispatchKeyEvent(event);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }
}
