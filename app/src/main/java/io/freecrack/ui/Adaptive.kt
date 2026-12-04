package io.freecrack.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Ширина окна в dp. Считаем по конфигурации, а не по размеру в пикселях:
 * так работает и поворот, и разделённый экран, и развёрнутое окно на планшете.
 */
enum class ScreenWidth { COMPACT, MEDIUM, EXPANDED }

@Composable
fun screenWidth(): ScreenWidth {
    val w = LocalConfiguration.current.screenWidthDp
    return when {
        w >= 840 -> ScreenWidth.EXPANDED
        w >= 600 -> ScreenWidth.MEDIUM
        else -> ScreenWidth.COMPACT
    }
}

/** Рельса слева вместо нижней панели — только там, где она не съедает каталог. */
@Composable
fun useNavigationRail(): Boolean = screenWidth() == ScreenWidth.EXPANDED

/** Сколько колонок каталога влезает без сплющивания карточек. */
@Composable
fun catalogColumns(): Int {
    val w = LocalConfiguration.current.screenWidthDp
    return when {
        w >= 1400 -> 4
        w >= 1000 -> 3
        w >= 600 -> 2
        else -> 1
    }
}

/**
 * Контент не растягивается на всю ширину планшета: колонка держится по центру.
 * На телефоне ограничение больше экрана и ничего не меняет.
 */
@Composable
fun CenteredContent(maxWidth: Dp = 760.dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxSize()) {
            content()
        }
    }
}
