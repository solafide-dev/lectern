package com.lectern.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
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
import android.widget.ImageView;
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

/** The whole app: the text, four buttons under it, and what they open. Nothing is animated. */
public class MainActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int PICK_FILE = 1, ASK_HOME = 2, MOST_RESULTS = 500;
    private static final int[] SIZES = {16, 18, 20, 22, 25, 28, 32, 37, 43};
    private static final String BIBLES = "bibles", BOOKS = "books", SEARCH = "search", SETTINGS = "settings";

    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private Library library;
    private List<Library.Entry> bibles;
    private Library.Entry bible;
    private Style style;
    private int size, page, book, chapter, verse;
    private boolean print, home;
    /** The panel was opened from the settings sheet, which is where Back returns. */
    private boolean deeper;
    private FrameLayout stage;
    private LinearLayout nav;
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
        page = prefs.getInt("page", Style.PAPER);
        print = prefs.getBoolean("print", true);
        build();
        // From Android 16, Back arrives here and no longer at onBackPressed.
        if (android.os.Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean was = home;
        home = isHome();
        // Coming back from Android's Home question: show the new choice.
        if (was != home && showing(SETTINGS)) settings();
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
            .putInt("verse", verse).putInt("size", size).putInt("page", page).putBoolean("print", print).apply();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        work.shutdownNow();
    }

    /** Builds the screen for the current settings. */
    private void build() {
        style = new Style(this, SIZES[size], page, print);
        getWindow().setBackgroundDrawable(new ColorDrawable(style.paper));
        getWindow().setStatusBarColor(style.paper);
        getWindow().setNavigationBarColor(style.bar);
        bars();

        LinearLayout head = new LinearLayout(this);
        head.addView(icon("back", style.quiet, "Previous chapter", v -> step(-1)), new LinearLayout.LayoutParams(style.dp(72), MATCH));
        title = text("", 17, style.quiet);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine();
        head.addView(title, new LinearLayout.LayoutParams(0, MATCH, 1));
        head.addView(icon("forward", style.quiet, "Next chapter", v -> step(1)), new LinearLayout.LayoutParams(style.dp(72), MATCH));

        reader = new Reader(this, this::heading, () -> open(book + 1, 1, 1));
        LinearLayout text = vertical();
        text.addView(head, new LinearLayout.LayoutParams(MATCH, style.dp(48)));
        text.addView(reader, new LinearLayout.LayoutParams(MATCH, 0, 1));
        stage = new FrameLayout(this);
        stage.addView(text, new FrameLayout.LayoutParams(MATCH, MATCH));

        nav = new LinearLayout(this);
        nav.setBackgroundColor(style.bar);
        nav.addView(button("nav_bibles", "Bibles", BIBLES, v -> chooseBible()));
        nav.addView(button("nav_books", "Books", BOOKS, v -> books(book)));
        nav.addView(button("nav_search", "Search", SEARCH, v -> search()));
        nav.addView(button("nav_settings", "Settings", SETTINGS, v -> settings()));

        LinearLayout root = vertical();
        root.addView(stage, new LinearLayout.LayoutParams(MATCH, 0, 1));
        root.addView(line());
        root.addView(nav, new LinearLayout.LayoutParams(MATCH, style.dp(76)));
        panel = null;
        // From Android 15 the app is drawn behind the status bar, the camera and the keyboard, and has to keep clear itself.
        // Before that Android does it, and what is left to keep clear of here is nothing.
        if (android.os.Build.VERSION.SDK_INT >= 30) root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets i = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return android.view.WindowInsets.CONSUMED;
        });
        setContentView(root);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            // The keyboard needs the room more than the buttons do.
            int want = b - t - v.getPaddingTop() - v.getPaddingBottom() < getResources().getDisplayMetrics().heightPixels * .72f ? View.GONE : View.VISIBLE;
            if (nav.getVisibility() != want) v.post(() -> nav.setVisibility(want));
        });
        // The text needs the width; it changes when the screen turns.
        reader.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) {
                if (reader.page() != null) {
                    remember();
                    style = new Style(this, SIZES[size], page, print);
                }
                v.post(() -> load(book, chapter, verse));
            }
        });
    }

    /** Android's own buttons stay hidden while Lectern is open. A swipe up from the foot shows them for a moment. */
    private void bars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | (page == Style.NIGHT ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        // Dialogs and the keyboard bring them back.
        if (focus) bars();
    }

    // ---- pieces

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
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
        t.setTypeface(face);
        return t;
    }

    private View line() {
        View v = new View(this);
        v.setBackgroundColor(style.line);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, Math.max(1, style.dp(1))));
        return v;
    }

    private ImageView icon(String name, int color, String says, View.OnClickListener tap) {
        ImageView i = new ImageView(this);
        i.setImageResource(getResources().getIdentifier(name, "drawable", getPackageName()));
        i.setColorFilter(color);
        i.setScaleType(ImageView.ScaleType.CENTER);
        if (tap != null) {
            i.setContentDescription(says);
            i.setBackground(press(0));
            i.setOnClickListener(tap);
            i.setDefaultFocusHighlightEnabled(false);
        }
        return i;
    }

    /** One of the four buttons at the foot. Tapping it again closes what it opened. */
    private View button(String icon, String name, String opens, View.OnClickListener tap) {
        LinearLayout b = vertical();
        b.setGravity(Gravity.CENTER);
        b.setTag(opens);
        b.addView(icon(icon, style.quiet, null, null));
        TextView t = text(name, 14, style.quiet);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, style.dp(5), 0, 0);
        b.addView(t);
        b.setBackground(press(0));
        b.setDefaultFocusHighlightEnabled(false);
        b.setOnClickListener(v -> { if (deeper || !showing(opens)) tap.onClick(v); else close(); });
        b.setLayoutParams(new LinearLayout.LayoutParams(0, MATCH, 1));
        return b;
    }

    /** Pressed colour without the usual ripple. */
    private StateListDrawable press(float corner) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_pressed}, style.round(style.press, corner));
        s.addState(new int[0], new ColorDrawable(0));
        return s;
    }

    private TextView label(String words) {
        TextView t = text(words, 15, style.quiet);
        t.setPadding(style.dp(4), style.dp(20), 0, style.dp(10));
        return t;
    }

    /** A page's column: one readable width, in the middle of a wide screen. */
    private LinearLayout column() {
        LinearLayout c = vertical();
        int wide = getResources().getDisplayMetrics().widthPixels;
        int side = Math.max(style.dp(18), Math.min(style.dp(28), wide / 20));
        side = Math.max(side, (wide - style.dp(680)) / 2);
        c.setPadding(side, style.dp(28), side, style.dp(40));
        return c;
    }

    private TextView pageTitle(String words) {
        TextView t = text(words, 36, style.ink, style.serif());
        t.setPadding(style.dp(4), style.dp(8), 0, style.dp(20));
        return t;
    }

    private ScrollView scroll(View inside) {
        ScrollView s = new ScrollView(this);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.setVerticalScrollBarEnabled(false);
        s.addView(inside, new FrameLayout.LayoutParams(MATCH, WRAP));
        return s;
    }

    /** A rounded card that holds rows with hairlines between them. */
    private LinearLayout group() {
        LinearLayout g = vertical();
        g.setBackground(style.round(style.card, 16));
        g.setClipToOutline(true);
        return g;
    }

    private View row(LinearLayout group, String name, String under, View end, View.OnClickListener tap) {
        if (group.getChildCount() > 0) {
            View l = line();
            ((LinearLayout.LayoutParams) l.getLayoutParams()).leftMargin = style.dp(22);
            group.addView(l);
        }
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(style.dp(64));
        r.setPadding(style.dp(22), style.dp(12), style.dp(18), style.dp(12));
        LinearLayout words = vertical();
        words.addView(text(name, 19, style.ink));
        if (!under.isEmpty()) {
            TextView u = text(under, 15, style.quiet);
            u.setPadding(0, style.dp(3), 0, 0);
            words.addView(u);
        }
        r.addView(words, new LinearLayout.LayoutParams(0, WRAP, 1));
        if (end != null) r.addView(end);
        if (tap != null) {
            r.setBackground(press(0));
            r.setOnClickListener(tap);
        }
        group.addView(r, new LinearLayout.LayoutParams(MATCH, WRAP));
        return r;
    }

    private TextView value(String words) {
        TextView t = text(words, 18, style.quiet);
        t.setPadding(style.dp(12), 0, style.dp(6), 0);
        return t;
    }

    private View more() { return icon("forward", style.quiet, null, null); }

    // ---- reading

    private void heading(int c) { title.setText(Books.chapter(book, c) + "  \u00b7  " + (bible == null ? "" : bible.abbreviation)); }

    private void remember() {
        if (reader == null || reader.page() == null || reader.getChildCount() == 0) return;
        chapter = reader.chapter();
        verse = reader.verse();
    }

    private void open(int newBook, int newChapter, int newVerse) {
        close();
        load(newBook, newChapter, newVerse);
    }

    private void load(int newBook, int newChapter, int newVerse) {
        if (bible == null || reader.getWidth() == 0) return;
        book = newBook;
        chapter = newChapter;
        verse = newVerse;
        int width = Math.min(reader.getWidth() - 2 * style.margin, style.dp(SIZES[size] * 34));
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
        heading(Math.min(chapter, reader.page().lastChapter()));
    }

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

    private boolean showing(String what) { return panel != null && what.equals(panel.getTag()); }

    /** Covers the text with a page. The tag says which button at the foot it belongs to. */
    private void show(View v, String tag) {
        close();
        remember();
        panel = v;
        deeper = false;
        v.setTag(tag);
        if (!(v instanceof FrameLayout) || v instanceof ScrollView) v.setBackgroundColor(style.paper);
        v.setClickable(true);
        stage.addView(v, new FrameLayout.LayoutParams(MATCH, MATCH));
        light();
    }

    private boolean close() {
        if (panel == null) return false;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(panel.getWindowToken(), 0);
        stage.removeView(panel);
        panel = null;
        light();
        return true;
    }

    private void light() {
        for (int i = 0; i < nav.getChildCount(); i++) {
            LinearLayout b = (LinearLayout) nav.getChildAt(i);
            boolean on = showing((String) b.getTag());
            b.setSelected(on);
            ((ImageView) b.getChildAt(0)).setColorFilter(on ? style.accent : style.quiet);
            ((TextView) b.getChildAt(1)).setTextColor(on ? style.accent : style.quiet);
        }
    }

    @Override
    public void onBackPressed() { back(); }

    private void back() {
        if (panel != null && deeper) { settings(); return; }
        // As the Home screen there is nowhere to go back to.
        if (!close() && !home) moveTaskToBack(true);
    }

    private void books(int at) {
        if (panel == null) remember();
        boolean old = at < 40;
        LinearLayout c = column();
        c.setPadding(c.getPaddingLeft(), style.dp(20), c.getPaddingRight(), 0);
        LinearLayout both = new LinearLayout(this);
        both.setBackground(style.round(style.field, 14));
        both.setPadding(style.dp(5), style.dp(5), style.dp(5), style.dp(5));
        for (int i = 0; i < 2; i++) {
            boolean on = (i == 0) == old;
            TextView t = text(i == 0 ? "Old Testament" : "New Testament", 18, on ? style.ink : style.quiet);
            t.setGravity(Gravity.CENTER);
            t.setSelected(on);
            if (on) t.setBackground(style.round(page == Style.NIGHT ? style.press : style.card, 10));
            int first = i == 0 ? 1 : 40;
            t.setOnClickListener(v -> books(book < 40 == (first == 1) ? book : first));
            both.addView(t, new LinearLayout.LayoutParams(0, style.dp(46), 1));
        }
        c.addView(both);
        Contents list = new Contents(this, style, old ? 1 : 40, old ? 39 : 66, book, chapter, this::chapters, (b, n) -> open(b, n, 1));
        LinearLayout inside = vertical();
        inside.setPadding(0, style.dp(12), 0, style.dp(28));
        inside.addView(list, new LinearLayout.LayoutParams(MATCH, WRAP));
        ScrollView s = scroll(inside);
        c.addView(s, new LinearLayout.LayoutParams(MATCH, 0, 1));
        show(c, BOOKS);
        if (list.open() != 0) s.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                v.scrollTo(0, Math.max(0, list.top(list.open()) - style.dp(120)));
            }
        });
    }

    private int chapters(int b) {
        try {
            String words = Library.book(bible, b);
            int at = words == null ? -1 : words.lastIndexOf("\nC");
            if (at >= 0) return Integer.parseInt(words.substring(at + 2, words.indexOf('\n', at + 2)));
        } catch (IOException e) {
            android.util.Log.e("Lectern", "chapters", e);
        }
        return 1;
    }

    private void chooseBible() {
        LinearLayout c = column();
        c.addView(pageTitle("Bibles"));
        LinearLayout g = group();
        for (Library.Entry e : bibles) {
            View r = row(g, e.name, e.notice.replaceAll("\\s+", " "), e == bible ? icon("tick", style.accent, null, null) : null, v -> use(e));
            r.setSelected(e == bible);
            if (!e.builtIn) r.setOnLongClickListener(v -> { remove(e); return true; });
        }
        c.addView(g);
        c.addView(label("From a file"));
        LinearLayout add = group();
        row(add, "Add a Bible", "OSIS, SWORD, USFM or MySword", icon("plus", style.accent, null, null), v -> pick());
        c.addView(add);
        TextView help = text("CrossWire offers the ESV as a SWORD module. On a computer, download it from crosswire.org/~dmsmith/esv, "
            + "copy the .zip to this device with a USB cable, then add it here. Locked files can't be opened.\n\n"
            + "To remove a Bible you added, press and hold it.", 15, style.quiet);
        help.setPadding(style.dp(4), style.dp(18), style.dp(4), 0);
        help.setLineSpacing(0, 1.25f);
        c.addView(help);
        show(scroll(c), BIBLES);
    }

    private void pick() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            // Otherwise the picker opens on recent pictures, which hides Bible files.
            .putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, android.net.Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"));
        try { startActivityForResult(pick, PICK_FILE); }
        catch (android.content.ActivityNotFoundException e) { message("This device has no file picker."); }
    }

    private void use(Library.Entry e) {
        remember();
        bible = e;
        save();
        build();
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
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(style.round(style.card, 20), style.dp(24)));
        TextView words = d.findViewById(android.R.id.message);
        if (words != null) words.setTextColor(style.ink);
        for (int which : new int[] {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE})
            if (d.getButton(which) != null) d.getButton(which).setTextColor(style.accent);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK_FILE || result != RESULT_OK || data == null || data.getData() == null) return;
        LinearLayout c = column();
        c.addView(pageTitle("Adding this Bible\u2026"));
        show(scroll(c), BIBLES);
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

    // ---- settings

    /** A sheet over the foot of the page, so the text above it shows each change. */
    private void settings() {
        LinearLayout c = column();
        c.setPadding(c.getPaddingLeft(), style.dp(8), c.getPaddingRight(), style.dp(22));
        c.addView(label("Text size"));
        LinearLayout sizes = new LinearLayout(this);
        TextView less = choice(sizes, "A\u2212", 20, style.serif(), false, v -> { size = Math.max(0, size - 1); change(); });
        less.setContentDescription("Smaller text");
        TextView greater = choice(sizes, "A+", 30, style.serif(), false, v -> { size = Math.min(SIZES.length - 1, size + 1); change(); });
        greater.setContentDescription("Larger text");
        if (size == 0) less.setAlpha(.4f);
        if (size == SIZES.length - 1) greater.setAlpha(.4f);
        c.addView(sizes);
        c.addView(label("Text style"));
        LinearLayout styles = new LinearLayout(this);
        choice(styles, "Printed", 28, style.name(), print, v -> { print = true; change(); });
        choice(styles, "Modern", 22, style.serif(), !print, v -> { print = false; change(); });
        c.addView(styles);
        c.addView(label("Page"));
        LinearLayout pages = new LinearLayout(this);
        String[] names = {"Paper", "Lamplight", "Night"};
        for (int i = 0; i < 3; i++) {
            int to = i;
            TextView t = choice(pages, names[i], 19, Typeface.DEFAULT, page == i, v -> { page = to; change(); });
            t.setTextColor(Style.inkOf(i));
            android.graphics.drawable.GradientDrawable g = style.round(Style.paperOf(i), 14);
            g.setStroke(style.dp(page == i ? 2 : 1), page == i ? style.accent : style.line);
            t.setBackground(g);
        }
        c.addView(pages);
        LinearLayout g = group();
        g.setBackground(null);
        boolean on = homeAllowed();
        row(g, "Home screen", !on ? "Open this device to Lectern" : home ? "This device opens to Lectern" : "Choose Lectern as the Home app",
            value(on ? "On" : "Off"), v -> { if (on && !home) chooseHome(); else allowHome(!on); });
        if (home) row(g, "Apps and Android settings", "", more(), v -> apps());
        row(g, "About Lectern", "", more(), v -> about());
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(MATCH, WRAP);
        under.topMargin = style.dp(14);
        under.leftMargin = under.rightMargin = -style.dp(16);
        c.addView(g, under);

        ScrollView sheet = scroll(c);
        android.graphics.drawable.GradientDrawable top = style.round(style.card, 0);
        float r = 24 * style.density;
        top.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(top);
        sheet.setClickable(true);
        FrameLayout over = new FrameLayout(this);
        over.setBackgroundColor(page == Style.NIGHT ? 0x66000000 : 0x33211D17);
        over.setOnClickListener(v -> close());
        over.addView(sheet, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM));
        show(over, SETTINGS);
    }

    private TextView choice(LinearLayout row, String words, int dp, Typeface face, boolean here, View.OnClickListener tap) {
        TextView t = text(words, dp, here ? style.accent : style.ink, face);
        t.setGravity(Gravity.CENTER);
        t.setSelected(here);
        android.graphics.drawable.GradientDrawable g = style.round(style.field, 14);
        if (here) g.setStroke(style.dp(2), style.accent);
        t.setBackground(g);
        t.setOnClickListener(tap);
        row.setBaselineAligned(false);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, style.dp(68), 1);
        if (row.getChildCount() > 0) p.leftMargin = style.dp(14);
        row.addView(t, p);
        return t;
    }

    private void change() {
        remember();
        save();
        build();
        settings();
    }

    private void start(Intent i) {
        try { startActivity(i); }
        catch (android.content.ActivityNotFoundException | SecurityException e) { message("This device can't open that."); }
    }

    // ---- Home screen

    private ComponentName homeAlias() { return new ComponentName(this, "com.lectern.Home"); }

    /** The Home entry is off in the manifest; the reader turns it on here. */
    private boolean homeAllowed() {
        return getPackageManager().getComponentEnabledSetting(homeAlias()) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    private boolean isHome() {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            RoleManager roles = getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) return roles.isRoleHeld(RoleManager.ROLE_HOME);
        }
        ResolveInfo r = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    private void allowHome(boolean on) {
        getPackageManager().setComponentEnabledSetting(homeAlias(), on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        home = on && isHome();
        settings();
        if (on && !home) chooseHome();
    }

    private void chooseHome() {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            // Android asks "Set Lectern as your default home app?"
            RoleManager roles = getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                try { startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), ASK_HOME); return; }
                catch (android.content.ActivityNotFoundException e) { }
            }
        }
        try { startActivity(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS)); }
        catch (android.content.ActivityNotFoundException e) { start(new Intent(android.provider.Settings.ACTION_SETTINGS)); }
    }

    /** The tablet's other apps, for the odd trip out of Lectern. */
    private void apps() {
        PackageManager pm = getPackageManager();
        List<String[]> apps = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            apps.add(new String[] {r.loadLabel(pm).toString(), r.activityInfo.packageName, r.activityInfo.name});
        }
        apps.sort((a, b) -> a[0].compareToIgnoreCase(b[0]));
        LinearLayout c = column();
        c.addView(pageTitle("This device"));
        LinearLayout system = group();
        row(system, "Android settings", "", more(), v -> start(new Intent(android.provider.Settings.ACTION_SETTINGS)));
        c.addView(system);
        c.addView(label("Apps"));
        LinearLayout g = group();
        for (String[] a : apps) row(g, a[0], "", more(), v -> start(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(a[1], a[2]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)));
        c.addView(g);
        show(scroll(c), SETTINGS);
        deeper = true;
    }

    // ---- about

    private void about() {
        String version = "";
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { }
        LinearLayout c = column();
        ImageView mark = new ImageView(this);
        mark.setImageResource(getResources().getIdentifier("mark", "drawable", getPackageName()));
        LinearLayout.LayoutParams square = new LinearLayout.LayoutParams(style.dp(104), style.dp(104));
        square.gravity = Gravity.CENTER_HORIZONTAL;
        square.topMargin = style.dp(28);
        c.addView(mark, square);
        TextView name = text("Lectern", 52, style.ink, style.name());
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, style.dp(10), 0, 0);
        c.addView(name);
        TextView says = text("A free Bible reader. Made to be smooth\non older hardware, and great on any.", 19, style.quiet, style.serif());
        says.setGravity(Gravity.CENTER);
        says.setLineSpacing(0, 1.15f);
        says.setPadding(0, style.dp(8), 0, style.dp(36));
        c.addView(says);

        LinearLayout by = group();
        SolaFide diamond = new SolaFide(this, style);
        LinearLayout ends = new LinearLayout(this);
        ends.addView(diamond, new LinearLayout.LayoutParams(style.dp(52), style.dp(52)));
        web(by, "Made by Sola Fide", "solafide.dev", ends);
        web(by, "Source code", "github.com/solafide-dev/lectern", null);
        c.addView(by);
        c.addView(label("Built in"));
        LinearLayout texts = group();
        row(texts, "Berean Standard Bible", "Public domain", null, null);
        row(texts, "King James Version", "Public domain in the United States", null, null);
        c.addView(texts);
        TextView small = text("Version " + version + ". MIT License. No internet, no accounts, no ads.\nVerse numbering from Scriptorium. "
            + "Set in EB Garamond, Cormorant Garamond and Literata, under the SIL Open Font License.", 14, style.quiet);
        small.setLineSpacing(0, 1.3f);
        small.setPadding(style.dp(4), style.dp(22), style.dp(4), 0);
        c.addView(small);
        show(scroll(c), SETTINGS);
        deeper = true;
    }

    /** A web address: a button where there is a browser, plain words where there is none. */
    private void web(LinearLayout group, String name, String where, View end) {
        Intent go = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://" + where));
        boolean browser = getPackageManager().resolveActivity(go, 0) != null;
        row(group, name, where, end != null ? end : browser ? more() : null, browser ? v -> start(go) : null);
    }

    // ---- search

    private static final class Hit {
        int book, chapter, verse, from, to;
        String words;
    }

    private void search() {
        LinearLayout c = column();
        c.setPadding(c.getPaddingLeft(), style.dp(20), c.getPaddingRight(), 0);
        EditText box = new EditText(this);
        box.setHint("Words, or a place like John 3:16");
        box.setText(lastSearch);
        box.setSelectAllOnFocus(true);
        box.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 20);
        box.setTextColor(style.ink);
        box.setHintTextColor(style.quiet);
        box.setHighlightColor(style.accent & 0x55FFFFFF);
        box.setBackground(style.round(style.field, 14));
        box.setPadding(style.dp(20), 0, style.dp(20), 0);
        box.setSingleLine();
        box.setInputType(InputType.TYPE_CLASS_TEXT);
        box.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        c.addView(box, new LinearLayout.LayoutParams(MATCH, style.dp(58)));
        TextView count = label("");
        c.addView(count);
        ListView results = new ListView(this);
        results.setDivider(new ColorDrawable(style.line));
        results.setDividerHeight(Math.max(1, style.dp(1)));
        results.setSelector(new ColorDrawable(style.press));
        results.setVerticalScrollBarEnabled(false);
        // With focus, the list marks its first row as if it were chosen.
        results.setFocusable(false);
        results.setOverScrollMode(View.OVER_SCROLL_NEVER);
        c.addView(results, new LinearLayout.LayoutParams(MATCH, 0, 1));
        box.setOnEditorActionListener((v, action, key) -> {
            // A keyboard's Enter key arrives twice, going down and coming up.
            if (key == null || key.getAction() == android.view.KeyEvent.ACTION_DOWN) find(box.getText().toString().trim(), count, results);
            return true;
        });
        show(c, SEARCH);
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
                t = text("", 19, style.ink, style.serif());
                t.setLineSpacing(0, 1.12f);
                t.setPadding(style.dp(4), style.dp(15), style.dp(4), style.dp(15));
            }
            Hit h = hits.get(i);
            String place = Books.chapter(h.book, h.chapter) + ":" + h.verse;
            SpannableString s = new SpannableString(place + "\n" + h.words);
            s.setSpan(new ForegroundColorSpan(style.accent), 0, place.length(), 0);
            s.setSpan(new android.text.style.TypefaceSpan("sans-serif-medium"), 0, place.length(), 0);
            s.setSpan(new android.text.style.RelativeSizeSpan(.84f), 0, place.length(), 0);
            int at = place.length() + 1;
            s.setSpan(new StyleSpan(Typeface.BOLD), Math.min(s.length(), at + h.from), Math.min(s.length(), at + h.to), 0);
            t.setText(s);
            return t;
        }
    }
}
