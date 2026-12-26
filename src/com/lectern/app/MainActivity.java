package com.lectern.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import com.lectern.core.BookText;
import com.lectern.core.Books;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipFile;

/** The whole app: a bar, the text, and panels that cover the text. Nothing is animated. */
public class MainActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int PICK_FILE = 1, ASK_HOME = 2, MOST_RESULTS = 500;
    private static final int[] SIZES = {16, 18, 20, 22, 25, 28, 32, 37, 43};

    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private Library library;
    private List<Library.Entry> bibles;
    private Library.Entry bible;
    private Style style;
    private int size, book, chapter, verse;
    private boolean night, settingsNext, home;
    private FrameLayout body;
    private LinearLayout bar;
    private TextView title;
    private Reader reader;
    private View panel;
    private String lastSearch = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("reader", MODE_PRIVATE);
        library = new Library(this);
        try {
            library.unpack(getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime);
        } catch (Exception e) {
            android.util.Log.e("Lectern", "built-in Bibles", e);
        }
        bibles = library.list();
        String wanted = prefs.getString("bible", "bsb.bible");
        for (Library.Entry e : bibles) if (bible == null || e.file.getName().equals(wanted)) bible = e;
        book = prefs.getInt("book", 43);
        chapter = prefs.getInt("chapter", 1);
        verse = prefs.getInt("verse", 1);
        size = Math.min(SIZES.length - 1, prefs.getInt("size", 3));
        night = prefs.getBoolean("night", false);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean was = home;
        home = isHome();
        // Coming back from Android's Home settings: show the new choice.
        if (was != home && panel != null && "settings".equals(panel.getTag())) settings();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Pressing Home while Lectern is the Home screen goes back to the text.
        if (intent.hasCategory(Intent.CATEGORY_HOME)) close();
    }

    @Override
    protected void onPause() {
        super.onPause();
        remember();
        save();
    }

    /** Also called when a setting changes: a tablet that loses power never pauses the app. */
    private void save() {
        prefs.edit().putString("bible", bible == null ? "" : bible.file.getName()).putInt("book", book).putInt("chapter", chapter)
            .putInt("verse", verse).putInt("size", size).putBoolean("night", night).apply();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        work.shutdownNow();
    }

    /** Builds the screen for the current settings. */
    private void build() {
        style = new Style(this, SIZES[size], night);
        getWindow().setBackgroundDrawable(new ColorDrawable(style.paper));
        getWindow().setStatusBarColor(style.bar);
        getWindow().setNavigationBarColor(style.bar);
        getWindow().getDecorView().setSystemUiVisibility(night ? 0
            : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        bar = new LinearLayout(this);
        bar.setBackgroundColor(style.bar);
        barButton("\u2039", "Previous chapter", 30, 0, v -> step(-1));
        title = barButton("", "Choose a book and chapter", 25, 1, v -> chooseBook());
        title.setTypeface(style.name());
        title.setFontFeatureSettings("lnum");
        barButton("\u203a", "Next chapter", 30, 0, v -> step(1));
        small(barButton(bible == null ? "" : bible.abbreviation, "Choose a Bible", 14, 0, v -> chooseBible()));
        small(barButton("Search", "Search", 14, 0, v -> search()));
        barButton("Aa", "Text size, night page and settings", 25, 0, v -> settings()).setTypeface(style.name());
        root.addView(bar, new LinearLayout.LayoutParams(MATCH, style.dp(56)));
        View edge = new View(this);
        edge.setBackgroundColor(style.line);
        root.addView(edge, new LinearLayout.LayoutParams(MATCH, Math.max(1, style.dp(1))));
        body = new FrameLayout(this);
        reader = new Reader(this, c -> title.setText(Books.chapter(book, c) + " \u25be"));
        body.addView(reader, new FrameLayout.LayoutParams(MATCH, MATCH));
        root.addView(body, new LinearLayout.LayoutParams(MATCH, 0, 1));
        panel = null;
        setContentView(root);
        // The text needs the width; it changes when the screen turns.
        reader.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) {
                if (reader.page() != null) remember();
                v.post(() -> {
                    open(book, chapter, verse);
                    if (settingsNext) settings();
                    settingsNext = false;
                });
            }
        });
    }

    private TextView barButton(String text, String says, int dp, int weight, View.OnClickListener tap) {
        TextView b = text(text, dp, style.ink);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine();
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setMinWidth(style.dp(58));
        b.setPadding(style.dp(12), 0, style.dp(12), 0);
        b.setContentDescription(says);
        b.setBackground(press());
        b.setOnClickListener(tap);
        bar.addView(b, new LinearLayout.LayoutParams(weight == 0 ? WRAP : 0, MATCH, weight));
        return b;
    }

    private TextView text(String words, float dp, int color) {
        TextView t = new TextView(this);
        t.setText(words);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, dp);
        t.setTextColor(color);
        return t;
    }

    private TextView text(String words, float dp, int color, Typeface face) {
        TextView t = text(words, dp, color);
        if (face != null) t.setTypeface(face);
        return t;
    }

    /** Small spaced capitals, as on solafide.dev. */
    private TextView small(TextView t) {
        t.setTypeface(style.label());
        t.setAllCaps(true);
        t.setLetterSpacing(.14f);
        return t;
    }

    /** Pressed colour without the usual ripple. */
    private StateListDrawable press() {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_pressed}, new ColorDrawable(style.press));
        s.addState(new int[0], new ColorDrawable(0));
        return s;
    }

    // ---- reading

    private void remember() {
        if (reader == null || reader.page() == null || reader.getChildCount() == 0) return;
        chapter = reader.chapter();
        verse = reader.verse();
    }

    private void open(int newBook, int newChapter, int newVerse) {
        if (bible == null || reader.getWidth() == 0) return;
        close();
        book = newBook;
        chapter = newChapter;
        verse = newVerse;
        int width = Math.min(reader.getWidth() - style.dp(48), style.dp(SIZES[size] * 34));
        Page now = reader.page();
        if (now != null && now.book == book && now.style == style && now.width == width && reader.getTag() == bible) {
            reader.go(chapter, verse);
        } else {
            String words = null;
            try { words = Library.book(bible, book); } catch (IOException e) { android.util.Log.e("Lectern", "read", e); }
            if (words == null) words = "C1\nM" + Books.name(book) + " is not in this Bible.";
            reader.setTag(bible);
            reader.show(new Page(book, words, style, width), chapter, verse);
        }
        title.setText(Books.chapter(book, now(chapter)) + " \u25be");
    }

    private int now(int c) { return Math.min(c, reader.page().lastChapter()); }

    private void step(int by) {
        if (reader.page() == null) return;
        int c = reader.chapter() + by;
        if (c > reader.page().lastChapter()) {
            if (book < Books.COUNT) open(book + 1, 1, 1);
        } else if (c < 1) {
            if (book > 1) open(book - 1, 999, 1);
        } else open(book, c, 1);
    }

    // ---- panels

    private void show(View v) {
        if (panel != null) body.removeView(panel);
        else remember();
        panel = v;
        v.setBackgroundColor(style.paper);
        v.setClickable(true);
        body.addView(v, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    private boolean close() {
        if (panel == null) return false;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(panel.getWindowToken(), 0);
        body.removeView(panel);
        panel = null;
        return true;
    }

    @Override
    public void onBackPressed() {
        // As the Home screen there is nowhere to go back to.
        if (!close() && !home) moveTaskToBack(true);
    }

    private LinearLayout column(int pad) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(style.dp(pad), style.dp(pad), style.dp(pad), style.dp(pad));
        return c;
    }

    private View scroll(View inside) {
        ScrollView s = new ScrollView(this);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.addView(inside, new FrameLayout.LayoutParams(MATCH, WRAP));
        return s;
    }

    private TextView label(String words) {
        TextView t = small(text(words, 13, style.accent));
        t.setPadding(style.dp(4), style.dp(14), 0, style.dp(8));
        return t;
    }

    private void chooseBook() {
        if (panel != null && "books".equals(panel.getTag())) { close(); return; }
        LinearLayout c = column(12);
        String[] old = java.util.Arrays.copyOfRange(Books.NAMES, 0, 39), young = java.util.Arrays.copyOfRange(Books.NAMES, 39, 66);
        c.addView(label("Old Testament"));
        c.addView(new Tiles(this, style, old, 4, 50, 18, book - 1, i -> chooseChapter(i + 1)));
        c.addView(label("New Testament"));
        c.addView(new Tiles(this, style, young, 4, 50, 18, book - 40, i -> chooseChapter(i + 40)));
        View v = scroll(c);
        v.setTag("books");
        show(v);
    }

    private void chooseChapter(int b) {
        int count = 1;
        try {
            String words = Library.book(bible, b);
            if (words != null) {
                int at = words.lastIndexOf("\nC");
                if (at >= 0) count = Integer.parseInt(words.substring(at + 2, words.indexOf('\n', at + 2)));
            }
        } catch (IOException e) {
            android.util.Log.e("Lectern", "chapters", e);
        }
        if (count == 1) { open(b, 1, 1); return; }
        String[] numbers = new String[count];
        for (int i = 0; i < count; i++) numbers[i] = "" + (i + 1);
        LinearLayout c = column(12);
        c.addView(label(Books.name(b)));
        c.addView(new Tiles(this, style, numbers, count > 60 ? 8 : 6, 60, 22, b == book ? chapter - 1 : -1, i -> open(b, i + 1, 1)));
        show(scroll(c));
    }

    private void chooseBible() {
        LinearLayout c = column(12);
        for (Library.Entry e : bibles) {
            TextView row = row(e.name, e.notice, e == bible);
            row.setOnClickListener(v -> use(e));
            if (!e.builtIn) row.setOnLongClickListener(v -> { remove(e); return true; });
            c.addView(row);
        }
        TextView add = row("Add a Bible\u2026", "From a file you have copied to this tablet", false);
        add.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                // Otherwise the picker opens on recent pictures, which hides Bible files.
                .putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, android.net.Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"));
            try { startActivityForResult(pick, PICK_FILE); } catch (android.content.ActivityNotFoundException e) { message("This tablet has no file picker."); }
        });
        c.addView(add);
        TextView help = text("Lectern opens OSIS files (.xml), SWORD modules (.zip), USFM files and MySword Bibles that are not locked.\n\n"
            + "CrossWire offers the ESV as a SWORD module. Download it on a computer from crosswire.org/~dmsmith/esv, "
            + "copy the .zip to this tablet with a USB cable, then add it here.\n\n"
            + "To remove a Bible you added, press and hold it.", 16, style.quiet);
        help.setPadding(style.dp(12), style.dp(24), style.dp(12), 0);
        help.setLineSpacing(0, 1.15f);
        c.addView(help);
        show(scroll(c));
    }

    private TextView row(String name, String under, boolean here) {
        SpannableString s = new SpannableString(name + (under.isEmpty() ? "" : "\n" + under));
        if (!under.isEmpty()) {
            s.setSpan(new android.text.style.RelativeSizeSpan(.6f), name.length(), s.length(), 0);
            s.setSpan(new android.text.style.TypefaceSpan("sans-serif"), name.length(), s.length(), 0);
            s.setSpan(new ForegroundColorSpan(style.quiet), name.length(), s.length(), 0);
        }
        TextView t = text("", 25, here ? style.accent : style.ink, style.name());
        t.setText(s);
        t.setPadding(style.dp(12), style.dp(13), style.dp(12), style.dp(13));
        t.setBackground(press());
        return t;
    }

    private void use(Library.Entry e) {
        int c = chapter, v = verse;
        bible = e;
        save();
        build();
        chapter = c;
        verse = v;
    }

    private void remove(Library.Entry e) {
        dialog(new AlertDialog.Builder(this).setMessage("Remove " + e.name + " from Lectern?")
            .setNegativeButton("Keep", null)
            .setPositiveButton("Remove", (d, w) -> {
                e.file.delete();
                bibles = library.list();
                if (bible == e) use(bibles.get(0)); else chooseBible();
            }));
    }

    private void message(String words) {
        dialog(new AlertDialog.Builder(this).setMessage(words).setPositiveButton("OK", null));
    }

    /** Android's own box, in the page's colours. */
    private void dialog(AlertDialog.Builder b) {
        AlertDialog d = b.show();
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(style.box(style.bar, style.line), style.dp(24)));
        TextView words = d.findViewById(android.R.id.message);
        if (words != null) words.setTextColor(style.ink);
        for (int which : new int[] {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE})
            if (d.getButton(which) != null) d.getButton(which).setTextColor(style.accent);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK_FILE || result != RESULT_OK || data == null || data.getData() == null) return;
        LinearLayout c = column(24);
        c.addView(text("Adding this Bible\u2026", 22, style.ink));
        show(c);
        work.execute(() -> {
            Library.Entry added = null;
            String problem = null;
            try { added = library.add(data.getData()); }
            catch (IOException e) { problem = e.getMessage(); }
            catch (RuntimeException | OutOfMemoryError e) { problem = "Lectern couldn't read this file."; }
            Library.Entry got = added;
            String wrong = problem;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                bibles = library.list();
                if (got == null) { chooseBible(); message(wrong); return; }
                for (Library.Entry e : bibles) if (e.file.equals(got.file)) use(e);
            });
        });
    }

    private void settings() {
        LinearLayout c = column(16);
        c.addView(label("Text size"));
        LinearLayout sizes = new LinearLayout(this);
        sizes.setBaselineAligned(false);
        sizes.addView(choice("A\u2212", 22, false, v -> resize(-1)), new LinearLayout.LayoutParams(0, style.dp(72), 1));
        sizes.addView(choice("A+", 30, false, v -> resize(1)), new LinearLayout.LayoutParams(0, style.dp(72), 1));
        c.addView(sizes);
        c.addView(label("Page"));
        LinearLayout pages = new LinearLayout(this);
        pages.setBaselineAligned(false);
        pages.addView(choice("Day", 25, !night, v -> page(false)), new LinearLayout.LayoutParams(0, style.dp(72), 1));
        pages.addView(choice("Night", 25, night, v -> page(true)), new LinearLayout.LayoutParams(0, style.dp(72), 1));
        c.addView(pages);
        TextView sample = text("In the beginning God created the heavens and the earth.", SIZES[size], style.ink);
        sample.setTypeface(Typeface.SERIF);
        sample.setPadding(style.dp(8), style.dp(28), style.dp(8), style.dp(24));
        c.addView(sample);
        c.addView(label("Home screen"));
        boolean on = homeAllowed();
        LinearLayout homes = new LinearLayout(this);
        homes.setBaselineAligned(false);
        homes.addView(choice("Off", 25, !on, v -> allowHome(false)), new LinearLayout.LayoutParams(0, style.dp(72), 1));
        homes.addView(choice("On", 25, on, v -> allowHome(true)), new LinearLayout.LayoutParams(0, style.dp(72), 1));
        c.addView(homes);
        TextView says = text(!on ? "Make Lectern the screen the tablet opens to and returns to when Home is pressed."
            : home ? "Lectern is the Home screen. The tablet's other apps and settings are here:"
            : "Lectern can now be the Home screen. Choose it as the Home app in Android's settings.", 16, style.quiet);
        says.setPadding(style.dp(4), style.dp(10), style.dp(4), style.dp(4));
        c.addView(says);
        if (on && !home) c.addView(link("Choose the Home app", v -> chooseHome()));
        if (home) {
            c.addView(link("Apps", v -> apps()));
            c.addView(link("Android settings", v -> start(new Intent(android.provider.Settings.ACTION_SETTINGS))));
        }
        c.addView(label(""));
        c.addView(link("About Lectern", v -> about()));
        View v = scroll(c);
        v.setTag("settings");
        show(v);
    }

    private TextView link(String words, View.OnClickListener tap) {
        TextView t = row(words, "", false);
        t.setTextColor(style.accent);
        t.setOnClickListener(tap);
        return t;
    }

    private void start(Intent i) {
        try { startActivity(i); }
        catch (android.content.ActivityNotFoundException | SecurityException e) { message("This tablet can't open that."); }
    }

    // ---- Home screen

    private ComponentName homeAlias() { return new ComponentName(this, "com.lectern.Home"); }

    /** The Home entry is off in the manifest; the reader turns it on here. */
    private boolean homeAllowed() {
        return getPackageManager().getComponentEnabledSetting(homeAlias()) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    private boolean isHome() {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            android.app.role.RoleManager roles = getSystemService(android.app.role.RoleManager.class);
            if (roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME))
                return roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME);
        }
        ResolveInfo r = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    private void allowHome(boolean on) {
        if (on == homeAllowed()) return;
        getPackageManager().setComponentEnabledSetting(homeAlias(), on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        home = isHome();
        if (on && !home) chooseHome(); else settings();
    }

    private void chooseHome() {
        settings();
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            // Android asks "Set Lectern as your default Home app?"
            android.app.role.RoleManager roles = getSystemService(android.app.role.RoleManager.class);
            if (roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
                try { startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), ASK_HOME); return; }
                catch (android.content.ActivityNotFoundException e) { }
            }
        }
        try { startActivity(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS)); }
        catch (android.content.ActivityNotFoundException e) { start(new Intent(android.provider.Settings.ACTION_SETTINGS)); }
    }

    /** The tablet's other apps by name, for the odd trip out of Lectern. No icons, to keep it quick. */
    private void apps() {
        PackageManager pm = getPackageManager();
        List<String[]> apps = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            apps.add(new String[] {r.loadLabel(pm).toString(), r.activityInfo.packageName, r.activityInfo.name});
        }
        apps.sort((a, b) -> a[0].compareToIgnoreCase(b[0]));
        LinearLayout c = column(12);
        c.addView(label("Apps"));
        for (String[] a : apps) {
            TextView row = row(a[0], "", false);
            row.setOnClickListener(v -> start(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(a[1], a[2]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)));
            c.addView(row);
        }
        show(scroll(c));
    }

    // ---- about

    private void about() {
        String version = "";
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { }
        LinearLayout c = column(24);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        android.widget.ImageView mark = new android.widget.ImageView(this);
        mark.setImageResource(getResources().getIdentifier("mark", "drawable", getPackageName()));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(style.dp(104), style.dp(104));
        size.topMargin = style.dp(28);
        c.addView(mark, size);
        c.addView(centred("Lectern", 54, style.ink, style.name(), 14));
        View rule = new View(this);
        rule.setBackgroundColor(style.accent);
        LinearLayout.LayoutParams thin = new LinearLayout.LayoutParams(style.dp(40), Math.max(1, style.dp(1)));
        thin.topMargin = style.dp(14);
        c.addView(rule, thin);
        c.addView(centred("A free Bible reader for old tablets.", 25, style.quiet, style.italic(), 16));
        c.addView(centred("Made to run as smoothly as possible on old and slow hardware. No internet, no accounts, no ads.",
            17, style.ink, null, 14));

        boolean browser = getPackageManager().resolveActivity(
            new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://solafide.dev")), 0) != null;
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(style.dp(22), style.dp(20), style.dp(22), style.dp(20));
        card.setBackground(style.box(style.bar, style.line));
        card.addView(new SolaFide(this, style), new LinearLayout.LayoutParams(style.dp(76), style.dp(76)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(style.dp(22), 0, 0, 0);
        words.addView(text("Made by Sola Fide", 26, style.ink, style.name()));
        TextView what = text("Free, open source software for churches.", 16, style.quiet);
        what.setPadding(0, style.dp(2), 0, style.dp(8));
        words.addView(what);
        words.addView(address("solafide.dev", browser));
        words.addView(address("github.com/solafide-dev/lectern", browser));
        card.addView(words, new LinearLayout.LayoutParams(0, WRAP, 1));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels - style.dp(48), style.dp(520)), WRAP);
        wide.topMargin = style.dp(36);
        c.addView(card, wide);

        TextView built = label("Built in");
        built.setGravity(Gravity.CENTER_HORIZONTAL);
        built.setPadding(0, style.dp(34), 0, 0);
        c.addView(built);
        c.addView(centred("Berean Standard Bible", 22, style.ink, style.name(), 8));
        c.addView(centred("Public domain", 14, style.quiet, null, 0));
        c.addView(centred("King James Version", 22, style.ink, style.name(), 8));
        c.addView(centred("Public domain in the United States", 14, style.quiet, null, 0));
        c.addView(centred("Version " + version + " \u00b7 MIT License\nVerse numbering from Scriptorium. "
            + "Set in Cormorant Garamond and JetBrains Mono (SIL Open Font License).", 13, style.quiet, null, 34));
        show(scroll(c));
    }

    private TextView centred(String words, int dp, int color, Typeface face, int above) {
        TextView t = text(words, dp, color, face);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setLineSpacing(0, 1.15f);
        t.setMaxWidth(style.dp(460));
        t.setPadding(0, style.dp(above), 0, 0);
        return t;
    }

    /** A web address: a button where there is a browser, plain words where there is none. */
    private TextView address(String where, boolean browser) {
        TextView t = text(where, 14, style.accent, style.label());
        t.setPadding(0, style.dp(browser ? 12 : 4), 0, style.dp(browser ? 12 : 4));
        if (browser) {
            t.setBackground(press());
            t.setOnClickListener(v -> web("https://" + where));
        }
        return t;
    }

    /** In case the browser goes away between showing the page and the tap. */
    private void web(String address) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(address))); }
        catch (android.content.ActivityNotFoundException | SecurityException e) {
            message("This tablet has no web browser. Visit " + address.substring(8) + " on another device.");
        }
    }

    private TextView choice(String words, int dp, boolean here, View.OnClickListener tap) {
        TextView t = text(words, dp, here ? style.accent : style.ink, style.name());
        t.setGravity(Gravity.CENTER);
        android.graphics.drawable.InsetDrawable box = new android.graphics.drawable.InsetDrawable(
            style.box(style.bar, here ? style.accent : style.line), style.dp(4));
        t.setBackground(box);
        t.setOnClickListener(tap);
        return t;
    }

    private void resize(int by) {
        size = Math.max(0, Math.min(SIZES.length - 1, size + by));
        rebuildSettings();
    }

    private void page(boolean dark) {
        night = dark;
        rebuildSettings();
    }

    private void rebuildSettings() {
        // The panel comes back once the new screen has a width and its text is open.
        settingsNext = true;
        save();
        build();
    }

    // ---- search

    private static final class Hit {
        int book, chapter, verse, from, to;
        String words;
    }

    private void search() {
        LinearLayout c = column(12);
        EditText box = new EditText(this);
        box.setHint("Words, or a place like John 3:16");
        box.setText(lastSearch);
        box.setSelectAllOnFocus(true);
        box.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 21);
        box.setTextColor(style.ink);
        box.setHintTextColor(style.quiet);
        box.setBackgroundTintList(android.content.res.ColorStateList.valueOf(style.accent));
        box.setSingleLine();
        box.setInputType(InputType.TYPE_CLASS_TEXT);
        box.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        c.addView(box, new LinearLayout.LayoutParams(MATCH, style.dp(60)));
        TextView count = label("");
        c.addView(count);
        ListView results = new ListView(this);
        results.setDivider(null);
        results.setOverScrollMode(View.OVER_SCROLL_NEVER);
        c.addView(results, new LinearLayout.LayoutParams(MATCH, 0, 1));
        box.setOnEditorActionListener((v, action, key) -> {
            // A keyboard's Enter key arrives twice, going down and coming up.
            if (key == null || key.getAction() == android.view.KeyEvent.ACTION_DOWN) find(box.getText().toString().trim(), count, results);
            return true;
        });
        show(c);
        box.requestFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(box, 0);
    }

    private void find(String typed, TextView count, ListView results) {
        if (typed.isEmpty()) return;
        lastSearch = typed;
        int[] place = Books.parse(typed);
        if (place != null && (typed.matches(".*\\d.*") || typed.equalsIgnoreCase(Books.name(place[0])))) {
            open(place[0], place[1], place[2]);
            return;
        }
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(results.getWindowToken(), 0);
        count.setText("Searching\u2026");
        Library.Entry in = bible;
        work.execute(() -> {
            long began = System.nanoTime();
            List<Hit> hits = new ArrayList<>();
            int total = scan(in, typed.toLowerCase(Locale.US).replace('\u2019', '\''), hits);
            android.util.Log.i("Lectern", "search " + (System.nanoTime() - began) / 1000000 + " ms, " + total);
            runOnUiThread(() -> {
                if (panel == null || results.getParent() != panel) return;
                count.setText(total == 0 ? "Nothing found in " + in.abbreviation : total == 1 ? "1 verse"
                    : total > hits.size() ? total + " verses. The first " + hits.size() + ":" : total + " verses");
                results.setAdapter(new Hits(hits));
                results.setOnItemClickListener((p, v, i, id) -> open(hits.get(i).book, hits.get(i).chapter, hits.get(i).verse));
            });
        });
    }

    /** Reads through the whole Bible. Verses may run over several lines, as in the Psalms. */
    private static int scan(Library.Entry in, String want, List<Hit> hits) {
        int total = 0;
        try (ZipFile zip = new ZipFile(in.file)) {
            StringBuilder verse = new StringBuilder();
            for (int b = 1; b <= Books.COUNT; b++) {
                String text = Library.text(zip, "" + b);
                if (text == null) continue;
                int chapter = 0, number = 0;
                boolean skip = false;
                verse.setLength(0);
                for (int i = 0, n = text.length(); i <= n; i++) {
                    char c = i < n ? text.charAt(i) : '\n';
                    boolean start = i == 0 || i < n && text.charAt(i - 1) == '\n';
                    if (start && c == 'C' || c == BookText.VERSE || i == n) {
                        if (number > 0 && matches(verse, want, hits, b, chapter, number)) total++;
                        verse.setLength(0);
                        number = 0;
                    }
                    if (i == n) break;
                    if (start) {
                        skip = c == 'H' || c == 'D' || c == 'C';
                        if (c == 'C') {
                            chapter = 0;
                            while (i + 1 < n && Character.isDigit(text.charAt(i + 1))) chapter = chapter * 10 + text.charAt(++i) - '0';
                        }
                        continue;
                    }
                    if (c == BookText.VERSE) {
                        number = Page.number(text, i);
                        while (text.charAt(i) != BookText.VERSE_END) i++;
                    } else if (c == '\n') {
                        if (verse.length() > 0 && verse.charAt(verse.length() - 1) != ' ') verse.append(' ');
                    } else if (!skip && c > '\u0006') verse.append(c);
                }
            }
        } catch (IOException e) {
            android.util.Log.e("Lectern", "search", e);
        }
        return total;
    }

    /** People type a straight apostrophe; the text has curly ones. */
    private static char lower(char c) { return c == '\u2019' ? '\'' : Character.toLowerCase(c); }

    private static boolean matches(StringBuilder verse, String want, List<Hit> hits, int b, int c, int v) {
        int n = verse.length(), w = want.length();
        char first = want.charAt(0);
        for (int i = 0; i + w <= n; i++) {
            if (lower(verse.charAt(i)) != first || i > 0 && Character.isLetter(verse.charAt(i - 1))) continue;
            int k = 1;
            while (k < w && lower(verse.charAt(i + k)) == want.charAt(k)) k++;
            if (k < w) continue;
            if (hits.size() < MOST_RESULTS) {
                Hit h = new Hit();
                h.book = b; h.chapter = c; h.verse = v; h.from = i; h.to = i + w;
                h.words = verse.toString().trim();
                hits.add(h);
            }
            return true;
        }
        return false;
    }

    private final class Hits extends BaseAdapter {
        private final List<Hit> hits;
        Hits(List<Hit> hits) { this.hits = hits; }
        @Override public int getCount() { return hits.size(); }
        @Override public Object getItem(int i) { return hits.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            TextView t = (TextView) old;
            if (t == null) {
                t = text("", 19, style.ink);
                t.setTypeface(Typeface.SERIF);
                t.setPadding(style.dp(4), style.dp(9), style.dp(4), style.dp(9));
            }
            Hit h = hits.get(i);
            String place = Books.chapter(h.book, h.chapter) + ":" + h.verse;
            SpannableString s = new SpannableString(place + "\n" + h.words);
            s.setSpan(new ForegroundColorSpan(style.accent), 0, place.length(), 0);
            s.setSpan(new StyleSpan(Typeface.BOLD), 0, place.length(), 0);
            int at = place.length() + 1;
            s.setSpan(new StyleSpan(Typeface.BOLD), Math.min(s.length(), at + h.from), Math.min(s.length(), at + h.to), 0);
            t.setText(s);
            return t;
        }
    }
}
