package com.lectern.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextPaint;

/** Sizes and colours for one combination of settings. */
final class Style {
    final boolean night;
    final int paper, ink, quiet, accent, red, bar, press;
    final float density;
    final TextPaint body, heading, title, chapter;

    Style(Context context, int textSize, boolean night) {
        this.night = night;
        density = context.getResources().getDisplayMetrics().density;
        paper = night ? Color.BLACK : 0xFFFCFAF5;
        ink = night ? 0xFFCFCAC0 : 0xFF1C1B19;
        quiet = night ? 0xFF8E897F : 0xFF6B675F;
        accent = night ? 0xFF8FB0DC : 0xFF23395B;
        red = night ? 0xFFE08A80 : 0xFFA3261B;
        bar = night ? 0xFF161616 : 0xFFF1EDE3;
        press = night ? 0xFF2A2F38 : 0xFFDDE4EE;
        body = paint(Typeface.SERIF, textSize, ink);
        heading = paint(Typeface.create("sans-serif-medium", Typeface.NORMAL), textSize * .82f, accent);
        title = paint(Typeface.create(Typeface.SERIF, Typeface.ITALIC), textSize * .9f, quiet);
        chapter = paint(Typeface.SERIF, textSize * 1.7f, accent);
    }

    private TextPaint paint(Typeface face, float dp, int color) {
        TextPaint p = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        p.setTypeface(face);
        p.setTextSize(dp * density);
        p.setColor(color);
        return p;
    }

    int dp(float v) { return Math.round(v * density); }
}
