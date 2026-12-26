package com.lectern.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;

/**
 * Sizes, colours and type for one combination of settings. The look is solafide.dev's: near-black,
 * bone and gold, Cormorant Garamond for names, JetBrains Mono for labels, hairlines and no shadows.
 * The day page is the same look by daylight, with the gold darkened until it reads on paper.
 */
final class Style {
    private static Typeface name, italic, label;

    final int paper, ink, quiet, accent, red, bar, line, press;
    final float density;
    final TextPaint body, heading, title, chapter;

    Style(Context context, int textSize, boolean night) {
        density = context.getResources().getDisplayMetrics().density;
        paper = night ? 0xFF070707 : 0xFFF8F5EE;
        ink = night ? 0xFFD6D2C8 : 0xFF1B1A17;
        quiet = night ? 0xFF99958C : 0xFF6B675E;
        accent = night ? 0xFFC9A24A : 0xFF7D5C14;
        red = night ? 0xFFD98B7C : 0xFF9E2A1C;
        bar = night ? 0xFF0F0F0E : 0xFFF1EDE3;
        line = night ? 0xFF2E2C26 : 0xFFD9D3C5;
        press = night ? 0xFF24231F : 0xFFE4DDCD;
        if (name == null) {
            name = Typeface.createFromAsset(context.getAssets(), "name.ttf");
            italic = Typeface.createFromAsset(context.getAssets(), "name-italic.ttf");
            label = Typeface.createFromAsset(context.getAssets(), "label.ttf");
        }
        body = paint(Typeface.SERIF, textSize, ink);
        heading = paint(name, textSize * 1.12f, accent);
        title = paint(italic, textSize * 1.05f, quiet);
        chapter = paint(name, textSize * 2f, ink);
        chapter.setFontFeatureSettings("lnum");
    }

    /** For names: the app's, a book's, a Bible's. */
    Typeface name() { return name; }
    Typeface italic() { return italic; }
    /** For small capitals labels. */
    Typeface label() { return label; }

    private TextPaint paint(Typeface face, float dp, int color) {
        TextPaint p = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        p.setTypeface(face);
        p.setTextSize(dp * density);
        p.setColor(color);
        return p;
    }

    /** A flat box with a hairline round it. */
    GradientDrawable box(int fill, int edge) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(3));
        g.setStroke(Math.max(1, dp(1)), edge);
        return g;
    }

    int dp(float v) { return Math.round(v * density); }
}
