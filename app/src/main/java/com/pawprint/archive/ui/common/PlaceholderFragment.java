package com.pawprint.archive.ui.common;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;

import com.pawprint.archive.R;
import com.pawprint.archive.databinding.FragmentPlaceholderBinding;

/**
 * 四个页签在 M0 阶段共用的空状态页。
 *
 * 边界：只管「显示一段标题 + 说明 + 一个可点按钮」，不含任何业务逻辑。
 * 后续每个页签落地时，各自替换成真实布局，本类随之下线。
 */
public abstract class PlaceholderFragment extends Fragment {

    @StringRes
    protected abstract int titleRes();

    @StringRes
    protected abstract int descRes();

    protected abstract int iconRes();

    /** 返回 0 表示不显示按钮。 */
    @StringRes
    protected int actionRes() {
        return 0;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        FragmentPlaceholderBinding binding =
                FragmentPlaceholderBinding.inflate(inflater, container, false);

        binding.placeholderImage.setImageResource(iconRes());
        binding.placeholderTitle.setText(titleRes());

        int desc = descRes();
        if (desc != 0) {
            binding.placeholderDesc.setText(desc);
            binding.placeholderDesc.setVisibility(View.VISIBLE);
        } else {
            binding.placeholderDesc.setVisibility(View.GONE);
        }

        int action = actionRes();
        if (action != 0) {
            binding.placeholderAction.setText(action);
            binding.placeholderAction.setVisibility(View.VISIBLE);
            binding.placeholderAction.setOnClickListener(this::onActionClick);
        } else {
            binding.placeholderAction.setVisibility(View.GONE);
        }

        return binding.getRoot();
    }

    /**
     * 按钮点击的默认行为：提示"开发中"。
     * 子类需要真实跳转时覆盖本方法，不要把逻辑塞进布局里。
     */
    protected void onActionClick(View view) {
        Toast.makeText(requireContext(), R.string.tip_coming_soon, Toast.LENGTH_SHORT).show();
    }
}
