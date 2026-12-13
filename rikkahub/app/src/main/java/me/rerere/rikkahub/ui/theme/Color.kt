package me.rerere.rikkahub.ui.theme

import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingToolbarColors
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

data class ExtendColors(
    val red1: Color,
    val red2: Color,
    val red3: Color,
    val red4: Color,
    val red5: Color,
    val red6: Color,
    val red7: Color,
    val red8: Color,
    val red9: Color,
    val red10: Color,
    val orange1: Color,
    val orange2: Color,
    val orange3: Color,
    val orange4: Color,
    val orange5: Color,
    val orange6: Color,
    val orange7: Color,
    val orange8: Color,
    val orange9: Color,
    val orange10: Color,
    val green1: Color,
    val green2: Color,
    val green3: Color,
    val green4: Color,
    val green5: Color,
    val green6: Color,
    val green7: Color,
    val green8: Color,
    val green9: Color,
    val green10: Color,
    val blue1: Color,
    val blue2: Color,
    val blue3: Color,
    val blue4: Color,
    val blue5: Color,
    val blue6: Color,
    val blue7: Color,
    val blue8: Color,
    val blue9: Color,
    val blue10: Color,
    val gray1: Color,
    val gray2: Color,
    val gray3: Color,
    val gray4: Color,
    val gray5: Color,
    val gray6: Color,
    val gray7: Color,
    val gray8: Color,
    val gray9: Color,
    val gray10: Color,
)

fun lightExtendColors(): ExtendColors = ExtendColors(
    red1 = Color(255, 236, 232),
    red2 = Color(253, 205, 197),
    red3 = Color(251, 172, 163),
    red4 = Color(249, 137, 129),
    red5 = Color(247, 101, 96),
    red6 = Color(245, 63, 63),
    red7 = Color(203, 39, 45),
    red8 = Color(161, 21, 30),
    red9 = Color(119, 8, 19),
    red10 = Color(77, 0, 10),
    orange1 = Color(250, 242, 230),
    orange2 = Color(244, 222, 193),
    orange3 = Color(235, 199, 157),
    orange4 = Color(224, 174, 123),
    orange5 = Color(207, 148, 91),
    orange6 = Color(187, 121, 64),
    orange7 = Color(153, 94, 48),
    orange8 = Color(120, 70, 35),
    orange9 = Color(88, 48, 24),
    orange10 = Color(58, 29, 14),
    green1 = Color(239, 246, 235),
    green2 = Color(215, 231, 208),
    green3 = Color(188, 215, 181),
    green4 = Color(157, 195, 151),
    green5 = Color(125, 174, 122),
    green6 = Color(94, 151, 96),
    green7 = Color(72, 124, 77),
    green8 = Color(54, 99, 61),
    green9 = Color(38, 75, 45),
    green10 = Color(25, 53, 31),
    blue1 = Color(232, 247, 255),
    blue2 = Color(195, 231, 254),
    blue3 = Color(159, 212, 253),
    blue4 = Color(123, 192, 252),
    blue5 = Color(87, 169, 251),
    blue6 = Color(52, 145, 250),
    blue7 = Color(32, 108, 207),
    blue8 = Color(17, 75, 163),
    blue9 = Color(6, 48, 120),
    blue10 = Color(0, 26, 77),
    gray1 = Color(247, 248, 250),
    gray2 = Color(242, 243, 245),
    gray3 = Color(229, 230, 235),
    gray4 = Color(201, 205, 212),
    gray5 = Color(169, 174, 184),
    gray6 = Color(134, 144, 156),
    gray7 = Color(107, 119, 133),
    gray8 = Color(78, 89, 105),
    gray9 = Color(39, 46, 59),
    gray10 = Color(29, 33, 41),
)

fun darkExtendColors(): ExtendColors = ExtendColors(
    red1 = Color(77, 0, 10),
    red2 = Color(119, 6, 17),
    red3 = Color(161, 22, 31),
    red4 = Color(203, 46, 52),
    red5 = Color(245, 78, 78),
    red6 = Color(247, 105, 101),
    red7 = Color(249, 141, 134),
    red8 = Color(251, 176, 167),
    red9 = Color(253, 209, 202),
    red10 = Color(255, 240, 236),
    orange1 = Color(58, 29, 14),
    orange2 = Color(88, 48, 24),
    orange3 = Color(120, 70, 35),
    orange4 = Color(153, 94, 48),
    orange5 = Color(187, 121, 64),
    orange6 = Color(207, 148, 91),
    orange7 = Color(224, 174, 123),
    orange8 = Color(235, 199, 157),
    orange9 = Color(244, 222, 193),
    orange10 = Color(250, 242, 230),
    green1 = Color(25, 53, 31),
    green2 = Color(38, 75, 45),
    green3 = Color(54, 99, 61),
    green4 = Color(72, 124, 77),
    green5 = Color(94, 151, 96),
    green6 = Color(125, 174, 122),
    green7 = Color(157, 195, 151),
    green8 = Color(188, 215, 181),
    green9 = Color(215, 231, 208),
    green10 = Color(239, 246, 235),
    blue1 = Color(0, 26, 77),
    blue2 = Color(5, 47, 120),
    blue3 = Color(19, 76, 163),
    blue4 = Color(41, 113, 207),
    blue5 = Color(70, 154, 250),
    blue6 = Color(90, 170, 251),
    blue7 = Color(125, 193, 252),
    blue8 = Color(161, 213, 253),
    blue9 = Color(198, 232, 254),
    blue10 = Color(234, 248, 255),
    gray1 = Color(23, 23, 26),
    gray2 = Color(46, 46, 48),
    gray3 = Color(72, 72, 73),
    gray4 = Color(95, 95, 96),
    gray5 = Color(120, 120, 122),
    gray6 = Color(146, 146, 147),
    gray7 = Color(171, 171, 172),
    gray8 = Color(197, 197, 197),
    gray9 = Color(223, 223, 223),
    gray10 = Color(246, 246, 246),
)

object CustomColors {
    var black = false

    val topBarColors: TopAppBarColors
        @Composable get() {
            return TopAppBarDefaults.topAppBarColors(
                containerColor = colorScheme.background,
                scrolledContainerColor = colorScheme.surfaceContainerLow,
            )
        }

    val cardColors: CardColors
        @Composable get() = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainer)

    val cardColorsOnSurfaceContainer: CardColors
        @Composable get() = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainerLowest)

    val listItemColors: ListItemColors
        @Composable get() = ListItemDefaults.colors(containerColor = colorScheme.surfaceContainerLowest)

    // 浅色模式下页面背景和悬浮工具栏默认的底色相同，用强调色的版本才分得开
    val floatingToolbarColors: FloatingToolbarColors
        @Composable get() = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
}
