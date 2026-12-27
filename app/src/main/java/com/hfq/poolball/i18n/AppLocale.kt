package com.hfq.poolball.i18n

import android.content.Context
import android.content.res.Configuration
import com.hfq.poolball.data.AppLocaleTags
import com.hfq.poolball.data.PoolStore
import java.util.Locale

/**
 * 语言切换：默认跟随系统；高级设置可选 English / 简体中文。
 * 在 Activity.attachBaseContext 里读取偏好并包装 Context，重建 Activity 后立即生效。
 */
object AppLocale {
    fun wrap(base: Context): Context {
        val tag = base.getSharedPreferences(PoolStore.PREFS, Context.MODE_PRIVATE)
            .getString(PoolStore.KEY_LANGUAGE, AppLocaleTags.SYSTEM) ?: AppLocaleTags.SYSTEM
        if (tag != AppLocaleTags.EN && tag != AppLocaleTags.ZH) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
