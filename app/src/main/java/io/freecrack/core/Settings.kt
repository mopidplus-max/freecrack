package io.freecrack.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode(val title: String) {
    SYSTEM("Системная"),
    DARK("Тёмная"),
    LIGHT("Светлая"),
}

/**
 * Настройки в SharedPreferences, но с Compose-состоянием:
 * переключил тему — интерфейс перерисовался сам, без перезапуска.
 */
object Settings {

    private const val FILE = "freecrack"

    private lateinit var prefs: SharedPreferences

    var theme by mutableStateOf(ThemeMode.DARK)
        private set

    /** Качать только по Wi-Fi: на мобильном трафике очередь встаёт и ждёт. */
    var wifiOnly by mutableStateOf(false)
        private set

    /** Прятать карточки, у которых на странице нет ни одного файла. */
    var hideEmpty by mutableStateOf(true)
        private set

    var onboarded by mutableStateOf(false)
        private set

    var history by mutableStateOf<List<String>>(emptyList())
        private set

    /** url → на странице нет файлов */
    private val hidden = LinkedHashSet<String>()

    /** url, которые уже проверяли (чтобы не дёргать сайт повторно) */
    private val checked = LinkedHashSet<String>()

    /** Растёт при каждой проверке: по нему Compose понимает, что счётчик изменился. */
    private var version by mutableStateOf(0)

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

        theme = runCatching {
            ThemeMode.valueOf(prefs.getString("theme", ThemeMode.DARK.name).orEmpty())
        }.getOrDefault(ThemeMode.DARK)
        wifiOnly = prefs.getBoolean("wifiOnly", false)
        hideEmpty = prefs.getBoolean("hideEmpty", true)
        onboarded = prefs.getBoolean("onboarded", false)
        history = prefs.getString("history", "").orEmpty()
            .split('\n')
            .filter { it.isNotBlank() }
        hidden += prefs.getStringSet("hidden", emptySet()).orEmpty()
        checked += prefs.getStringSet("checked", emptySet()).orEmpty()
    }

    // ------------------------------------------------------------ переключатели

    fun applyTheme(mode: ThemeMode) {
        theme = mode
        prefs.edit().putString("theme", mode.name).apply()
    }

    fun updateWifiOnly(on: Boolean) {
        wifiOnly = on
        prefs.edit().putBoolean("wifiOnly", on).apply()
    }

    fun updateHideEmpty(on: Boolean) {
        hideEmpty = on
        prefs.edit().putBoolean("hideEmpty", on).apply()
    }

    fun completeOnboarding() {
        onboarded = true
        prefs.edit().putBoolean("onboarded", true).apply()
    }

    // ------------------------------------------------------------ история поиска

    fun addHistory(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val next = (listOf(q) + history.filterNot { it.equals(q, ignoreCase = true) }).take(8)
        history = next
        prefs.edit().putString("history", next.joinToString("\n")).apply()
    }

    fun clearHistory() {
        history = emptyList()
        prefs.edit().remove("history").apply()
    }

    // ------------------------------------------------------------ скрытые без файлов

    fun isHidden(url: String): Boolean = url in hidden

    fun isChecked(url: String): Boolean = url in checked

    fun markChecked(url: String, hasFiles: Boolean) {
        version++
        checked += url
        if (!hasFiles) hidden += url else hidden -= url
        trim()
        prefs.edit()
            .putStringSet("hidden", hidden.toSet())
            .putStringSet("checked", checked.toSet())
            .apply()
    }

    /** Сбросить кэш проверок: после сброса список снова покажет всё. */
    fun resetChecked() {
        version++
        hidden.clear()
        checked.clear()
        prefs.edit().remove("hidden").remove("checked").apply()
    }

    val hiddenCount: Int
        get() {
            // чтение состояния = подписка: после сброса счётчик обновится сам
            if (version < 0) return 0
            return hidden.size
        }

    private fun trim() {
        // не раздуваем prefs бесконечно: держим последние 3000 проверок
        while (checked.size > 3000) checked.remove(checked.first())
        while (hidden.size > 1500) hidden.remove(hidden.first())
    }
}
