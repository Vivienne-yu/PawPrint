package com.pawprint.archive.ui.reminder;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CompoundButton;
import android.widget.TextView;

import com.pawprint.archive.R;
import com.pawprint.archive.data.model.Reminder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 提醒列表适配器（对应教材 2.4 ListView + BaseAdapter + ViewHolder + 2.3.5 CheckBox 开关）。
 */
public class ReminderListAdapter extends BaseAdapter {

    public interface OnToggleListener {
        void onToggle(Reminder reminder, boolean enabled);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final OnToggleListener toggleListener;
    private final List<Reminder> items = new ArrayList<>();
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);

    public ReminderListAdapter(Context context, OnToggleListener toggleListener) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.toggleListener = toggleListener;
    }

    public void setItems(List<Reminder> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Reminder getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).id;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_reminder, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        Reminder rem = items.get(position);
        holder.txtType.setText(formatType(context, rem.type));
        holder.txtPetName.setText(TextUtils.isEmpty(rem.petName) ? "" : rem.petName);
        holder.txtTitle.setText(rem.title);
        holder.txtTime.setText(timeFormat.format(new Date(rem.nextAt)));

        if (!rem.enabled) {
            holder.txtStatus.setText(R.string.reminder_status_disabled);
        } else if (rem.notified && rem.repeatDays <= 0) {
            holder.txtStatus.setText(R.string.reminder_status_notified);
        } else if (rem.repeatDays > 0) {
            holder.txtStatus.setText(context.getString(R.string.reminder_status_repeat_format, rem.repeatDays));
        } else {
            holder.txtStatus.setText(R.string.reminder_status_pending);
        }

        // 先清监听再设勾选态，避免 convertView 复用时误触发回调
        holder.cbEnabled.setOnCheckedChangeListener(null);
        holder.cbEnabled.setChecked(rem.enabled);
        holder.cbEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
            rem.enabled = isChecked;
            if (toggleListener != null) {
                toggleListener.onToggle(rem, isChecked);
            }
        });

        float alpha = rem.enabled ? 1.0f : 0.58f;
        holder.txtTitle.setAlpha(alpha);
        holder.txtTime.setAlpha(alpha);

        return convertView;
    }

    public static String formatType(Context context, int type) {
        switch (type) {
            case Reminder.TYPE_VACCINE:
                return context.getString(R.string.reminder_type_vaccine);
            case Reminder.TYPE_DEWORM:
                return context.getString(R.string.reminder_type_deworm);
            case Reminder.TYPE_BIRTHDAY:
                return context.getString(R.string.reminder_type_birthday);
            case Reminder.TYPE_GROOM:
                return context.getString(R.string.reminder_type_groom);
            default:
                return context.getString(R.string.reminder_type_other);
        }
    }

    static final class ViewHolder {
        final TextView txtType;
        final TextView txtPetName;
        final TextView txtStatus;
        final TextView txtTitle;
        final TextView txtTime;
        final CompoundButton cbEnabled;

        ViewHolder(View itemView) {
            txtType = itemView.findViewById(R.id.txt_type);
            txtPetName = itemView.findViewById(R.id.txt_pet_name);
            txtStatus = itemView.findViewById(R.id.txt_status);
            txtTitle = itemView.findViewById(R.id.txt_title);
            txtTime = itemView.findViewById(R.id.txt_time);
            cbEnabled = itemView.findViewById(R.id.cb_enabled);
        }
    }
}
