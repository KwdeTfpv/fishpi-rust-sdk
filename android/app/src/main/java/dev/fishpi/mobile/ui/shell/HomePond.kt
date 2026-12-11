package dev.fishpi.mobile.ui.shell

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.DeepBlueNeonFishPiThemeTokens
import dev.fishpi.mobile.FishPiThemeColorScheme
import dev.fishpi.mobile.IslandFishPiThemeTokens
import dev.fishpi.mobile.LocalFishPiThemeTokens
import dev.fishpi.mobile.ui.kit.Kit

private fun mixRgb(base: Color, tint: Color, weight: Float) = Color(
    red = base.red + (tint.red - base.red) * weight,
    green = base.green + (tint.green - base.green) * weight,
    blue = base.blue + (tint.blue - base.blue) * weight,
    alpha = base.alpha + (tint.alpha - base.alpha) * weight,
)

@Composable
internal fun HomePond(modifier: Modifier) {
    val tokens = LocalFishPiThemeTokens.current
    val surface = Kit.colors.surface
    val image = remember(tokens, surface) {
        val night = tokens.colorScheme == FishPiThemeColorScheme.Dark
        val skinned = tokens != IslandFishPiThemeTokens && tokens != DeepBlueNeonFishPiThemeTokens
        val highlight = tokens.colors.accent
        val sky = if (skinned) mixRgb(surface, highlight, .10f) else if (night) Color(0xFF393939) else Color(0xFFF3F1CC)
        val water = if (skinned) mixRgb(surface, highlight, .54f) else if (night) Color(0xFF505050) else Color(0xFF91CBB2)
        val ripple = if (skinned) surface else if (night) Color(0xFF969696) else Color(0xFFD8EDC4)
        val hat = if (skinned) highlight else if (night) Color(0xFFAAAAAA) else Color(0xFF65A88A)
        val reed = if (skinned) tokens.colors.primary else if (night) Color(0xFF828282) else Color(0xFF689B76)
        ImageVector.Builder("HomePond", 164.dp, 118.dp, 164f, 118f).apply {
            addPath(
                pathData = addPathNodes("M18 74Q10 45 40 43Q44 11 79 15Q105 1 128 25Q155 33 148 62Q166 84 143 94H31Z"),
                fill = SolidColor(sky),
            )
            if (!night) {
                addPath(
                    pathData = addPathNodes("M120,23a10,10 0 1,0 20,0a10,10 0 1,0 -20,0Z"),
                    fill = SolidColor(Color(0xFFFFC65B)),
                )
                addPath(
                    pathData = addPathNodes("M130 6v-3m15 9 3-2m-2 17 4 1"),
                    stroke = SolidColor(Color(0xFFD79139)),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                )
            }
            if (night) {
                addPath(
                    pathData = addPathNodes("M137 14a11 11 0 1 0 6 17q-16 3-14-13z"),
                    fill = SolidColor(Color(0xFFFEE4A2)),
                )
                addPath(
                    pathData = addPathNodes("m45 21 1 3 3 1-3 1-1 3-1-3-3-1 3-1zm52-11 1 2 2 1-2 1-1 2-1-2-2-1 2-1z"),
                    fill = SolidColor(Color(0xFFFFDA98)),
                )
            }
            addPath(
                pathData = addPathNodes("M10 83q23-19 55-8t69-4q28 1 21 13-10 15-66 21-59 4-79-8-11-7 0-14Z"),
                fill = SolidColor(water),
            )
            addPath(
                pathData = addPathNodes("M22 90q8 2 16 0m51 9 14-2m29-12 13-3M40 96l8 1"),
                stroke = SolidColor(ripple),
                strokeLineWidth = 2.5f,
                strokeLineCap = StrokeCap.Round,
            )
            group(rotate = -8f, pivotX = 83f, pivotY = 70f) {
                addPath(
                    pathData = addPathNodes("M48 66q4-17 26-18 22-2 37 10 6-7 14-10 5 6-2 15 6 8 0 16-8-1-15-9-14 15-38 13-23-2-22-17z"),
                    fill = SolidColor(Color(0xFFFFA447)),
                    stroke = SolidColor(Color(0xFF563D38)),
                    strokeLineWidth = 2.2f,
                    strokeLineJoin = StrokeJoin.Round,
                )
                addPath(
                    pathData = addPathNodes("M78 66q12-2 15 3-6 8-14 5"),
                    fill = SolidColor(Color(0xFFFFCD79)),
                    stroke = SolidColor(Color(0xFF563D38)),
                    strokeLineWidth = 2.2f,
                    strokeLineJoin = StrokeJoin.Round,
                )
                addPath(
                    pathData = addPathNodes("M57 69q3 4 7 1"),
                    stroke = SolidColor(Color(0xFF563D38)),
                    strokeLineWidth = 2.2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
                addPath(
                    pathData = addPathNodes("M55,62a2,2 0 1,0 4,0a2,2 0 1,0 -4,0Z"),
                    fill = SolidColor(Color(0xFF483338)),
                )
                addPath(
                    pathData = addPathNodes("M62,68a4,2.5 0 1,0 8,0a4,2.5 0 1,0 -8,0Z"),
                    fill = SolidColor(Color(0xFFE77E68)),
                )
                addPath(
                    pathData = addPathNodes("M53 50q5-18 20-17 13 2 16 13l4 4q-20 6-44 2Z"),
                    fill = SolidColor(hat),
                    stroke = SolidColor(Color(0xFF563D38)),
                    strokeLineWidth = 2.2f,
                    strokeLineJoin = StrokeJoin.Round,
                )
                addPath(
                    pathData = addPathNodes("M55 46q16 3 32-2"),
                    stroke = SolidColor(Color(0xFF563D38)),
                    strokeLineWidth = 2.2f,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
            addPath(
                pathData = addPathNodes("M29 85Q27 67 19 62m11 24q-1-10 5-15m101 18q4-19 2-28m1 25q4-13 12-17"),
                stroke = SolidColor(reed),
                strokeLineWidth = 2.5f,
                strokeLineCap = StrokeCap.Round,
            )
            addPath(
                pathData = addPathNodes("m19 63-3-6m123 6-1-7m13 13 3-4"),
                stroke = SolidColor(reed),
                strokeLineWidth = 5f,
                strokeLineCap = StrokeCap.Round,
            )
            addPath(
                pathData = addPathNodes("M45,86a8,2 0 1,0 16,0a8,2 0 1,0 -16,0Z"),
                fill = SolidColor(ripple),
            )
        }.build()
    }
    Image(imageVector = image, contentDescription = null, modifier = modifier)
}
