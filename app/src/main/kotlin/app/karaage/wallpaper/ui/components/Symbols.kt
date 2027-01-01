package app.karaage.wallpaper.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.icons.GlasmioIconResolver
import io.github.neoruaa.glasmio.icons.MaterialGlasmioIconResolver

object Symbols : GlasmioIconResolver {
    private val drawn = mapOf(
        "square.grid.2x2" to icon(
            fill = "M5.5 3h3A2.5 2.5 0 0 1 11 5.5v3A2.5 2.5 0 0 1 8.500 11h-3A2.5 2.5 0 0 1 3 8.500v-3A2.5 2.5 0 0 1 5.500 3z" +
                "M15.5 3h3A2.5 2.5 0 0 1 21 5.500v3A2.5 2.5 0 0 1 18.500 11h-3A2.5 2.5 0 0 1 13 8.500v-3A2.5 2.5 0 0 1 15.500 3z" +
                "M5.5 13h3A2.5 2.5 0 0 1 11 15.500v3A2.5 2.5 0 0 1 8.500 21h-3A2.5 2.5 0 0 1 3 18.500v-3A2.5 2.5 0 0 1 5.500 13z" +
                "M15.5 13h3A2.5 2.5 0 0 1 21 15.500v3A2.5 2.5 0 0 1 18.500 21h-3A2.5 2.5 0 0 1 13 18.500v-3A2.5 2.5 0 0 1 15.500 13z",
        ),
        "rectangle.stack" to icon(
            fill = "M5.500 9h13A2.5 2.5 0 0 1 21 11.500v7A2.5 2.5 0 0 1 18.500 21h-13A2.5 2.5 0 0 1 3 18.500v-7A2.5 2.5 0 0 1 5.500 9z",
            line = "M5 6.200h14M7 3.500h10",
        ),
        "square.and.arrow.down" to icon(
            line = "M8.500 9.500H7A2 2 0 0 0 5 11.500v7A2 2 0 0 0 7 20.500h10a2 2 0 0 0 2-2v-7a2 2 0 0 0-2-2h-1.500" +
                "M12 3.500v11.500M8.800 12L12 15.200 15.200 12",
        ),
        "arrow.up.arrow.down" to icon(line = "M8 19V5M4.500 8.500L8 5l3.500 3.500M16 5v14M12.500 15.500L16 19l3.500-3.500"),
        "arrow.up" to icon(line = "M12 20V4.500M5.800 10.700L12 4.500l6.200 6.200"),
        "arrow.down" to icon(line = "M12 4v15.500M5.800 13.300L12 19.500l6.200-6.200"),
        "shuffle" to icon(
            line = "M3 7h3c5 0 7 10 12 10h3M3 17h3c1.800 0 3.200-1.300 4.400-3M13.600 10C14.800 8.300 16.200 7 18 7h3" +
                "M18.500 4.500L21 7l-2.500 2.500M18.500 14.500L21 17l-2.500 2.500",
        ),
        "trash" to icon(
            line = "M4 6.500h16M9 6.500V5a1.500 1.500 0 0 1 1.500-1.500h3A1.500 1.500 0 0 1 15 5v1.500" +
                "M6 6.500l.9 12.200A2 2 0 0 0 8.900 20.500h6.200a2 2 0 0 0 2-1.800L18 6.500M10 10.500v6M14 10.500v6",
        ),
        "photo" to icon(
            line = "M5 4.500h14a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-11a2 2 0 0 1 2-2z" +
                "M3.500 17l5-5 4 4 3-3 5 5M15.500 9h.01",
        ),
        "circle" to icon(line = CIRCLE),
        "checkmark.circle.fill" to icon(line = CIRCLE + "M7.800 12.400l2.900 2.900 5.600-6.200"),
        "magnifyingglass" to icon(line = "M10.500 4a6.500 6.500 0 1 1 0 13a6.500 6.500 0 0 1 0-13zM15.300 15.300L20 20"),
        "chevron.right" to icon(line = "M9.300 5.500l6.500 6.500-6.500 6.500"),
        "chevron.forward" to icon(line = "M9.300 5.500l6.500 6.500-6.500 6.500"),
        "xmark" to icon(line = "M5.500 5.500l13 13M18.500 5.500l-13 13"),
        "checkmark" to icon(line = "M5 12.800l4.800 4.900L19 6.500"),
        "arrow.down.circle.fill" to icon(line = CIRCLE + "M12 7.500v8.500M8.500 12.800l3.500 3.400 3.500-3.400"),
        "lock.open" to icon(
            line = "M7 11h10a2 2 0 0 1 2 2v5.500a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V13a2 2 0 0 1 2-2zM8 11V7.500a4 4 0 0 1 7.700-1.500",
        ),
        "lock" to icon(
            line = "M7 11h10a2 2 0 0 1 2 2v5.500a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V13a2 2 0 0 1 2-2zM8 11V7.500a4 4 0 0 1 8 0V11",
        ),
        "moon" to icon(line = "M20 14.500A8.500 8.500 0 0 1 9.500 4 8.500 8.500 0 1 0 20 14.500z"),
    )

    override fun resolve(systemName: String): ImageVector =
        drawn[systemName] ?: MaterialGlasmioIconResolver.resolve(systemName)

    private const val CIRCLE = "M12 3a9 9 0 1 1 0 18a9 9 0 0 1 0-18z"

    private fun icon(fill: String? = null, line: String? = null): ImageVector {
        val ink = SolidColor(Color.Black)
        return ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .apply {
                fill?.let { addPath(addPathNodes(it), fill = ink) }
                line?.let {
                    addPath(
                        addPathNodes(it),
                        stroke = ink,
                        strokeLineWidth = 1.9f,
                        strokeLineCap = StrokeCap.Round,
                        strokeLineJoin = StrokeJoin.Round,
                    )
                }
            }.build()
    }
}
