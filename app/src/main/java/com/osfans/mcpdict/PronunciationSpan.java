package com.osfans.mcpdict;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.Selection;
import android.text.Spannable;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ReplacementSpan;
import android.view.MotionEvent;
import android.widget.TextView;

import androidx.annotation.NonNull;

import java.util.List;

/** One occurrence, not one dictionary entry. The host text keeps its original UTF-16 offsets. */
final class PronunciationSpan extends ReplacementSpan {
    private final Paint phonetics;
    private final int width;
    private final int gap;
    private final String glyph;
    private final List<DB.TextReading> readings;
    private final int accent;
    private float left;
    int selected;

    PronunciationSpan(String glyph, List<DB.TextReading> readings, int selected,
                      Paint characters, Paint phonetics, int accent, int maxWidth) {
        this.glyph = glyph;
        this.readings = readings;
        this.selected = selected < readings.size() ? selected : 0;
        this.phonetics = phonetics;
        this.accent = accent;
        gap = Math.max(1, Math.round(characters.getTextSize() / 12f));
        // Keep neighbouring text in place when the reader chooses a different pronunciation.
        float widest = characters.measureText(glyph);
        for (DB.TextReading option : readings) {
            widest = Math.max(widest, phonetics.measureText(option.sound()));
        }
        width = Math.min(maxWidth, (int) Math.ceil(widest) + 4 * gap);
    }

    String selectedSound() {
        return readings.get(selected).sound();
    }

    @Override public int getSize(@NonNull Paint paint, CharSequence text, int start, int end,
                                 Paint.FontMetricsInt metrics) {
        if (metrics != null) {
            paint.getFontMetricsInt(metrics);
            int extra = (int) Math.ceil(phonetics.descent() - phonetics.ascent()) + gap;
            metrics.ascent -= extra;
            metrics.top -= extra;
        }
        return width;
    }

    @Override public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end,
                               float x, int top, int y, int bottom, @NonNull Paint paint) {
        left = x;
        float center = x + width / 2f;
        String sound = selectedSound();
        float size = phonetics.measureText(sound);
        float baseline = y + paint.ascent() - gap - phonetics.descent();
        canvas.save();
        if (size > width - 2 * gap) {
            canvas.scale((width - 2 * gap) / size, 1f, center, baseline);
        }
        canvas.drawText(sound, center - size / 2f, baseline, phonetics);
        canvas.restore();

        int oldColor = paint.getColor();
        boolean underline = paint.isUnderlineText();
        if (readings.size() > 1) {
            paint.setColor(accent);
            paint.setUnderlineText(true);
        }
        canvas.drawText(glyph, center - paint.measureText(glyph) / 2f, y, paint);
        paint.setUnderlineText(underline);
        paint.setColor(oldColor);
    }

    // At the boundary between two adjacent polyphones Android's default link hit-test can
    // return the preceding link. Use the actual drawn cell for taps, keep keyboard link support.
    static final class Movement extends LinkMovementMethod {
        @Override public boolean onTouchEvent(TextView view, Spannable buffer, MotionEvent event) {
            if (event.getActionMasked() != MotionEvent.ACTION_UP) {
                return super.onTouchEvent(view, buffer, event);
            }
            Selection.removeSelection(buffer);
            Layout layout = view.getLayout();
            int y = (int) event.getY() - view.getTotalPaddingTop() + view.getScrollY();
            float x = event.getX() - view.getTotalPaddingLeft() + view.getScrollX();
            if (layout == null || y < 0 || y >= layout.getHeight()) return true;
            int line = layout.getLineForVertical(y);
            int start = layout.getLineStart(line), end = layout.getLineEnd(line);
            for (PronunciationSpan span : buffer.getSpans(start, end, PronunciationSpan.class)) {
                if (x < span.left || x >= span.left + span.width) continue;
                int a = buffer.getSpanStart(span), b = buffer.getSpanEnd(span);
                for (ClickableSpan link : buffer.getSpans(a, b, ClickableSpan.class)) {
                    link.onClick(view);
                    return true;
                }
                break;
            }
            return true;
        }
    }
}
