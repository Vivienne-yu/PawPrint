package com.pawprint.archive.ui.shared;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.pawprint.archive.R;
import com.pawprint.archive.data.model.SharedActivityLog;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 共享养宠管理与操作动态弹窗：展示 6 位邀请码（支持一键复制）、成员名单及精确变更日志。
 */
public final class SharedPanelDialog {

    private SharedPanelDialog() {
    }

    public static void show(Activity activity,
                            String shareCode,
                            List<String> members,
                            List<SharedActivityLog> activities) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_shared_activities, null);
        TextView txtCode = view.findViewById(R.id.txt_share_code);
        MaterialButton btnCopy = view.findViewById(R.id.btn_copy_code);
        TextView txtMembers = view.findViewById(R.id.txt_shared_members);
        TextView txtEmpty = view.findViewById(R.id.txt_activities_empty);
        ListView listView = view.findViewById(R.id.list_shared_activities);
        MaterialButton btnClose = view.findViewById(R.id.btn_close_shared_panel);

        String safeCode = TextUtils.isEmpty(shareCode) ? "------" : shareCode;
        txtCode.setText(safeCode);

        btnCopy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("PawPrintShareCode", safeCode));
                Toast.makeText(activity, activity.getString(R.string.shared_code_copied, safeCode),
                        Toast.LENGTH_SHORT).show();
            }
        });

        if (members != null && !members.isEmpty()) {
            txtMembers.setText(activity.getString(
                    R.string.shared_members_format, members.size(), TextUtils.join("、", members)));
        } else {
            txtMembers.setText(R.string.shared_members_loading);
        }

        boolean empty = (activities == null || activities.isEmpty());
        txtEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        listView.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (!empty) {
            listView.setAdapter(new ActivityLogAdapter(activity, activities));
        }

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setView(view)
                .create();
        btnClose.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private static final class ActivityLogAdapter extends BaseAdapter {
        private final LayoutInflater inflater;
        private final List<SharedActivityLog> items;
        private final SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);

        ActivityLogAdapter(Context ctx, List<SharedActivityLog> items) {
            this.inflater = LayoutInflater.from(ctx);
            this.items = items;
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public SharedActivityLog getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return items.get(position).id;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder h;
            if (convertView == null) {
                convertView = inflater.inflate(R.layout.item_shared_activity, parent, false);
                h = new ViewHolder(convertView);
                convertView.setTag(h);
            } else {
                h = (ViewHolder) convertView.getTag();
            }
            SharedActivityLog log = items.get(position);
            h.txtActor.setText(TextUtils.isEmpty(log.actorName) ? "共同养宠成员" : log.actorName);
            h.txtTime.setText(fmt.format(new Date(log.createdAt)));
            h.txtSummary.setText(log.summary);
            return convertView;
        }

        private static final class ViewHolder {
            final TextView txtActor;
            final TextView txtTime;
            final TextView txtSummary;

            ViewHolder(View root) {
                txtActor = root.findViewById(R.id.txt_act_actor);
                txtTime = root.findViewById(R.id.txt_act_time);
                txtSummary = root.findViewById(R.id.txt_act_summary);
            }
        }
    }
}
