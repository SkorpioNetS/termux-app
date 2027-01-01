package com.termux.app.terminal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.settings.properties.TermuxPropertyConstants;

import java.util.Arrays;

/**
 * Colors for the key bar and the session drawer.
 *
 * The mode comes from `wallpaper-colors` in termux.properties:
 * - `bold`:   keys and drawer are filled with the phone's wallpaper colors (default).
 * - `subtle`: the same dark or light keys as `off`, with the wallpaper's accent, plus the matching drawer.
 * - `off`:    the purple SkorpioNet accent and the normal Termux drawer.
 *
 * Android publishes the wallpaper colors since Android 12. Older versions always use `off`.
 * The terminal's own colors (colors.properties) are never changed, only followed.
 */
public final class WallpaperTheme {

    /** Accent for latched CTRL/ALT keys and pressed keys when wallpaper colors are off. */
    static final int DEFAULT_ACCENT_COLOR = 0xFF5A47E1;

    /** Key bar colors. */
    public final int bar, keyFill, keyStroke, keyPressed, keyText, keyActiveFill, keyActiveText;
    /** Session drawer colors, used only if {@link #themedDrawer} is {@code true}. */
    public final boolean themedDrawer;
    public final int drawerBackground, drawerText, drawerErrorText, drawerAccent, drawerOnAccent,
        drawerSelected, drawerSelectedText, drawerOutline;

    private final int[][] mColors;

    private WallpaperTheme(int[] keys, @Nullable int[] drawer) {
        mColors = new int[][]{keys, drawer};
        bar = keys[0]; keyFill = keys[1]; keyStroke = keys[2]; keyText = keys[3];
        keyActiveFill = keys[4]; keyActiveText = keys[5];
        keyPressed = blend(keyFill, keyActiveFill, 0.35f);

        themedDrawer = drawer != null;
        int[] d = themedDrawer ? drawer : new int[8];
        drawerBackground = d[0]; drawerText = d[1]; drawerErrorText = d[2]; drawerAccent = d[3];
        drawerOnAccent = d[4]; drawerSelected = d[5]; drawerSelectedText = d[6]; drawerOutline = d[7];
    }

    /**
     * @param mode One of the {@code IVALUE_WALLPAPER_COLORS_*} values.
     * @param background The terminal's background color.
     * @param foreground The terminal's text color.
     */
    @NonNull
    public static WallpaperTheme create(@NonNull Context context, String mode, int background, int foreground) {
        int bg = background | 0xFF000000;
        int fg = foreground | 0xFF000000;
        boolean light = relativeLuminance(bg) > 0.5;

        Palette p = TermuxPropertyConstants.IVALUE_WALLPAPER_COLORS_OFF.equals(mode) ? null : Palette.read(context);
        if (p == null)
            return new WallpaperTheme(terminalKeys(bg, fg, light, DEFAULT_ACCENT_COLOR), null);

        int[] keys;
        if (TermuxPropertyConstants.IVALUE_WALLPAPER_COLORS_SUBTLE.equals(mode))
            keys = terminalKeys(bg, fg, light, p.accent500);
        else if (light)
            keys = new int[]{p.neutral50, p.secondary100, p.secondary200, p.secondary900, p.accent600, 0xFFFFFFFF};
        else
            keys = new int[]{p.darkSurface, p.secondary700, p.secondary600, p.secondary100, p.accent200, p.accent800};

        int[] drawer = light ?
            new int[]{p.neutral50, p.neutral900, 0xFFB3261E, p.accent600, 0xFFFFFFFF, p.secondary100, p.secondary900, p.secondary200} :
            new int[]{p.darkSurface, p.neutral100, 0xFFF2B8B5, p.accent200, p.accent800, p.secondary700, p.secondary100, p.secondary600};
        return new WallpaperTheme(keys, drawer);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof WallpaperTheme && Arrays.deepEquals(mColors, ((WallpaperTheme) other).mColors);
    }

    @Override
    public int hashCode() {
        return Arrays.deepHashCode(mColors);
    }

    /** Keys mixed from the terminal's own background and text color, with a hint of the accent. */
    private static int[] terminalKeys(int bg, int fg, boolean light, int accent) {
        if (light)
            return new int[]{
                blend(blend(bg, fg, 0.04f), accent, 0.04f),
                bg,
                blend(blend(bg, fg, 0.12f), accent, 0.08f),
                fg, accent, 0xFFFFFFFF};
        return new int[]{
            blend(blend(bg, fg, 0.04f), accent, 0.06f),
            blend(blend(bg, fg, 0.09f), accent, 0.12f),
            blend(blend(bg, fg, 0.14f), accent, 0.15f),
            fg, accent, 0xFFFFFFFF};
    }

    /** Background of a row in the session list: rounded, and filled for the current session. */
    @NonNull
    public Drawable newSessionRowBackground(@NonNull Context context) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_activated}, rounded(context, drawerSelected, 0, 16));
        states.addState(new int[0], new RippleDrawable(ColorStateList.valueOf(withAlpha(drawerAccent, 0x33)),
            null, rounded(context, 0xFFFFFFFF, 0, 16)));
        return new InsetDrawable(states, dp(context, 8), dp(context, 2), dp(context, 8), dp(context, 2));
    }

    /** Background of a button at the bottom of the drawer: a filled or an outlined pill. */
    @NonNull
    public Drawable newDrawerButtonBackground(@NonNull Context context, boolean filled) {
        Drawable pill = filled ? rounded(context, drawerAccent, 0, 22) : rounded(context, drawerBackground, drawerOutline, 22);
        Drawable ripple = new RippleDrawable(
            ColorStateList.valueOf(withAlpha(filled ? drawerOnAccent : drawerAccent, 0x33)), pill, null);
        return new InsetDrawable(ripple, dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4));
    }

    /** Text colors of a row in the session list. */
    @NonNull
    public ColorStateList newSessionRowTextColors(boolean failed) {
        if (failed) return ColorStateList.valueOf(drawerErrorText);
        return new ColorStateList(new int[][]{{android.R.attr.state_activated}, {}},
            new int[]{drawerSelectedText, drawerText});
    }

    private static Drawable rounded(Context context, int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(context, radius));
        if (stroke != 0) drawable.setStroke(dp(context, 1), stroke);
        return drawable;
    }

    public static int dp(@NonNull Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private static int blend(int from, int to, float amount) {
        int r = Math.round(((from >> 16) & 0xFF) * (1 - amount) + ((to >> 16) & 0xFF) * amount);
        int g = Math.round(((from >> 8) & 0xFF) * (1 - amount) + ((to >> 8) & 0xFF) * amount);
        int b = Math.round((from & 0xFF) * (1 - amount) + (to & 0xFF) * amount);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static double relativeLuminance(int color) {
        double[] channels = {((color >> 16) & 0xFF) / 255.0, ((color >> 8) & 0xFF) / 255.0, (color & 0xFF) / 255.0};
        for (int i = 0; i < 3; i++)
            channels[i] = channels[i] <= 0.03928 ? channels[i] / 12.92 : Math.pow((channels[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
    }

    /** The wallpaper colors that Android publishes as `android.R.color.system_*`. */
    private static final class Palette {
        final int accent200, accent500, accent600, accent800;
        final int secondary100, secondary200, secondary600, secondary700, secondary900;
        final int neutral50, neutral100, neutral900, darkSurface;

        private Palette(Context c) {
            accent200 = color(c, "accent1_200");
            accent500 = color(c, "accent1_500");
            accent600 = color(c, "accent1_600");
            accent800 = color(c, "accent1_800");
            secondary100 = color(c, "accent2_100");
            secondary200 = color(c, "accent2_200");
            secondary600 = color(c, "accent2_600");
            secondary700 = color(c, "accent2_700");
            secondary900 = color(c, "accent2_900");
            neutral50 = color(c, "neutral1_50");
            neutral100 = color(c, "neutral1_100");
            neutral900 = color(c, "neutral1_900");
            darkSurface = blend(neutral900, color(c, "neutral1_800"), 0.2f);
        }

        /** Returns {@code null} if this phone doesn't publish wallpaper colors. */
        @Nullable
        static Palette read(Context context) {
            if (Build.VERSION.SDK_INT < 31) return null;
            try {
                return new Palette(context);
            } catch (Resources.NotFoundException e) {
                return null;
            }
        }

        // Looked up by name, since the app is compiled against an older Android that doesn't have them.
        @SuppressLint("DiscouragedApi")
        private static int color(Context context, String name) {
            Resources resources = context.getResources();
            int id = resources.getIdentifier("system_" + name, "color", "android");
            return resources.getColor(id, context.getTheme()) | 0xFF000000;
        }
    }

}
