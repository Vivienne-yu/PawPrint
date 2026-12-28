package com.pawprint.archive.ui.album;

import android.content.Context;
import android.graphics.Bitmap;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import com.pawprint.archive.R;
import com.pawprint.archive.data.PhotoStore;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.model.PetPhoto;

import java.util.ArrayList;
import java.util.List;

/**
 * 宠物相册网格适配器（GridView + BaseAdapter + ViewHolder + LruCache 缩略图）。
 */
public class AlbumPhotoAdapter extends BaseAdapter {

    private final LayoutInflater inflater;
    private final int thumbPx;
    private final List<PetPhoto> items = new ArrayList<>();

    public AlbumPhotoAdapter(Context context) {
        this.inflater = LayoutInflater.from(context);
        this.thumbPx = Math.round(130 * context.getResources().getDisplayMetrics().density);
    }

    public void setItems(List<PetPhoto> photos) {
        items.clear();
        if (photos != null) {
            items.addAll(photos);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public PetPhoto getItem(int position) {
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
            convertView = inflater.inflate(R.layout.item_album_photo, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        PetPhoto photo = items.get(position);
        if (photo.commentCount > 0) {
            holder.txtBadge.setText(photo.commentCount + " 留言");
            holder.txtBadge.setVisibility(View.VISIBLE);
        } else {
            holder.txtBadge.setVisibility(View.GONE);
        }

        String path = photo.localPath;
        holder.imgPhoto.setTag(path);
        if (TextUtils.isEmpty(path)) {
            holder.imgPhoto.setImageResource(R.drawable.ic_camera);
            holder.imgPhoto.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        } else {
            Bitmap cached = PhotoStore.getCachedThumbnail(path, thumbPx);
            if (cached != null) {
                holder.imgPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
                holder.imgPhoto.setImageBitmap(cached);
            } else {
                holder.imgPhoto.setImageDrawable(null);
                DbExecutor.run(() -> PhotoStore.loadThumbnail(path, thumbPx), bmp -> {
                    if (bmp != null && path.equals(holder.imgPhoto.getTag())) {
                        holder.imgPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        holder.imgPhoto.setImageBitmap(bmp);
                    }
                });
            }
        }
        return convertView;
    }

    private static final class ViewHolder {
        final ImageView imgPhoto;
        final TextView txtBadge;

        ViewHolder(View root) {
            imgPhoto = root.findViewById(R.id.img_grid_photo);
            txtBadge = root.findViewById(R.id.txt_photo_badge);
        }
    }
}
