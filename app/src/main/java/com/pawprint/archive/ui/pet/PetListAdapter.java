package com.pawprint.archive.ui.pet;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.pawprint.archive.R;
import com.pawprint.archive.data.PhotoStore;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.model.Pet;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 首页宠物列表适配器（对应教材 2.4 ListView + BaseAdapter + ViewHolder 复用）。
 */
public class PetListAdapter extends BaseAdapter {

    private final Context context;
    private final LayoutInflater inflater;
    private final List<Pet> items = new ArrayList<>();
    private final int defaultAvatarPaddingPx;
    private final int avatarThumbPx;
    private int lastAnimatedPosition = -1;

    public PetListAdapter(Context context) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        float density = context.getResources().getDisplayMetrics().density;
        this.defaultAvatarPaddingPx = Math.round(14 * density);
        this.avatarThumbPx = Math.round(64 * density);
    }

    public void setItems(List<Pet> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        lastAnimatedPosition = -1;
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Pet getItem(int position) {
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
            convertView = inflater.inflate(R.layout.item_pet, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        Pet pet = items.get(position);
        holder.txtName.setText(pet.name);
        String badgeText = pet.isShared
                ? pet.species + " · 共享" + Math.max(1, pet.memberCount) + "人"
                : pet.species;
        holder.txtSpeciesBadge.setText(badgeText);

        String breed = TextUtils.isEmpty(pet.breed)
                ? context.getString(R.string.pet_detail_breed_unset)
                : pet.breed;
        holder.txtSubtitle.setText(breed + " · " + formatGender(context, pet.gender));

        String birthdayText = TextUtils.isEmpty(pet.birthday)
                ? context.getString(R.string.pet_detail_birthday_unset)
                : context.getString(R.string.pet_detail_birthday_format, pet.birthday);
        String weightText = pet.weightKg == null
                ? context.getString(R.string.pet_detail_weight_unset)
                : String.format(Locale.CHINA, context.getString(R.string.pet_detail_weight_format), pet.weightKg);
        holder.txtMeta.setText(birthdayText + " · " + weightText);

        bindAvatar(holder.imgAvatar, pet.avatarPath);

        // 首屏列表轻量入场属性动画（对应 TP31），缩短时长减少低端/软渲染掉帧
        if (position > lastAnimatedPosition) {
            lastAnimatedPosition = position;
            convertView.setAlpha(0f);
            convertView.setTranslationY(14f);
            convertView.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(180L)
                    .setStartDelay(Math.min(position * 25L, 100L))
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }
        return convertView;
    }

    private void bindAvatar(ImageView imageView, String avatarPath) {
        imageView.setTag(avatarPath);
        if (TextUtils.isEmpty(avatarPath)) {
            showDefaultAvatar(imageView);
            return;
        }
        // 优先同步命中内存 LruCache，避免 ListView 滑动或切页时闪占位图 + 额外重绘
        Bitmap cached = PhotoStore.getCachedThumbnail(avatarPath, avatarThumbPx);
        if (cached != null) {
            showPhotoAvatar(imageView, cached);
            return;
        }
        showDefaultAvatar(imageView);
        DbExecutor.run(() -> PhotoStore.loadThumbnail(avatarPath, avatarThumbPx), bitmap -> {
            Object currentTag = imageView.getTag();
            if (bitmap != null && avatarPath.equals(currentTag)) {
                showPhotoAvatar(imageView, bitmap);
            }
        });
    }

    private void showDefaultAvatar(ImageView imageView) {
        imageView.setPadding(
                defaultAvatarPaddingPx,
                defaultAvatarPaddingPx,
                defaultAvatarPaddingPx,
                defaultAvatarPaddingPx
        );
        imageView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        imageView.setImageResource(R.drawable.ic_paw);
        ImageViewCompat.setImageTintList(
                imageView,
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.icon_cream))
        );
    }

    private void showPhotoAvatar(ImageView imageView, Bitmap bitmap) {
        imageView.setPadding(0, 0, 0, 0);
        imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ImageViewCompat.setImageTintList(imageView, null);
        imageView.setImageBitmap(bitmap);
    }

    public static String formatGender(Context context, int gender) {
        if (gender == Pet.GENDER_MALE) {
            return context.getString(R.string.pet_gender_male);
        }
        if (gender == Pet.GENDER_FEMALE) {
            return context.getString(R.string.pet_gender_female);
        }
        return context.getString(R.string.pet_gender_unknown);
    }

    static final class ViewHolder {
        final ImageView imgAvatar;
        final TextView txtName;
        final TextView txtSpeciesBadge;
        final TextView txtSubtitle;
        final TextView txtMeta;

        ViewHolder(View itemView) {
            imgAvatar = itemView.findViewById(R.id.img_avatar);
            txtName = itemView.findViewById(R.id.txt_name);
            txtSpeciesBadge = itemView.findViewById(R.id.txt_species_badge);
            txtSubtitle = itemView.findViewById(R.id.txt_subtitle);
            txtMeta = itemView.findViewById(R.id.txt_meta);
        }
    }
}
