package com.futurecoders.intellidrawsolver.data.local

import android.content.Context
import android.content.SharedPreferences

/**
 * 用于缓存“最近一次解题”对应的 3D 交互 JSON 任务 id，
 * 让用户点击主界面右下角按钮后可直接进入交互页面，而无需再上传图片。
 */
object InteractiveTaskManager {
    private const val PREFS_NAME = "intellidraw_interactive_prefs"
    private const val KEY_INTERACTIVE_TASK_ID = "interactive_task_id"
    private const val KEY_INTERACTIVE_JSON = "interactive_json"

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    var taskId: String?
        get() = if (::prefs.isInitialized) prefs.getString(KEY_INTERACTIVE_TASK_ID, null) else null
        set(value) {
            if (::prefs.isInitialized) {
                prefs.edit().putString(KEY_INTERACTIVE_TASK_ID, value).apply()
            }
        }

    var interactiveJson: String?
        get() = if (::prefs.isInitialized) prefs.getString(KEY_INTERACTIVE_JSON, null) else null
        set(value) {
            if (::prefs.isInitialized) {
                prefs.edit().putString(KEY_INTERACTIVE_JSON, value).apply()
            }
        }

    fun clearTaskId() {
        if (::prefs.isInitialized) {
            prefs.edit()
                .remove(KEY_INTERACTIVE_TASK_ID)
                .apply()
        }
    }

    fun clearInteractiveJson() {
        if (::prefs.isInitialized) {
            prefs.edit()
                .remove(KEY_INTERACTIVE_JSON)
                .apply()
        }
    }

    fun clearAll() {
        if (::prefs.isInitialized) {
            prefs.edit()
                .remove(KEY_INTERACTIVE_TASK_ID)
                .remove(KEY_INTERACTIVE_JSON)
                .apply()
        }
    }
}

