package com.sdmu.guanlitong.data

/**
 * 「功能」页的列表展示样式。
 *
 * 只影响功能条目的排布与外观，不改变功能目录、收藏和最近使用的数据。
 */
enum class FeatureListStyle(val key: String, val label: String) {
    /** 4 列，圆形图标底 + 功能名。 */
    Grid("grid", "宫格布局"),

    /** 4 列，圆角方形图标底 + 功能名。 */
    Square("square", "方格布局"),

    /** 胶囊流式排列，默认样式。 */
    Flow("flow", "流式布局"),

    /** 全宽单列：图标、标题与副标题、右侧箭头。 */
    Single("single", "垂直单列"),

    /** 2 列卡片：图标、标题与单行副标题。 */
    Multi("multi", "多列布局"),
    ;

    companion object {
        /** 未知或缺失的值一律回到默认的流式布局。 */
        fun fromKey(key: String?): FeatureListStyle =
            entries.firstOrNull { it.key == key } ?: Flow
    }
}

/** 功能页布局偏好的存储键；与「按分类查看/全部平铺」共用一个偏好文件。 */
const val FEATURE_LIST_STYLE_PREF_KEY = "feature_list_style"
