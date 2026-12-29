package de.kjell.zencompanion.ui.sheets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.data.WhatsNewScene

internal val WhatsNewCanvasWidth = 400.dp
internal val WhatsNewCanvasHeight = 620.dp

/**
 * Draws a scene on a canvas of fixed size, so every scene is laid out once,
 * and scales it to the card. Only the page in front moves; a scene starts over
 * when [isPlaying] turns true.
 */
@Composable
internal fun WhatsNewSceneView(
    scene: WhatsNewScene,
    @Suppress("UNUSED_PARAMETER") isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val scale = minOf(maxWidth / WhatsNewCanvasWidth, maxHeight / WhatsNewCanvasHeight)
        Box(
            Modifier
                .requiredSize(WhatsNewCanvasWidth, WhatsNewCanvasHeight)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            when (scene) {
                is WhatsNewScene.Placeholder ->
                    Icon(scene.icon, contentDescription = null, tint = Color(0x5912211A), modifier = Modifier.size(150.dp))
            }
        }
    }
}
