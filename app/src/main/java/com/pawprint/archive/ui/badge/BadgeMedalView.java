package com.pawprint.archive.ui.badge;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import com.pawprint.archive.data.model.GrowthBadge;

/**
 * 自定义 Canvas 成长徽章奖章视图：
 * 根据徽章等级绘制专属暖色奖章底盘、外环光圈与主图形（爪印 / 嫩芽 / 星芒 / 皇冠），
 * 未解锁态自动呈现柔和暖灰质感。
 */
public class BadgeMedalView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();

    private int badgeStyle = GrowthBadge.STYLE_PAW;
    private int primaryColor = 0xFFC98756;
    private int softBgColor = 0xFFFBEFE4;
    private boolean unlocked = false;

    public BadgeMedalView(Context context) {
        super(context);
    }

    public BadgeMedalView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public BadgeMedalView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setBadge(GrowthBadge badge, boolean isUnlocked) {
        if (badge != null) {
            this.badgeStyle = badge.style;
            this.primaryColor = badge.primaryColor;
            this.softBgColor = badge.softBgColor;
        }
        this.unlocked = isUnlocked;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float size = Math.min(w, h);
        if (size <= 0) {
            return;
        }
        float cx = w / 2f;
        float cy = h / 2f;
        float r = size * 0.45f;

        int mainCol = unlocked ? primaryColor : 0xFFB8AEA2;
        int bgCol = unlocked ? softBgColor : 0xFFF0ECE6;
        int ringCol = unlocked ? mainCol : 0xFFD9D1C7;

        // 1. 外层柔光底环
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(bgCol);
        canvas.drawCircle(cx, cy, r, paint);

        // 2. 双层金属边框
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2f, size * 0.042f));
        paint.setColor(ringCol);
        canvas.drawCircle(cx, cy, r * 0.92f, paint);

        paint.setStrokeWidth(Math.max(1.2f, size * 0.018f));
        paint.setAlpha(unlocked ? 140 : 100);
        canvas.drawCircle(cx, cy, r * 0.78f, paint);
        paint.setAlpha(255);

        // 3. 装饰顶部小图标（按等级区分）
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(mainCol);
        if (badgeStyle == GrowthBadge.STYLE_SPROUT) {
            drawSprout(canvas, cx, cy - r * 0.44f, r * 0.24f);
        } else if (badgeStyle == GrowthBadge.STYLE_STAR) {
            drawStar(canvas, cx, cy - r * 0.44f, r * 0.20f);
        } else if (badgeStyle == GrowthBadge.STYLE_CROWN) {
            drawCrown(canvas, cx, cy - r * 0.43f, r * 0.34f, r * 0.20f);
        }

        // 4. 核心爪印图形
        float pawCenterY = (badgeStyle == GrowthBadge.STYLE_PAW) ? cy + r * 0.06f : cy + r * 0.16f;
        float pawScale = (badgeStyle == GrowthBadge.STYLE_PAW) ? r * 0.48f : r * 0.38f;
        drawPaw(canvas, cx, pawCenterY, pawScale);
    }

    private void drawPaw(Canvas canvas, float cx, float cy, float scale) {
        // 主掌垫
        oval.set(cx - scale * 0.56f, cy - scale * 0.18f, cx + scale * 0.56f, cy + scale * 0.54f);
        canvas.drawOval(oval, paint);

        // 四个脚趾垫
        float toeR = scale * 0.20f;
        canvas.drawCircle(cx - scale * 0.54f, cy - scale * 0.30f, toeR * 0.92f, paint);
        canvas.drawCircle(cx - scale * 0.20f, cy - scale * 0.52f, toeR, paint);
        canvas.drawCircle(cx + scale * 0.20f, cy - scale * 0.52f, toeR, paint);
        canvas.drawCircle(cx + scale * 0.54f, cy - scale * 0.30f, toeR * 0.92f, paint);
    }

    private void drawSprout(Canvas canvas, float cx, float cy, float s) {
        // 左叶
        oval.set(cx - s * 1.15f, cy - s * 0.45f, cx - s * 0.05f, cy + s * 0.40f);
        canvas.save();
        canvas.rotate(-22f, cx - s * 0.55f, cy);
        canvas.drawOval(oval, paint);
        canvas.restore();
        // 右叶
        oval.set(cx + s * 0.05f, cy - s * 0.45f, cx + s * 1.15f, cy + s * 0.40f);
        canvas.save();
        canvas.rotate(22f, cx + s * 0.55f, cy);
        canvas.drawOval(oval, paint);
        canvas.restore();
    }

    private void drawStar(Canvas canvas, float cx, float cy, float outerR) {
        float innerR = outerR * 0.45f;
        path.reset();
        for (int i = 0; i < 10; i++) {
            double angle = Math.toRadians(-90 + i * 36);
            float rad = (i % 2 == 0) ? outerR : innerR;
            float x = cx + (float) (Math.cos(angle) * rad);
            float y = cy + (float) (Math.sin(angle) * rad);
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
        canvas.drawPath(path, paint);
    }

    private void drawCrown(Canvas canvas, float cx, float cy, float halfW, float halfH) {
        path.reset();
        path.moveTo(cx - halfW, cy + halfH);
        path.lineTo(cx - halfW * 1.05f, cy - halfH * 0.4f);
        path.lineTo(cx - halfW * 0.42f, cy + halfH * 0.15f);
        path.lineTo(cx, cy - halfH);
        path.lineTo(cx + halfW * 0.42f, cy + halfH * 0.15f);
        path.lineTo(cx + halfW * 1.05f, cy - halfH * 0.4f);
        path.lineTo(cx + halfW, cy + halfH);
        path.close();
        canvas.drawPath(path, paint);
    }
}
