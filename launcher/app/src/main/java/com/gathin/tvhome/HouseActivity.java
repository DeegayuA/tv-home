package com.gathin.tvhome;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.Locale;

/**
 * The dashboard of somebody's own Home Assistant, or a website the owner put on Home ({@link Sites}), full screen. A page asks
 * for its account itself, and WebView keeps the login: this app never sees it. A page is made for a finger or a mouse, so the
 * arrow keys move a pointer, OK is the finger (hold it for a long press), and at the edges the page scrolls. A website that
 * was made for a remote gets the arrows itself: holding OK there switches between the two, and each site keeps its way.
 */
public class HouseActivity extends Activity {
    static final String ADDRESS_KEY = "house_address";
    /** The extra with the key of the website to show. Without it this is Home Assistant. */
    static final String SITE = "site";
    /** The pointer's steps in dp: one press, and the longest while the button is held. */
    private static final int STEP = 28, LONGEST = 90;
    /** After so long without an arrow the pointer of a website goes, so that it does not stand in a video. */
    private static final long RESTS_MS = 4_000;
    /** OK held for so long on a website switches between the pointer and the arrows of the remote. */
    private static final long HOLD_MS = 600;

    private WebView web;
    private FrameLayout all;
    private View pointer;
    private float x, y;
    private long pressedAt;
    private boolean entered;
    /** The key of the website, or null: Home Assistant. */
    private String site;
    /** The arrows go to the website itself and there is no pointer: for a page that was made for a remote. */
    private boolean arrows;
    private PageLight light;
    /** A video of the page that has the whole screen, and the word to the page that it has it no longer. */
    private View film;
    private WebChromeClient.CustomViewCallback filmEnds;
    private final Runnable rest = () -> pointer.animate().alpha(0).setDuration(400);

    /** What somebody typed for Home Assistant, as an address. */
    static String address(String typed) {
        return address(typed, ":8123");
    }

    /** What somebody typed, as an address: a name or number in the house is http and gets this port when it has none (":8123"
     *  is Home Assistant's own, "" is none), a name on the internet is https. "": nothing that could be one. */
    static String address(String typed, String port) {
        String text = typed.trim();
        String small = text.toLowerCase(Locale.ROOT);
        if (small.startsWith("http://") || small.startsWith("https://")) return text;
        if (text.isEmpty() || text.contains("://") || text.contains(" ")) return "";
        int slash = text.indexOf('/');
        String server = slash < 0 ? text : text.substring(0, slash), path = slash < 0 ? "" : text.substring(slash);
        int colon = server.indexOf(':');
        String name = (colon < 0 ? server : server.substring(0, colon)).toLowerCase(Locale.ROOT);
        boolean inside = !name.contains(".")
                || name.matches("[\\d.]+|.*\\.(local|lan|home|internal|home\\.arpa)|(.*\\.)?fritz\\.box");
        return (inside ? "http://" : "https://") + server + (inside && colon < 0 ? port : "") + path;
    }

    static String address(Context ctx) {
        return ctx.getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).getString(ADDRESS_KEY, "");
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    @Override
    @SuppressLint("SetJavaScriptEnabled")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        site = getIntent().getStringExtra(SITE);
        Sites.Site shown = site == null ? null : Sites.find(this, site);
        if (site != null && shown == null) {   // its tile was removed in this moment
            finish();
            return;
        }
        try {
            web = new WebView(this);
        } catch (RuntimeException e) {   // a TV without WebView
            leave();
            return;
        }
        WebSettings may = web.getSettings();
        may.setJavaScriptEnabled(true);
        may.setDomStorageEnabled(true);   // the login
        may.setAllowFileAccess(false);
        may.setAllowContentAccess(false);
        if (shown != null) {
            setTitle(shown.name);
            may.setUseWideViewPort(true);   // a page made for a computer keeps its width and is made small enough
            may.setLoadWithOverviewMode(true);
            may.setSupportMultipleWindows(true);   // so that a page asks before it opens a window, and gets none
            // Else every return of the focus, as after a film on the full screen, moves the page's own focus to its first link.
            may.setNeedInitialFocus(false);
        }
        web.setBackgroundColor(Color.BLACK);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String scheme = String.valueOf(request.getUrl().getScheme());
                return !scheme.equals("http") && !scheme.equals("https");   // nothing opens another app
            }

            /** Back leaves the dashboard, and does not go to the login again. */
            @Override public void onPageFinished(WebView view, String url) {
                if (entered || site == null && url.contains("/auth/")) return;
                entered = true;
                view.clearHistory();
            }

            /** The page can be seen: from here on its history counts, and it gets the white ground that every browser
             *  gives. Many pages have black text and name no ground of their own. */
            @Override public void onPageCommitVisible(WebView view, String url) {
                if (site == null) return;
                view.setBackgroundColor(Color.WHITE);
                if (entered) return;
                entered = true;
                view.clearHistory();
            }

            /** A website that is there stays when one of its links leads nowhere. */
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (!request.isForMainFrame()) return;
                if (site == null || !entered) {
                    leave();
                    return;
                }
                Toast.makeText(HouseActivity.this, R.string.site_silent, Toast.LENGTH_LONG).show();   // Back leaves WebView's own words
            }

            /** Nothing is loaded from a server that cannot show who it is. A website only ends when it is that server itself:
             *  the pictures and advertisements of a page come from many others. */
            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                if (site == null || !entered && sameServer(error.getUrl(), view.getUrl())) leave();
            }

            /** The TV needed the memory. Without this answer Android would end the home screen too. */
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                finish();
                return true;
            }
        });
        if (site != null) web.setWebChromeClient(new WebChromeClient() {
            /** A video that asks for the whole screen gets it: over the page and under the pointer. */
            @Override public void onShowCustomView(View view, CustomViewCallback ends) {
                if (film != null) {
                    ends.onCustomViewHidden();
                    return;
                }
                film = view;
                filmEnds = ends;
                all.addView(view, 1, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
                view.requestFocus();   // the page is drawn in this view now, and the buttons of the remote reach it here
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }

            @Override public void onHideCustomView() {
                small();
            }

            /** There is no second window. A link that somebody pressed opens in this one, and what a page opens by itself
             *  is not shown. */
            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean pressed, Message answer) {
                if (pressed) view.requestFocusNodeHref(new Handler(Looper.getMainLooper(), found -> {
                    String link = found.getData().getString("url");
                    if (link != null && (link.startsWith("http://") || link.startsWith("https://"))) view.loadUrl(link);
                    return true;
                }).obtainMessage());
                return false;
            }
        });
        if (site != null) web.setDownloadListener((url, agent, disposition, type, length) -> {   // a file is no page
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
            if (!entered) finish();   // the address of the tile itself is one: nothing would ever show
        });
        all = new FrameLayout(this);
        all.addView(web);
        int size = dp(22);
        pointer = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xB3FFFFFF);
        dot.setStroke(dp(2), 0xCC000000);
        pointer.setBackground(dot);
        all.addView(pointer, new FrameLayout.LayoutParams(size, size));
        setContentView(all);
        all.post(() -> point(all.getWidth() / 2f, all.getHeight() / 2f));
        web.requestFocus();
        if (shown != null) {
            arrows = Sites.arrows(this, site);
            pointer.setVisibility(arrows ? View.INVISIBLE : View.VISIBLE);   // not GONE: it keeps its size, which point() needs
            light = new PageLight(this, false, () -> { });
            if (Sites.tellsHold(this)) Toast.makeText(this, R.string.site_hint, Toast.LENGTH_LONG).show();
        }
        web.loadUrl(shown == null ? address(this) : shown.address);
    }

    private static boolean sameServer(String one, String other) {
        return one == null || other == null
                || String.valueOf(Uri.parse(one).getHost()).equals(String.valueOf(Uri.parse(other).getHost()));
    }

    /** The video is a part of its page again. */
    private void small() {
        if (film == null) return;
        WebChromeClient.CustomViewCallback ends = filmEnds;
        all.removeView(film);
        web.requestFocus();
        film = null;
        filmEnds = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ends.onCustomViewHidden();
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private void leave() {
        Toast.makeText(this, site == null ? R.string.house_silent : R.string.site_silent, Toast.LENGTH_LONG).show();
        finish();
    }

    private void point(float toX, float toY) {
        x = Math.max(0, Math.min(web.getWidth() - 1, toX));
        y = Math.max(0, Math.min(web.getHeight() - 1, toY));
        pointer.setTranslationX(x - pointer.getWidth() / 2f);
        pointer.setTranslationY(y - pointer.getHeight() / 2f);
        if (site == null) return;
        pointer.removeCallbacks(rest);
        pointer.animate().cancel();
        pointer.setAlpha(1);
        pointer.postDelayed(rest, RESTS_MS);
    }

    private void finger(int action) {
        MotionEvent event = MotionEvent.obtain(pressedAt, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        (film != null ? film : web).dispatchTouchEvent(event);
        event.recycle();
    }

    /** OK on a website. Let go at once it is one touch of the finger, or the page's own OK when the arrows are the page's.
     *  Held, it switches between the pointer and the arrows. So nothing is pressed before the button is let go: a finger
     *  that stays down would mark the words of a page. */
    private void ok(KeyEvent event) {
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (down && event.getRepeatCount() == 0) {
            pressedAt = SystemClock.uptimeMillis();
        } else if (pressedAt == 0) {
            return;   // the press that opened this page from Home, or one that has switched already
        } else if (event.getEventTime() - pressedAt >= HOLD_MS) {   // not getDownTime: over HDMI-CEC every repeat has its own
            pressedAt = 0;
            arrows = !arrows;
            Sites.arrows(this, site, arrows);
            pointer.setVisibility(arrows ? View.INVISIBLE : View.VISIBLE);   // not GONE: it keeps its size, which point() needs
            if (!arrows) point(x, y);   // seen again, where it was
            Toast.makeText(this, arrows ? R.string.site_arrows : R.string.site_pointer, Toast.LENGTH_LONG).show();
        } else if (!down) {
            if (arrows) {
                super.dispatchKeyEvent(KeyEvent.changeAction(event, KeyEvent.ACTION_DOWN));
                super.dispatchKeyEvent(event);
            } else {
                pressedAt = SystemClock.uptimeMillis();
                finger(MotionEvent.ACTION_DOWN);
                finger(MotionEvent.ACTION_UP);
            }
            pressedAt = 0;
        }
    }

    private void scroll(int right, int down) {
        MotionEvent.PointerProperties mouse = new MotionEvent.PointerProperties();
        mouse.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords at = new MotionEvent.PointerCoords();
        at.x = x;
        at.y = y;
        at.setAxisValue(MotionEvent.AXIS_VSCROLL, -down);
        at.setAxisValue(MotionEvent.AXIS_HSCROLL, right);
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, new MotionEvent.PointerProperties[]{mouse},
                new MotionEvent.PointerCoords[]{at}, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        web.dispatchGenericMotionEvent(event);
        event.recycle();
    }

    /** The keyboard on the screen gets the buttons first, so this is only for the page. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        int key = event.getKeyCode(), right = 0, below = 0;
        if (arrows && key >= KeyEvent.KEYCODE_DPAD_UP && key <= KeyEvent.KEYCODE_DPAD_RIGHT) return super.dispatchKeyEvent(event);
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT: right = -1; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: right = 1; break;
            case KeyEvent.KEYCODE_DPAD_UP: below = -1; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: below = 1; break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (site != null) {
                    ok(event);
                } else if (down && event.getRepeatCount() == 0) {
                    pressedAt = SystemClock.uptimeMillis();
                    finger(MotionEvent.ACTION_DOWN);
                } else if (!down && pressedAt != 0) {
                    finger(MotionEvent.ACTION_UP);
                    pressedAt = 0;
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (down) return true;
                if (film != null) small();
                else if (web.canGoBack()) web.goBack();
                else finish();
                return true;
            default:
                return super.dispatchKeyEvent(event);
        }
        if (!down) return true;
        float step = dp(Math.min(LONGEST, STEP + 6 * event.getRepeatCount())), oldX = x, oldY = y;
        point(x + right * step, y + below * step);
        if (x == oldX && y == oldY) scroll(right, below);
        return true;
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (light != null) light.stop();
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
        if (light != null) light.start();
    }

    /** A website does not go on behind another app, where its video would still be heard. Under the screen saver and while
     *  the TV sleeps it waits. */
    @Override
    protected void onStop() {
        super.onStop();
        if (site != null && !HomeKeyService.dreams() && getSystemService(PowerManager.class).isInteractive()) finish();
    }

    @Override
    protected void onDestroy() {
        if (light != null) light.close();
        if (pointer != null) pointer.removeCallbacks(rest);
        if (web != null) {
            ((FrameLayout) web.getParent()).removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }
}
