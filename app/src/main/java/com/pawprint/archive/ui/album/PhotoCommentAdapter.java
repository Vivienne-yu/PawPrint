package com.pawprint.archive.ui.album;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.pawprint.archive.R;
import com.pawprint.archive.data.model.PhotoComment;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 照片留言列表适配器。
 */
public class PhotoCommentAdapter extends BaseAdapter {

    private final LayoutInflater inflater;
    private final SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
    private final List<PhotoComment> items = new ArrayList<>();

    public PhotoCommentAdapter(Context context) {
        this.inflater = LayoutInflater.from(context);
    }

    public void setItems(List<PhotoComment> comments) {
        items.clear();
        if (comments != null) {
            items.addAll(comments);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public PhotoComment getItem(int position) {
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
            convertView = inflater.inflate(R.layout.item_photo_comment, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }
        PhotoComment item = items.get(position);
        String author = TextUtils.isEmpty(item.authorName) ? "铲屎官" : item.authorName;
        holder.txtAvatar.setText(author.substring(0, 1));
        holder.txtAuthor.setText(author);
        holder.txtTime.setText(fmt.format(new Date(item.createdAt)));
        holder.txtBody.setText(item.content);
        return convertView;
    }

    private static final class ViewHolder {
        final TextView txtAvatar;
        final TextView txtAuthor;
        final TextView txtTime;
        final TextView txtBody;

        ViewHolder(View root) {
            txtAvatar = root.findViewById(R.id.txt_comment_avatar);
            txtAuthor = root.findViewById(R.id.txt_comment_author);
            txtTime = root.findViewById(R.id.txt_comment_time);
            txtBody = root.findViewById(R.id.txt_comment_body);
        }
    }
}
