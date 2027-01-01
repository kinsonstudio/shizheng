package studio.kinson.framepick.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp

/** Original, adaptive colour washes behind the large title. */
@Composable fun AppCanvas() {
    if (Solid.current) return
    val dark = Night.current
    val background = base
    Box(Modifier.fillMaxWidth().height(306.dp).drawWithCache {
        val w = size.width
        val h = size.height
        val wash = Brush.radialGradient(
            listOf(Color(if (dark) 0xFF132E50 else 0xFFBCE8FF), background),
            Offset(w * .72f, -h * .08f), h * 1.2f
        )
        val iris = Brush.radialGradient(
            listOf(Color(if (dark) 0x993E3376 else 0x889491FF), Color.Transparent),
            Offset(w, h * .41f), h * .86f
        )
        val arc = Path().apply {
            moveTo(0f, h * .65f)
            cubicTo(w * .45f, h * .27f, w * .64f, h * .55f, w * 1.02f, -h * .12f)
            lineTo(w * 1.02f, h)
            lineTo(0f, h)
            close()
        }
        val light = Brush.verticalGradient(listOf(
            Color.White.copy(if (dark) .07f else .49f), Color.Transparent))
        val fade = Brush.verticalGradient(listOf(background.copy(0f), background), startY = h * .28f)
        onDrawBehind {
            drawRect(wash)
            drawRect(iris)
            drawPath(arc, light)
            drawRect(fade)
        }
    })
}
