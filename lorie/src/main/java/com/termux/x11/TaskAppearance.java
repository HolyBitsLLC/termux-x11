package com.termux.x11;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Gives tagged windows their own label and icon in Android's Recents/multitask UI.
 *
 * Callers can pass {@link #EXTRA_TASK_ICON}, {@link #EXTRA_TASK_LABEL} and
 * {@link #EXTRA_TASK_CONTEXT_NAME} on the launch intent. Named contexts get a generated
 * Termux-style icon (dark rounded tile, white {@code >_} mark and the context name in bold
 * white text). Without a context name the icon falls back to the {@link #EXTRA_TASK_ICON}
 * mapping. The main desktop activity is intentionally left untouched.
 */
final class TaskAppearance {
    /** String extra: one of personal, agents, cfa, stream, default (plus aliases). */
    public static final String EXTRA_TASK_ICON = "com.termux.x11.extra.TASK_ICON";
    /** Optional string extra overriding the task label. */
    public static final String EXTRA_TASK_LABEL = "com.termux.x11.extra.TASK_LABEL";
    /** Optional string extra with the short context name drawn on the task icon. */
    public static final String EXTRA_TASK_CONTEXT_NAME = "com.termux.x11.extra.TASK_CONTEXT_NAME";

    private static final int TASK_ICON_SIZE = 192;
    private static final float TASK_ICON_RADIUS = 42f;
    private static final Typeface TASK_ICON_TYPEFACE = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
    private static final String[] LABEL_SUFFIXES = { " desktop", " x11" };

    private enum Kind {
        PERSONAL, AGENTS, CFA, STREAM, DEFAULT
    }

    private TaskAppearance() {
    }

    @SuppressWarnings("deprecation")
    static void apply(@NonNull Activity activity, @Nullable Intent intent, @Nullable String tag) {
        if (!(activity instanceof MainActivity.MainActivityTagged))
            return;

        Kind kind = resolveKind(intent, tag);
        String label = intent != null ? intent.getStringExtra(EXTRA_TASK_LABEL) : null;
        if (label != null)
            label = label.trim();
        if (label == null || label.isEmpty())
            label = activity.getString(labelRes(kind));

        String contextName = resolveContextName(intent, tag);
        Bitmap icon = contextName != null ? renderNamedIcon(activity, contextName, kind) : null;
        if (icon == null)
            icon = renderIcon(activity, iconRes(kind));

        // Samsung One UI reads the activity title for the recents card title while stock
        // Android reads the TaskDescription label; setting both keeps them consistent.
        activity.setTitle(label);
        ActivityManager.TaskDescription description = icon != null
                ? new ActivityManager.TaskDescription(label, icon)
                : new ActivityManager.TaskDescription(label);
        activity.setTaskDescription(description);
    }

    /**
     * Returns the type-specific activity-alias class that should host this tagged window, or null
     * when the generic entry point (and its default icon/label) is appropriate.
     */
    @Nullable
    static String requiredAliasClassName(@Nullable Intent intent, @Nullable String tag) {
        switch (resolveKind(intent, tag)) {
            case PERSONAL:
                return "com.termux.x11.TaggedWindowPersonalActivity";
            case AGENTS:
                return "com.termux.x11.TaggedWindowAgentsActivity";
            case CFA:
                return "com.termux.x11.TaggedWindowCfaActivity";
            case STREAM:
                return "com.termux.x11.TaggedWindowStreamActivity";
            default:
                return null;
        }
    }

    @NonNull
    private static Kind resolveKind(@Nullable Intent intent, @Nullable String tag) {
        Kind fromKey = parseIconKey(intent != null ? intent.getStringExtra(EXTRA_TASK_ICON) : null);
        if (fromKey != null)
            return fromKey;
        Kind fromTag = parseTag(tag);
        if (fromTag != null)
            return fromTag;
        if (intent != null) {
            Kind fromName = parseTag(intent.getStringExtra(EXTRA_TASK_CONTEXT_NAME));
            if (fromName != null)
                return fromName;
            Kind fromLabel = parseTag(intent.getStringExtra(EXTRA_TASK_LABEL));
            if (fromLabel != null)
                return fromLabel;
        }
        return Kind.DEFAULT;
    }

    @Nullable
    private static Kind parseIconKey(@Nullable String raw) {
        if (raw == null)
            return null;
        String key = normalize(raw);
        switch (key) {
            case "personal":
            case "person":
            case "user":
                return Kind.PERSONAL;
            case "agents":
            case "agent":
            case "bot":
            case "robot":
                return Kind.AGENTS;
            case "cfa":
            case "cfa-desktop":
                return Kind.CFA;
            case "stream":
            case "streaming":
            case "cast":
            case "screen":
                return Kind.STREAM;
            case "default":
            case "termux":
            case "termux-x11":
                return Kind.DEFAULT;
            default:
                return null;
        }
    }

    @Nullable
    private static Kind parseTag(@Nullable String tag) {
        if (tag == null)
            return null;
        String normalized = normalize(tag);
        if (normalized.isEmpty())
            return null;
        for (String token : normalized.split("-")) {
            switch (token) {
                case "personal":
                case "person":
                case "user":
                case "home":
                case "house":
                    return Kind.PERSONAL;
                case "agents":
                case "agent":
                case "bot":
                case "robot":
                    return Kind.AGENTS;
                case "cfa":
                    return Kind.CFA;
                case "stream":
                case "streaming":
                case "cast":
                    return Kind.STREAM;
                default:
                    break;
            }
        }
        return null;
    }

    @Nullable
    private static String resolveContextName(@Nullable Intent intent, @Nullable String tag) {
        if (intent != null) {
            String explicit = nonEmpty(intent.getStringExtra(EXTRA_TASK_CONTEXT_NAME));
            if (explicit != null)
                return explicit;
            String label = nonEmpty(intent.getStringExtra(EXTRA_TASK_LABEL));
            if (label != null) {
                String stripped = stripLabelSuffix(label);
                if (!stripped.isEmpty())
                    return stripped;
            }
        }
        return contextNameFromTag(tag);
    }

    @NonNull
    private static String stripLabelSuffix(@NonNull String label) {
        String value = label.trim();
        boolean stripped = true;
        while (stripped && !value.isEmpty()) {
            stripped = false;
            String lower = value.toLowerCase(Locale.ROOT);
            for (String suffix : LABEL_SUFFIXES) {
                if (lower.endsWith(suffix)) {
                    value = value.substring(0, value.length() - suffix.length()).trim();
                    stripped = true;
                    break;
                }
            }
        }
        return value;
    }

    @Nullable
    private static String contextNameFromTag(@Nullable String tag) {
        String value = nonEmpty(tag);
        if (value == null)
            return null;
        String lower = value.toLowerCase(Locale.ROOT);
        String slug;
        if (lower.startsWith("context-"))
            slug = value.substring("context-".length());
        else if (lower.startsWith("context_"))
            slug = value.substring("context_".length());
        else
            return null;
        slug = slug.trim();
        if (slug.isEmpty())
            return null;
        StringBuilder result = new StringBuilder();
        for (String word : slug.split("[-_\\s]+")) {
            if (word.isEmpty())
                continue;
            String lowerWord = word.toLowerCase(Locale.ROOT);
            String display;
            if (lowerWord.equals("cfa"))
                display = "CFA";
            else if (lowerWord.equals("x11"))
                display = "X11";
            else
                display = Character.toUpperCase(lowerWord.charAt(0)) + lowerWord.substring(1);
            if (result.length() > 0)
                result.append(' ');
            result.append(display);
        }
        return result.length() > 0 ? result.toString() : null;
    }

    @Nullable
    private static String nonEmpty(@Nullable String value) {
        if (value == null)
            return null;
        value = value.trim();
        return value.isEmpty() ? null : value;
    }

    /** Lowercases and collapses runs of non-alphanumeric characters to single dashes. */
    @NonNull
    private static String normalize(@NonNull String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        boolean separator = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = Character.toLowerCase(raw.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                if (separator && out.length() > 0)
                    out.append('-');
                out.append(c);
                separator = false;
            } else {
                separator = true;
            }
        }
        return out.toString();
    }

    @StringRes
    private static int labelRes(@NonNull Kind kind) {
        switch (kind) {
            case PERSONAL:
                return R.string.task_label_personal;
            case AGENTS:
                return R.string.task_label_agents;
            case CFA:
                return R.string.task_label_cfa;
            case STREAM:
                return R.string.task_label_stream;
            default:
                return R.string.lorie_app_name;
        }
    }

    @DrawableRes
    private static int iconRes(@NonNull Kind kind) {
        switch (kind) {
            case PERSONAL:
                return R.drawable.task_ic_personal;
            case AGENTS:
                return R.drawable.task_ic_agents;
            case CFA:
                return R.drawable.task_ic_cfa;
            case STREAM:
                return R.drawable.task_ic_stream;
            default:
                return R.drawable.task_ic_default;
        }
    }

    @Nullable
    private static Bitmap renderIcon(@NonNull Activity activity, @DrawableRes int iconRes) {
        Drawable drawable = activity.getDrawable(iconRes);
        if (drawable == null)
            return null;
        try {
            Bitmap bitmap = Bitmap.createBitmap(TASK_ICON_SIZE, TASK_ICON_SIZE, Bitmap.Config.ARGB_8888);
            bitmap.setDensity(activity.getResources().getDisplayMetrics().densityDpi);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, TASK_ICON_SIZE, TASK_ICON_SIZE);
            drawable.draw(canvas);
            return bitmap;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Nullable
    private static Bitmap renderNamedIcon(@NonNull Activity activity, @NonNull String name, @NonNull Kind kind) {
        try {
            Bitmap bitmap = Bitmap.createBitmap(TASK_ICON_SIZE, TASK_ICON_SIZE, Bitmap.Config.ARGB_8888);
            bitmap.setDensity(activity.getResources().getDisplayMetrics().densityDpi);
            Canvas canvas = new Canvas(bitmap);
            drawNamedIcon(canvas, name, kind);
            return bitmap;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void drawNamedIcon(@NonNull Canvas canvas, @NonNull String name, @NonNull Kind kind) {
        float size = TASK_ICON_SIZE;

        Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
        background.setColor(0xFF121212);
        canvas.drawRoundRect(new RectF(0f, 0f, size, size), TASK_ICON_RADIUS, TASK_ICON_RADIUS, background);

        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(7f);
        border.setColor(accentColor(kind));
        border.setAlpha(210);
        canvas.drawRoundRect(new RectF(5f, 5f, size - 5f, size - 5f),
                TASK_ICON_RADIUS - 5f, TASK_ICON_RADIUS - 5f, border);

        // Termux-style ">_" mark.
        Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
        mark.setColor(Color.WHITE);
        mark.setStyle(Paint.Style.STROKE);
        mark.setStrokeWidth(10f);
        mark.setStrokeCap(Paint.Cap.SQUARE);
        mark.setStrokeJoin(Paint.Join.MITER);
        Path chevron = new Path();
        chevron.moveTo(51f, 22f);
        chevron.lineTo(81f, 44f);
        chevron.lineTo(51f, 66f);
        canvas.drawPath(chevron, mark);
        canvas.drawLine(91f, 66f, 141f, 66f, mark);

        drawFittedText(canvas, name, 12f, 78f, size - 12f, size - 8f);
    }

    private static int accentColor(@NonNull Kind kind) {
        switch (kind) {
            case PERSONAL:
                return 0xFF66BB6A;
            case AGENTS:
                return 0xFFBA68C8;
            case CFA:
                return 0xFF26A69A;
            case STREAM:
                return 0xFFEF5350;
            default:
                return 0xFF64B5F6;
        }
    }

    private static void drawFittedText(@NonNull Canvas canvas, @NonNull String text,
                                       float left, float top, float right, float bottom) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        paint.setColor(Color.WHITE);
        paint.setTypeface(TASK_ICON_TYPEFACE);
        paint.setTextAlign(Paint.Align.CENTER);
        float maxWidth = right - left;
        float maxHeight = bottom - top;
        float centerX = (left + right) / 2f;

        List<String> lines = null;
        Paint.FontMetrics metrics = null;
        float lineHeight = 0f;
        for (float textSize = 46f; textSize >= 14f; textSize -= 2f) {
            paint.setTextSize(textSize);
            List<String> candidate = wrapText(text, paint, maxWidth, 2);
            if (candidate == null)
                continue;
            Paint.FontMetrics candidateMetrics = paint.getFontMetrics();
            float candidateLineHeight = candidateMetrics.descent - candidateMetrics.ascent + textSize * 0.06f;
            if (candidate.size() * candidateLineHeight <= maxHeight) {
                lines = candidate;
                metrics = candidateMetrics;
                lineHeight = candidateLineHeight;
                break;
            }
        }
        if (lines == null) {
            paint.setTextSize(14f);
            metrics = paint.getFontMetrics();
            lineHeight = metrics.descent - metrics.ascent + 14f * 0.06f;
            String ellipsized = TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString();
            lines = Collections.singletonList(ellipsized);
        }

        float totalHeight = lines.size() * lineHeight;
        float baseline = top + (maxHeight - totalHeight) / 2f - metrics.ascent;
        for (int i = 0; i < lines.size(); i++)
            canvas.drawText(lines.get(i), centerX, baseline + i * lineHeight, paint);
    }

    @Nullable
    private static List<String> wrapText(@NonNull String text, @NonNull Paint paint,
                                         float maxWidth, int maxLines) {
        String[] words = text.trim().split("\\s+");
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty())
                continue;
            if (paint.measureText(word) > maxWidth)
                return null;
            if (line.length() == 0) {
                line.append(word);
            } else {
                String candidate = line.toString() + " " + word;
                if (paint.measureText(candidate) <= maxWidth) {
                    line.append(' ').append(word);
                } else {
                    lines.add(line.toString());
                    if (lines.size() >= maxLines)
                        return null;
                    line.setLength(0);
                    line.append(word);
                }
            }
        }
        if (line.length() > 0)
            lines.add(line.toString());
        return lines.size() <= maxLines ? lines : null;
    }
}
