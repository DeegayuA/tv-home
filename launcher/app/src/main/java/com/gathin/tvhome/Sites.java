package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.view.KeyEvent;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Websites the owner put on Home as tiles. Each keeps its key ("site1", "site2", …) for good, so its place on Home stays when
 * its name or its address changes. A tile opens the site full screen in {@link HouseActivity}.
 */
final class Sites {
    private static final String KEY = "sites";
    /** Set once somebody has held OK on a website: from then on no page says that it can be done. */
    private static final String HELD = "site_held";

    static final class Site {
        final String key, address, name;

        Site(String key, String address, String name) {
            this.key = key;
            this.address = address;
            this.name = name;
        }
    }

    private Sites() {
    }

    /** Is this the key of a website's tile? No app has such a name: the name of a package has a dot. */
    static boolean is(String key) {
        return key != null && key.matches("site\\d+");
    }

    /** A line is a site: key, tab, address, tab, name. A line that is none is left out. */
    static List<Site> decode(String saved) {
        List<Site> all = new ArrayList<>();
        for (String line : saved.split("\n")) {
            String[] part = line.split("\t", 3);
            if (part.length == 3 && is(part[0]) && !part[1].isEmpty()) all.add(new Site(part[0], part[1], part[2]));
        }
        return all;
    }

    static String encode(List<Site> all) {
        StringBuilder text = new StringBuilder();
        for (Site site : all) text.append(site.key).append('\t').append(site.address).append('\t').append(site.name).append('\n');
        return text.toString();
    }

    /** The first number that no site has. */
    static String freeKey(List<Site> all) {
        for (int number = 1; ; number++) {
            String key = "site" + number;
            boolean taken = false;
            for (Site site : all) taken |= site.key.equals(key);
            if (!taken) return key;
        }
    }

    /** The name of a tile that nobody named: the server, without "www.". */
    static String title(String address) {
        String server = address.replaceFirst("^[a-zA-Z]+://", "").replaceFirst("[/:?#].*$", "");
        return server.startsWith("www.") ? server.substring(4) : server;
    }

    /**
     * The list with one site more (key null), or with the site of this key changed.
     *
     * @return null when what was typed is no address
     */
    static List<Site> with(List<Site> all, String key, String name, String typed) {
        String address = HouseActivity.address(typed, "");
        if (address.matches("(?s).*\\s.*") || title(address).isEmpty()) return null;   // white space would break the lines
        String clean = name.replaceAll("\\s+", " ").trim();
        Site fresh = new Site(key == null ? freeKey(all) : key, address, clean.isEmpty() ? title(address) : clean);
        List<Site> next = new ArrayList<>();
        boolean known = false;
        for (Site site : all) {
            known |= site.key.equals(fresh.key);
            next.add(site.key.equals(fresh.key) ? fresh : site);
        }
        if (!known) next.add(fresh);
        return next;
    }

    static List<Site> all(Context ctx) {
        return decode(choices(ctx).getString(KEY, ""));
    }

    static Site find(Context ctx, String key) {
        for (Site site : all(ctx)) if (site.key.equals(key)) return site;
        return null;
    }

    /** The tile goes, and with it the name it was given on Home. */
    static void remove(Context ctx, String key) {
        List<Site> all = all(ctx);
        all.removeIf(site -> site.key.equals(key));
        choices(ctx).edit().putString(KEY, encode(all)).remove(key + "_arrows").apply();   // the next site gets this key
        HdmiTiles.rename(ctx, key, "");
    }

    /** Do the arrows of the remote go to this website itself (true), or do they move a pointer over it? */
    static boolean arrows(Context ctx, String key) {
        return choices(ctx).getBoolean(key + "_arrows", false);
    }

    /** Somebody held OK on this website, and this is its way from now on. */
    static void arrows(Context ctx, String key, boolean itself) {
        choices(ctx).edit().putBoolean(key + "_arrows", itself).putBoolean(HELD, true).apply();
    }

    /** Has nobody held OK on a website yet? Then a page says that it can be done. */
    static boolean tellsHold(Context ctx) {
        return !choices(ctx).getBoolean(HELD, false);
    }

    /** The name of a site's tile on Home, as AppAdapter gives it and MainActivity looks for it. */
    static String tile(String key) {
        return key + "/page";
    }

    /** Asks for the address and the name of a new tile (key null) or of the one to change. Once it is saved, {@code then}
     *  gets its key. The tick of the keyboard on the screen saves too: so nobody has to find the way from the keyboard to OK. */
    static void ask(Activity page, String key, Consumer<String> then) {
        Site old = key == null ? null : find(page, key);
        EditText address = new EditText(page), name = new EditText(page);
        address.setSingleLine();
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint(R.string.site_address);
        name.setSingleLine();
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        name.setHint(R.string.site_name);
        if (old != null) {
            address.setText(old.address);
            name.setText(HdmiTiles.name(page, key, old.name));
        }
        LinearLayout fields = new LinearLayout(page);
        fields.setOrientation(LinearLayout.VERTICAL);
        int side = Math.round(20 * page.getResources().getDisplayMetrics().density);
        fields.setPadding(side, 0, side, 0);
        fields.addView(address);
        fields.addView(name);
        AlertDialog ask = new AlertDialog.Builder(page)
                .setTitle(old == null ? R.string.site_add : R.string.site_change)
                .setMessage(R.string.site_about)
                .setView(fields)
                .setPositiveButton(android.R.string.ok, null)   // its work is set below: a wrong address keeps the question open
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        Runnable save = () -> {
            List<Site> all = all(page);
            String saved = key == null ? freeKey(all) : key;
            List<Site> next = with(all, saved, name.getText().toString(), address.getText().toString());
            if (next == null) {
                Toast.makeText(page, R.string.site_wrong, Toast.LENGTH_LONG).show();
                return;
            }
            choices(page).edit().putString(KEY, encode(next)).apply();
            HdmiTiles.rename(page, saved, "");   // the name typed here is the name of the tile now
            ask.dismiss();
            then.accept(saved);
        };
        ask.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> save.run());
        for (EditText field : new EditText[]{address, name}) field.setOnEditorActionListener((v, action, event) -> {
            if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) save.run();   // a real key comes twice: down and up
            return true;
        });
    }

    private static SharedPreferences choices(Context ctx) {
        return ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
    }
}
