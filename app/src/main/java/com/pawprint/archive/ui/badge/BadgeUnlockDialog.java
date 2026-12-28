package com.pawprint.archive.ui.badge;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.pawprint.archive.R;
import com.pawprint.archive.data.model.GrowthBadge;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 成长徽章解锁庆祝弹窗（含弹性缩放入场动画；支持多枚徽章顺序队列展示）。
 */
public final class BadgeUnlockDialog {

    private BadgeUnlockDialog() {
    }

    public static void showQueue(Activity activity, List<GrowthBadge> badges, int totalCount) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || badges == null || badges.isEmpty()) {
            return;
        }
        showAt(activity, badges, 0, totalCount);
    }

    private static void showAt(Activity activity, List<GrowthBadge> badges, int index, int totalCount) {
        if (index >= badges.size() || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        GrowthBadge badge = badges.get(index);
        showSingle(activity, badge, true, totalCount, 0L, () -> showAt(activity, badges, index + 1, totalCount));
    }

    /** 徽章墙点击查看已解锁徽章详情。 */
    public static void showPreview(Activity activity, GrowthBadge badge, long unlockedAt, int totalCount) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || badge == null) {
            return;
        }
        showSingle(activity, badge, false, totalCount, unlockedAt, null);
    }

    private static void showSingle(Activity activity,
                                   GrowthBadge badge,
                                   boolean isNewUnlock,
                                   int totalCount,
                                   long unlockedAt,
                                   Runnable onDismissed) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_badge_unlock, null);
        TextView txtBanner = view.findViewById(R.id.txt_badge_banner);
        BadgeMedalView medalView = view.findViewById(R.id.view_badge_medal);
        TextView txtName = view.findViewById(R.id.txt_badge_name);
        TextView txtMilestone = view.findViewById(R.id.txt_badge_milestone);
        TextView txtDesc = view.findViewById(R.id.txt_badge_desc);
        TextView txtProgress = view.findViewById(R.id.txt_badge_progress);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_badge_confirm);

        txtBanner.setText(isNewUnlock ? R.string.badge_dialog_banner_new : R.string.badge_dialog_banner_owned);
        medalView.setBadge(badge, true);
        txtName.setText(badge.name);
        txtMilestone.setText(badge.milestoneLabel);
        txtDesc.setText(badge.description);
        if (unlockedAt > 0) {
            String dateStr = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date(unlockedAt));
            txtProgress.setText(activity.getString(R.string.badge_dialog_unlocked_at_format, dateStr, totalCount));
        } else {
            txtProgress.setText(activity.getString(R.string.badge_dialog_total_format, totalCount));
        }
        btnConfirm.setText(isNewUnlock ? R.string.badge_dialog_confirm : R.string.badge_dialog_close);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setView(view)
                .setCancelable(true)
                .create();

        btnConfirm.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> {
            if (onDismissed != null) {
                onDismissed.run();
            }
        });
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        // 奖章弹性回弹动效
        medalView.setScaleX(0.35f);
        medalView.setScaleY(0.35f);
        medalView.setAlpha(0f);
        medalView.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(520)
                .setInterpolator(new OvershootInterpolator(1.6f))
                .start();
    }
}
