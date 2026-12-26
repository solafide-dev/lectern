package com.lectern.app;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;

/**
 * Sizes, colours and type for one combination of settings. Gold, bone and near-black come from
 * solafide.dev. Two ways to set the text: Printed, like a well-made Bible, and Modern, like a screen.
 */
final class Style {
    static final int PAPER = 0, LAMPLIGHT = 1, NIGHT = 2;
    private static final int[][] COLOURS = {
        // paper, ink, quiet, accent, red, bar, card, field, line, press
        {0xFFF8F4EA, 0xFF211D17, 0xFF6D6455, 0xFF85611A, 0xFF9E2A1C, 0xFFF1EBDC, 0xFFFFFDF7, 0xFFF1EBDC, 0xFFDDD3BE, 0xFFE8DFCA},
        {0xFFECDFC3, 0xFF33281A, 0xFF6B5839, 0xFF7A4E12, 0xFF8E2A17, 0xFFE3D4B3, 0xFFF4E9D0, 0xFFE6D8BA, 0xFFCDBB95, 0xFFD9C8A2},
        {0xFF0B0B0B, 0xFFDCD8CE, 0xFF99958C, 0xFFC9A24A, 0xFFDC9080, 0xFF121211, 0xFF181816, 0xFF262520, 0xFF2C2B26, 0xFF33312A},
    };
    private static Typeface name, nameItalic, modern, modernItalic, printed, printedItalic;

    final int page, paper, ink, quiet, accent, red, bar, card, field, line, press;
    final boolean print;
    final float density;
    /** The text column's margin. */
    final int margin;
    final TextPaint body, heading, psalm, title, chapter, drop, next;
    final Typeface italic;
    /** What a line of body text is multiplied by to give it room. */
    final float leading;
    /** The room that adds between two lines. */
    final int between;

    Style(Context context, int textSize, int page, boolean print) {
        density = context.getResources().getDisplayMetrics().density;
        this.page = page;
        this.print = print;
        int[] c = COLOURS[page];
        paper = c[0]; ink = c[1]; quiet = c[2]; accent = c[3]; red = c[4]; bar = c[5]; card = c[6]; field = c[7]; line = c[8]; press = c[9];
        AssetManager from = context.getAssets();
        if (name == null) {
            name = Typeface.createFromAsset(from, "name.ttf");
            modern = Typeface.createFromAsset(from, "modern.ttf");
        }
        if (print && printed == null) {
            printed = Typeface.createFromAsset(from, "printed.ttf");
            printedItalic = Typeface.createFromAsset(from, "printed-italic.ttf");
            nameItalic = Typeface.createFromAsset(from, "name-italic.ttf");
        }
        if (!print && modernItalic == null) modernItalic = Typeface.createFromAsset(from, "modern-italic.ttf");

        // The two faces look the same size at different sizes: EB Garamond is small for its number.
        float size = print ? textSize * 1.2f : textSize * 1.04f;
        body = paint(print ? printed : modern, size, ink);
        italic = print ? printedItalic : modernItalic;
        leading = (print ? 1.48f : 1.62f) * body.getTextSize() / body.getFontSpacing();
        between = Math.max(0, Math.round(body.getFontSpacing() * (leading - 1)));
        heading = print ? paint(nameItalic, size * 1.12f, quiet) : paint(Typeface.create("sans-serif-medium", Typeface.NORMAL), size * .8f, accent);
        psalm = paint(italic, size * .9f, quiet);
        title = print ? paint(name, size * 3.1f, ink) : paint(modern, size * 1.9f, ink);
        chapter = print ? paint(name, size * 2.1f, accent) : title;
        drop = paint(name, size, accent);
        next = print ? paint(nameItalic, size * 1.15f, accent) : paint(modern, size, accent);
        for (TextPaint p : new TextPaint[] {title, chapter}) p.setFontFeatureSettings("lnum");
        int wide = context.getResources().getDisplayMetrics().widthPixels;
        margin = Math.max(dp(18), Math.min((int) (wide * .06f), dp(36 - Math.max(0, textSize - 22))));
    }

    /** For titles in the app itself. */
    Typeface serif() { return modern; }
    Typeface name() { return name; }

    private TextPaint paint(Typeface face, float dp, int color) {
        TextPaint p = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        p.setTypeface(face);
        p.setTextSize(dp * density);
        p.setColor(color);
        return p;
    }

    GradientDrawable round(int fill, float corner) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(corner * density);
        return g;
    }

    /** The paper colour of any page, for the samples in the settings sheet. */
    static int paperOf(int page) { return COLOURS[page][0]; }
    static int inkOf(int page) { return COLOURS[page][1]; }

    int dp(float v) { return Math.round(v * density); }
}
