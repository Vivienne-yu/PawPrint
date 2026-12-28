package com.pawprint.archive.ui.pet;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.pawprint.archive.R;
import com.pawprint.archive.data.model.PetRecord;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 成长记录时间线适配器（对应教材 2.4 ListView + BaseAdapter + ViewHolder 复用）。
 */
public class RecordListAdapter extends BaseAdapter {

    private final Context context;
    private final LayoutInflater inflater;
    private final boolean showPetName;
    private final List<PetRecord> items = new ArrayList<>();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);

    public RecordListAdapter(Context context, boolean showPetName) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.showPetName = showPetName;
    }

    public void setItems(List<PetRecord> newItems) {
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
    public PetRecord getItem(int position) {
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
            convertView = inflater.inflate(R.layout.item_record, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        PetRecord record = items.get(position);
        holder.txtType.setText(formatType(context, record.type));
        String dateStr = dateFormat.format(new Date(record.happenAt));
        if (!TextUtils.isEmpty(record.authorName)) {
            holder.txtDate.setText(record.authorName + " · " + dateStr);
        } else {
            holder.txtDate.setText(dateStr);
        }
        holder.txtTitle.setText(record.title);

        // 左侧真实时间轴连线：首条隐去上半段，末条隐去下半段，并按类型着色圆点
        holder.lineTop.setVisibility(position == 0 ? View.INVISIBLE : View.VISIBLE);
        holder.lineBottom.setVisibility(position == items.size() - 1 ? View.INVISIBLE : View.VISIBLE);
        ViewCompat.setBackgroundTintList(
                holder.dotTimeline,
                ColorStateList.valueOf(ContextCompat.getColor(context, dotColorRes(record.type)))
        );

        if (showPetName && !TextUtils.isEmpty(record.petName)) {
            holder.txtPetName.setText(record.petName);
            holder.txtPetName.setVisibility(View.VISIBLE);
        } else {
            holder.txtPetName.setVisibility(View.GONE);
        }

        if (record.value != null) {
            int fmtRes = (record.type == PetRecord.TYPE_WEIGHT)
                    ? R.string.record_value_weight_format
                    : R.string.record_value_plain_format;
            holder.txtValue.setText(String.format(Locale.CHINA, context.getString(fmtRes), record.value));
            holder.txtValue.setVisibility(View.VISIBLE);
        } else {
            holder.txtValue.setVisibility(View.GONE);
        }

        if (!TextUtils.isEmpty(record.note)) {
            holder.txtNote.setText(record.note);
            holder.txtNote.setVisibility(View.VISIBLE);
        } else {
            holder.txtNote.setVisibility(View.GONE);
        }

        return convertView;
    }

    public static String formatType(Context context, int type) {
        switch (type) {
            case PetRecord.TYPE_VACCINE:
                return context.getString(R.string.record_type_vaccine);
            case PetRecord.TYPE_DEWORM:
                return context.getString(R.string.record_type_deworm);
            case PetRecord.TYPE_WEIGHT:
                return context.getString(R.string.record_type_weight);
            case PetRecord.TYPE_VET:
                return context.getString(R.string.record_type_vet);
            default:
                return context.getString(R.string.record_type_note);
        }
    }

    private static int dotColorRes(int type) {
        switch (type) {
            case PetRecord.TYPE_VACCINE:
                return R.color.sky;
            case PetRecord.TYPE_DEWORM:
                return R.color.mint;
            case PetRecord.TYPE_WEIGHT:
                return R.color.primary_deep;
            case PetRecord.TYPE_VET:
                return R.color.error;
            default:
                return R.color.icon_cream;
        }
    }

    static final class ViewHolder {
        final View lineTop;
        final View dotTimeline;
        final View lineBottom;
        final TextView txtType;
        final TextView txtPetName;
        final TextView txtDate;
        final TextView txtTitle;
        final TextView txtValue;
        final TextView txtNote;

        ViewHolder(View itemView) {
            lineTop = itemView.findViewById(R.id.line_timeline_top);
            dotTimeline = itemView.findViewById(R.id.dot_timeline);
            lineBottom = itemView.findViewById(R.id.line_timeline_bottom);
            txtType = itemView.findViewById(R.id.txt_type);
            txtPetName = itemView.findViewById(R.id.txt_pet_name);
            txtDate = itemView.findViewById(R.id.txt_date);
            txtTitle = itemView.findViewById(R.id.txt_title);
            txtValue = itemView.findViewById(R.id.txt_value);
            txtNote = itemView.findViewById(R.id.txt_note);
        }
    }
}
