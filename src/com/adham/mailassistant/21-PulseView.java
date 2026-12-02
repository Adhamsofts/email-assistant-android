package com.adham.mailassistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

public class PulseView extends View {
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint avatar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint letter = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float phase = 0f;
    private final ValueAnimator anim;
    private final String glyph;

    public PulseView(Context ctx, String glyph, int avatarColor) {
        super(ctx);
        this.glyph = glyph;
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Color.rgb(90, 140, 255));
        avatar.setStyle(Paint.Style.FILL);
        avatar.setColor(avatarColor);
        letter.setColor(Color.WHITE);
        letter.setTextAlign(Paint.Align.CENTER);
        letter.setFakeBoldText(true);
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(2200);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> { phase = (Float) a.getAnimatedValue(); invalidate(); });
    }

    @Override
    protected void onAttachedToWindow() { super.onAttachedToWindow(); anim.start(); }
    @Override
    protected void onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow(); }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float avatarR = Math.min(getWidth(), getHeight()) * 0.26f;
        float maxR = Math.min(getWidth(), getHeight()) * 0.48f;
        for (int i = 0; i < 3; i++) {
            float t = (phase + i / 3f) % 1f;
            ring.setAlpha((int) (120 * (1f - t)));
            ring.setStrokeWidth(6f * (1f - t) + 2f);
            c.drawCircle(cx, cy, avatarR + (maxR - avatarR) * t, ring);
        }
        c.drawCircle(cx, cy, avatarR, avatar);
        letter.setTextSize(avatarR * 0.9f);
        RectF b = new RectF();
        Paint.FontMetrics fm = letter.getFontMetrics();
        c.drawText(glyph, cx, cy - (fm.ascent + fm.descent) / 2f, letter);
    }
}
