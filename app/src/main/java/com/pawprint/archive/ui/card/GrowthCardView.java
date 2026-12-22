package com.pawprint.archive.ui.card;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.pawprint.archive.R;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.PetRecord;
import com.pawprint.archive.ui.pet.PetListAdapter;
import com.pawprint.archive.ui.pet.RecordListAdapter;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 自定义成长分享卡片 View（对应 TP26 Canvas 自定义 View，3:4 海报比例）。
 *
 * 精修视觉：
 * - 奶油暖底 + 柔光装饰光晕 + 细暖描边；
 * - Path.clipPath 圆形头像 + 焦糖色外环；
 * - 「一起走过 N 天」呼吸感留白；
 * - 体重曲线含 22% 上下留白缓冲 + 半透明焦糖面积渐变填充 + 同日自动精确到 HH:mm；
 * - 关键成长足迹自动去重语义 + 底部手绘爪印与日期。
 */
public class GrowthCardView extends View {

    private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint decorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint whiteBoxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boxBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentNumberPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subtitlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint areaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pawPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    private final RectF tempRect = new RectF();
    private final Path clipPath = new Path();
    private final Path curvePath = new Path();
    private final Path areaPath = new Path();
    private final SimpleDateFormat dayFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
    private final SimpleDateFormat shortDateFormat = new SimpleDateFormat("MM/dd", Locale.CHINA);
    private final SimpleDateFormat shortTimeFormat = new SimpleDateFormat("HH:mm", Locale.CHINA);

    private int primaryDeepColor;
    private Pet pet;
    private Bitmap avatarBitmap;
    private final List<PetRecord> allRecords = new ArrayList<>();
    private final List<PetRecord> weightPoints = new ArrayList<>();
    private long daysTogether = 1;

    public GrowthCardView(Context context) {
        super(context);
        init(context);
    }

    public GrowthCardView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public GrowthCardView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        int cream = ContextCompat.getColor(context, R.color.cream);
        int primary = ContextCompat.getColor(context, R.color.primary);
        int primarySoft = ContextCompat.getColor(context, R.color.primary_soft);
        primaryDeepColor = ContextCompat.getColor(context, R.color.primary_deep);
        int surface = ContextCompat.getColor(context, R.color.surface);
        int textPrimary = ContextCompat.getColor(context, R.color.text_primary);
        int textMuted = ContextCompat.getColor(context, R.color.text_muted);
        int iconCream = ContextCompat.getColor(context, R.color.icon_cream);
        int lineColor = ContextCompat.getColor(context, R.color.line);

        cardPaint.setColor(cream);
        cardPaint.setStyle(Paint.Style.FILL);

        borderPaint.setColor(primary);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(1.5f));

        decorPaint.setColor(primary);
        decorPaint.setAlpha(68);
        decorPaint.setStyle(Paint.Style.FILL);

        whiteBoxPaint.setColor(surface);
        whiteBoxPaint.setStyle(Paint.Style.FILL);

        boxBorderPaint.setColor(lineColor);
        boxBorderPaint.setStyle(Paint.Style.STROKE);
        boxBorderPaint.setStrokeWidth(dp(1f));

        titlePaint.setColor(textPrimary);
        titlePaint.setTypeface(Typeface.DEFAULT_BOLD);

        accentNumberPaint.setColor(primaryDeepColor);
        accentNumberPaint.setTypeface(Typeface.DEFAULT_BOLD);

        subtitlePaint.setColor(textMuted);
        labelPaint.setColor(primaryDeepColor);

        linePaint.setColor(primaryDeepColor);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(2.5f));
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        areaPaint.setStyle(Paint.Style.FILL);

        gridPaint.setColor(lineColor);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(dp(1f));

        dotPaint.setColor(primaryDeepColor);
        dotPaint.setStyle(Paint.Style.FILL);

        dotRingPaint.setColor(surface);
        dotRingPaint.setStyle(Paint.Style.FILL);

        pawPaint.setColor(iconCream);
        pawPaint.setStyle(Paint.Style.FILL);

        // 确保主柔光圆用柔和奶色
        if (primarySoft != 0) {
            decorPaint.setAlpha(60);
        }
    }

    public void setCardData(@NonNull Pet pet, @Nullable Bitmap avatarBitmap, @Nullable List<PetRecord> records) {
        this.pet = pet;
        this.avatarBitmap = avatarBitmap;
        this.allRecords.clear();
        this.weightPoints.clear();

        if (records != null) {
            this.allRecords.addAll(records);
            for (PetRecord r : records) {
                if (r.type == PetRecord.TYPE_WEIGHT && r.value != null) {
                    weightPoints.add(r);
                }
            }
            Collections.sort(weightPoints, (a, b) -> Long.compare(a.happenAt, b.happenAt));
            if (weightPoints.size() > 6) {
                List<PetRecord> tail = new ArrayList<>(weightPoints.subList(weightPoints.size() - 6, weightPoints.size()));
                weightPoints.clear();
                weightPoints.addAll(tail);
            }
        }
        if (weightPoints.isEmpty() && pet.weightKg != null) {
            PetRecord base = new PetRecord();
            base.type = PetRecord.TYPE_WEIGHT;
            base.value = pet.weightKg;
            base.happenAt = pet.createdAt > 0 ? pet.createdAt : System.currentTimeMillis();
            weightPoints.add(base);
        }

        this.daysTogether = computeDaysTogether(pet);
        invalidate();
    }

    private long computeDaysTogether(Pet p) {
        long startMs = p.createdAt > 0 ? p.createdAt : System.currentTimeMillis();
        if (!TextUtils.isEmpty(p.birthday)) {
            try {
                Date bd = dayFormat.parse(p.birthday);
                if (bd != null && bd.getTime() <= System.currentTimeMillis()) {
                    startMs = bd.getTime();
                }
            } catch (ParseException ignored) {
                // 使用建档时间
            }
        }
        long diffDays = (System.currentTimeMillis() - startMs) / (24L * 60L * 60L * 1000L);
        return Math.max(1L, diffDays + 1L);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultWidth = Math.round(dp(320f));
        int width = resolveSize(defaultWidth, widthMeasureSpec);
        int height = Math.round(width * 4f / 3f);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        float pad = dp(20f);
        float radius = dp(24f);

        // 1. 奶油底圆角卡片 + 柔和光晕装饰 + 细暖内描边
        tempRect.set(dp(2f), dp(2f), w - dp(2f), h - dp(2f));
        canvas.drawRoundRect(tempRect, radius, radius, cardPaint);

        clipPath.reset();
        clipPath.addRoundRect(tempRect, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clipPath);
        canvas.drawCircle(w - dp(12f), dp(18f), dp(68f), decorPaint);
        canvas.drawCircle(dp(16f), h - dp(14f), dp(52f), decorPaint);
        canvas.restore();

        tempRect.set(dp(10f), dp(10f), w - dp(10f), h - dp(10f));
        canvas.drawRoundRect(tempRect, dp(18f), dp(18f), borderPaint);

        if (pet == null) {
            return;
        }

        // 2. 顶部圆形头像 + 宠物基本信息
        float avatarR = dp(31f);
        float avatarCx = pad + dp(6f) + avatarR;
        float avatarCy = pad + dp(12f) + avatarR;
        drawCircularAvatar(canvas, avatarCx, avatarCy, avatarR);

        float textLeft = avatarCx + avatarR + dp(14f);
        titlePaint.setTextSize(sp(20f));
        canvas.drawText(pet.name, textLeft, avatarCy - dp(4f), titlePaint);

        String breed = TextUtils.isEmpty(pet.breed)
                ? getContext().getString(R.string.pet_detail_breed_unset)
                : pet.breed;
        String meta = pet.species + " · " + breed + " · " + PetListAdapter.formatGender(getContext(), pet.gender);
        subtitlePaint.setTextSize(sp(12.5f));
        canvas.drawText(meta, textLeft, avatarCy + dp(16f), subtitlePaint);

        // 3. 「一起走过 N 天」主标语（更均衡的上下留白）
        float heroY = avatarCy + avatarR + dp(38f);
        String prefix = getContext().getString(R.string.card_days_prefix);
        String numStr = String.valueOf(daysTogether);
        String suffix = getContext().getString(R.string.card_days_suffix);

        titlePaint.setTextSize(sp(16f));
        accentNumberPaint.setTextSize(sp(30f));

        float x = pad + dp(6f);
        canvas.drawText(prefix, x, heroY, titlePaint);
        x += titlePaint.measureText(prefix) + dp(5f);
        canvas.drawText(numStr, x, heroY + dp(2f), accentNumberPaint);
        x += accentNumberPaint.measureText(numStr) + dp(5f);
        canvas.drawText(suffix, x, heroY, titlePaint);

        // 4. 体重变化曲线白卡（带细描边 + 渐变面积填充 + 上下留白缓冲）
        float chartTop = heroY + dp(20f);
        float chartBottom = chartTop + h * 0.30f;
        tempRect.set(pad + dp(2f), chartTop, w - pad - dp(2f), chartBottom);
        canvas.drawRoundRect(tempRect, dp(16f), dp(16f), whiteBoxPaint);
        canvas.drawRoundRect(tempRect, dp(16f), dp(16f), boxBorderPaint);
        drawWeightChart(canvas, tempRect);

        // 5. 近期关键记录摘要
        float listTop = chartBottom + dp(20f);
        float listBottom = h - pad - dp(44f);
        drawKeyRecords(canvas, pad + dp(6f), listTop, w - pad - dp(6f), listBottom);

        // 6. 底部爪印 + 日期印记
        float footerCy = h - pad - dp(14f);
        drawPawPrint(canvas, pad + dp(18f), footerCy, dp(10.5f));

        labelPaint.setTextSize(sp(12f));
        labelPaint.setTypeface(Typeface.DEFAULT_BOLD);
        canvas.drawText(
                getContext().getString(R.string.card_footer_brand),
                pad + dp(35f),
                footerCy + dp(4f),
                labelPaint
        );

        String today = dayFormat.format(new Date());
        subtitlePaint.setTextSize(sp(11f));
        float dateW = subtitlePaint.measureText(today);
        canvas.drawText(today, w - pad - dp(6f) - dateW, footerCy + dp(4f), subtitlePaint);
    }

    private void drawCircularAvatar(Canvas canvas, float cx, float cy, float r) {
        canvas.drawCircle(cx, cy, r, whiteBoxPaint);
        if (avatarBitmap != null && !avatarBitmap.isRecycled()) {
            clipPath.reset();
            clipPath.addCircle(cx, cy, r - dp(1.5f), Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clipPath);
            Rect src = centerCropSrc(avatarBitmap.getWidth(), avatarBitmap.getHeight());
            tempRect.set(cx - r, cy - r, cx + r, cy + r);
            canvas.drawBitmap(avatarBitmap, src, tempRect, bitmapPaint);
            canvas.restore();
        } else {
            drawPawPrint(canvas, cx, cy + dp(2f), r * 0.45f);
        }
        canvas.drawCircle(cx, cy, r, borderPaint);
    }

    private Rect centerCropSrc(int bw, int bh) {
        int side = Math.min(bw, bh);
        int left = (bw - side) / 2;
        int top = (bh - side) / 2;
        return new Rect(left, top, left + side, top + side);
    }

    private void drawWeightChart(Canvas canvas, RectF box) {
        float innerPadX = dp(14f);
        float titleY = box.top + dp(21f);
        titlePaint.setTextSize(sp(13f));
        canvas.drawText(getContext().getString(R.string.card_weight_chart_title), box.left + innerPadX, titleY, titlePaint);

        if (weightPoints.isEmpty()) {
            subtitlePaint.setTextSize(sp(12f));
            String empty = getContext().getString(R.string.card_weight_empty);
            float tw = subtitlePaint.measureText(empty);
            canvas.drawText(empty, box.centerX() - tw / 2f, box.centerY() + dp(8f), subtitlePaint);
            return;
        }

        float plotLeft = box.left + dp(28f);
        float plotRight = box.right - dp(28f);
        float plotTop = titleY + dp(27f);
        float plotBottom = box.bottom - dp(26f);

        // 参考底线
        canvas.drawLine(plotLeft - dp(10f), plotTop, plotRight + dp(10f), plotTop, gridPaint);
        canvas.drawLine(plotLeft - dp(10f), (plotTop + plotBottom) / 2f, plotRight + dp(10f), (plotTop + plotBottom) / 2f, gridPaint);
        canvas.drawLine(plotLeft - dp(10f), plotBottom, plotRight + dp(10f), plotBottom, gridPaint);

        double minW = Double.MAX_VALUE;
        double maxW = Double.MIN_VALUE;
        for (PetRecord r : weightPoints) {
            if (r.value != null) {
                minW = Math.min(minW, r.value);
                maxW = Math.max(maxW, r.value);
            }
        }
        double span = maxW - minW;
        if (span < 0.2) {
            minW = Math.max(0.0, minW - 0.6);
            maxW = maxW + 0.6;
        } else {
            // 上下各留 22% 视觉缓冲，数据点与数值永不贴顶贴底
            double margin = span * 0.22;
            minW = Math.max(0.0, minW - margin);
            maxW = maxW + margin;
        }

        // 检查是否全在同一天：若同天则横轴显示 HH:mm 避免重复出现两次相同日期
        Set<String> distinctDays = new HashSet<>();
        for (PetRecord r : weightPoints) {
            distinctDays.add(shortDateFormat.format(new Date(r.happenAt)));
        }
        boolean allSameDay = weightPoints.size() > 1 && distinctDays.size() == 1;

        int n = weightPoints.size();
        float[] xs = new float[n];
        float[] ys = new float[n];

        curvePath.reset();
        areaPath.reset();
        for (int i = 0; i < n; i++) {
            double val = weightPoints.get(i).value != null ? weightPoints.get(i).value : minW;
            float ratioY = (float) ((val - minW) / (maxW - minW));
            xs[i] = (n == 1)
                    ? (plotLeft + plotRight) / 2f
                    : plotLeft + (plotRight - plotLeft) * i / (n - 1f);
            ys[i] = plotBottom - (plotBottom - plotTop) * ratioY;
            if (i == 0) {
                curvePath.moveTo(xs[i], ys[i]);
                areaPath.moveTo(xs[i], plotBottom);
                areaPath.lineTo(xs[i], ys[i]);
            } else {
                curvePath.lineTo(xs[i], ys[i]);
                areaPath.lineTo(xs[i], ys[i]);
            }
        }

        if (n >= 2) {
            areaPath.lineTo(xs[n - 1], plotBottom);
            areaPath.close();
            int topColor = Color.argb(56, Color.red(primaryDeepColor),
                    Color.green(primaryDeepColor), Color.blue(primaryDeepColor));
            areaPaint.setShader(new LinearGradient(
                    0f, plotTop, 0f, plotBottom,
                    topColor, Color.TRANSPARENT, Shader.TileMode.CLAMP));
            canvas.drawPath(areaPath, areaPaint);
            canvas.drawPath(curvePath, linePaint);
        }

        labelPaint.setTextSize(sp(10.5f));
        labelPaint.setTypeface(Typeface.DEFAULT_BOLD);
        subtitlePaint.setTextSize(sp(10f));

        for (int i = 0; i < n; i++) {
            canvas.drawCircle(xs[i], ys[i], dp(5.5f), dotRingPaint);
            canvas.drawCircle(xs[i], ys[i], dp(3.8f), dotPaint);

            String valLabel = String.format(Locale.CHINA, "%.1fkg", weightPoints.get(i).value);
            float vw = labelPaint.measureText(valLabel);
            canvas.drawText(valLabel, xs[i] - vw / 2f, ys[i] - dp(11f), labelPaint);

            Date d = new Date(weightPoints.get(i).happenAt);
            String xLabel = allSameDay ? shortTimeFormat.format(d) : shortDateFormat.format(d);
            float dw = subtitlePaint.measureText(xLabel);
            canvas.drawText(xLabel, xs[i] - dw / 2f, box.bottom - dp(8f), subtitlePaint);
        }
    }

    private void drawKeyRecords(Canvas canvas, float left, float top, float right, float bottom) {
        titlePaint.setTextSize(sp(13f));
        canvas.drawText(getContext().getString(R.string.card_recent_records_title), left, top + dp(12f), titlePaint);

        if (allRecords.isEmpty()) {
            subtitlePaint.setTextSize(sp(12f));
            canvas.drawText(getContext().getString(R.string.card_recent_records_empty), left, top + dp(34f), subtitlePaint);
            return;
        }

        float rowY = top + dp(34f);
        float rowStep = dp(24f);
        int count = Math.min(3, allRecords.size());
        for (int i = 0; i < count; i++) {
            if (rowY > bottom) {
                break;
            }
            PetRecord rec = allRecords.get(i);
            canvas.drawCircle(left + dp(4f), rowY - dp(4f), dp(3f), pawPaint);

            String typeStr = RecordListAdapter.formatType(getContext(), rec.type);
            String cleanTitle = rec.title == null ? "" : rec.title.trim();
            String lineText = cleanTitle.startsWith(typeStr)
                    ? cleanTitle
                    : (typeStr + " · " + cleanTitle);
            if (rec.value != null && rec.type == PetRecord.TYPE_WEIGHT) {
                lineText += String.format(Locale.CHINA, "  %.1f kg", rec.value);
            }
            subtitlePaint.setTextSize(sp(12f));
            canvas.drawText(lineText, left + dp(14f), rowY, subtitlePaint);

            String dateStr = shortDateFormat.format(new Date(rec.happenAt));
            float dw = subtitlePaint.measureText(dateStr);
            canvas.drawText(dateStr, right - dw, rowY, subtitlePaint);
            rowY += rowStep;
        }
    }

    private void drawPawPrint(Canvas canvas, float cx, float cy, float size) {
        tempRect.set(cx - size * 0.65f, cy - size * 0.25f, cx + size * 0.65f, cy + size * 0.75f);
        canvas.drawOval(tempRect, pawPaint);
        float toeR = size * 0.24f;
        canvas.drawCircle(cx - size * 0.62f, cy - size * 0.42f, toeR, pawPaint);
        canvas.drawCircle(cx - size * 0.22f, cy - size * 0.72f, toeR, pawPaint);
        canvas.drawCircle(cx + size * 0.22f, cy - size * 0.72f, toeR, pawPaint);
        canvas.drawCircle(cx + size * 0.62f, cy - size * 0.42f, toeR, pawPaint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}
