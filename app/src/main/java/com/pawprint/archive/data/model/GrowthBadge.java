package com.pawprint.archive.data.model;

import java.util.Arrays;
import java.util.List;

/**
 * 成长徽章定义：按账号累计成长记录次数触发（1 / 3 / 7 / 30 次）。
 */
public class GrowthBadge {

    public static final String KEY_FIRST = "badge_1";
    public static final String KEY_THREE = "badge_3";
    public static final String KEY_SEVEN = "badge_7";
    public static final String KEY_MONTH = "badge_30";

    public static final int STYLE_PAW = 1;
    public static final int STYLE_SPROUT = 2;
    public static final int STYLE_STAR = 3;
    public static final int STYLE_CROWN = 4;

    public final String key;
    public final String name;
    public final String milestoneLabel;
    public final String description;
    public final int targetCount;
    public final int style;
    public final int primaryColor;
    public final int softBgColor;

    public GrowthBadge(String key,
                       String name,
                       String milestoneLabel,
                       String description,
                       int targetCount,
                       int style,
                       int primaryColor,
                       int softBgColor) {
        this.key = key;
        this.name = name;
        this.milestoneLabel = milestoneLabel;
        this.description = description;
        this.targetCount = targetCount;
        this.style = style;
        this.primaryColor = primaryColor;
        this.softBgColor = softBgColor;
    }

    public static List<GrowthBadge> allBadges() {
        return Arrays.asList(
                new GrowthBadge(
                        KEY_FIRST,
                        "初印记",
                        "第 1 次成长记录",
                        "记下第一笔成长瞬间，属于你们的故事从今天开始。",
                        1,
                        STYLE_PAW,
                        0xFFC98756,
                        0xFFFBEFE4
                ),
                new GrowthBadge(
                        KEY_THREE,
                        "萌芽陪伴",
                        "累计 3 次成长记录",
                        "已完成 3 次细心记录，温柔照料的习惯正在发芽。",
                        3,
                        STYLE_SPROUT,
                        0xFF6B9C78,
                        0xFFEAF4EC
                ),
                new GrowthBadge(
                        KEY_SEVEN,
                        "暖心守护",
                        "累计 7 次成长记录",
                        "累计 7 次细心守护，每一次称重与叮嘱它都能感受到。",
                        7,
                        STYLE_STAR,
                        0xFFC2822E,
                        0xFFFDF2DF
                ),
                new GrowthBadge(
                        KEY_MONTH,
                        "满月同行",
                        "满 30 次 · 一月陪伴",
                        "累计 30 次陪伴打卡，时光把它的每一次长大都珍藏了下来。",
                        30,
                        STYLE_CROWN,
                        0xFF9C6622,
                        0xFFFFF4D1
                )
        );
    }
}
