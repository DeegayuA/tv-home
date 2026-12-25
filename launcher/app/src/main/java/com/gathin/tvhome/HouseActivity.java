package com.gathin.tvhome;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.Locale;

/**
 * The dashboard of somebody's own Home Assistant, full screen. Its page asks for the account itself, and WebView keeps the
 * login: this app never sees it. The page is made for a finger or a mouse, so the arrow keys move a pointer, OK is the
 * finger (hold it for a long press), and at the edges the page scrolls.
 */
public class HouseActivity extends Activity {
    static final String ADDRESS_KEY = "house_address";
    /** The pointer's steps in dp: one press, and the longest while the button is held. */
    private static final int STEP = 28, LONGEST = 90;

    private WebView web;
    private View pointer;
    private float x, y;
    private long pressedAt;
    private boolean entered;

    /** What somebody typed, as an address: a name or number in the house is http and Home Assistant's own port, a name on the
     *  internet is https. "": nothing that could be one. */
    static String address(String typed) {
        String text = typed.trim();
        String small = text.toLowerCase(Locale.ROOT);
        if (small.startsWith("http://") || small.startsWith("https://")) return text;
        if (text.isEmpty() || text.contains("://") || text.contains(" ")) return "";
        int slash = text.indexOf('/');
        String server = slash < 0 ? text : text.substring(0, slash), path = slash < 0 ? "" : text.substring(slash);
        int colon = server.indexOf(':');
        String name = (colon < 0 ? server : server.substring(0, colon)).toLowerCase(Locale.ROOT);
        boolean inside = !name.contains(".") || name.endsWith(".local") || name.matches("[\\d.]+");
        return (inside ? "http://" : "https://") + server + (inside && colon < 0 ? ":8123" : "") + path;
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
        web.setBackgroundColor(Color.BLACK);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String scheme = String.valueOf(request.getUrl().getScheme());
                return !scheme.equals("http") && !scheme.equals("https");   // nothing opens another app
            }

            /** Back leaves the dashboard, and does not go to the login again. */
            @Override public void onPageFinished(WebView view, String url) {
                if (entered || url.contains("/auth/")) return;
                entered = true;
                view.clearHistory();
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) leave();
            }

            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                leave();
            }

            /** The TV needed the memory. Without this answer Android would end the home screen too. */
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                finish();
                return true;
            }
        });
        FrameLayout all = new FrameLayout(this);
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
        web.loadUrl(address(this));
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private void leave() {
        Toast.makeText(this, R.string.house_silent, Toast.LENGTH_LONG).show();
        finish();
    }

    private void point(float toX, float toY) {
        x = Math.max(0, Math.min(web.getWidth() - 1, toX));
        y = Math.max(0, Math.min(web.getHeight() - 1, toY));
        pointer.setTranslationX(x - pointer.getWidth() / 2f);
        pointer.setTranslationY(y - pointer.getHeight() / 2f);
    }

    private void finger(int action) {
        MotionEvent event = MotionEvent.obtain(pressedAt, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        web.dispatchTouchEvent(event);
        event.recycle();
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
        int right = 0, below = 0;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT: right = -1; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: right = 1; break;
            case KeyEvent.KEYCODE_DPAD_UP: below = -1; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: below = 1; break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (down && event.getRepeatCount() == 0) {
                    pressedAt = SystemClock.uptimeMillis();
                    finger(MotionEvent.ACTION_DOWN);
                } else if (!down && pressedAt != 0) {
                    finger(MotionEvent.ACTION_UP);
                    pressedAt = 0;
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (!down && web.canGoBack()) web.goBack();
                else if (!down) finish();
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
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            ((FrameLayout) web.getParent()).removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }
}
