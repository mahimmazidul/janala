// Four extra Material-style icons as compact vectors so we don't ship the 15 MB
// material-icons-extended library just for Download, Mic, Live TV and PiP.
package net.janala.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object AppIcons {
    val Download: ImageVector = ImageVector.Builder("Download", 24.dp, 24.dp, 24f, 24f).path(
        fill = SolidColor(Color.White),
    ) {
        moveTo(11f, 3f); lineTo(13f, 3f); lineTo(13f, 12.17f)
        lineTo(15.59f, 9.59f); lineTo(17f, 11f); lineTo(12f, 16f)
        lineTo(7f, 11f); lineTo(8.41f, 9.59f); lineTo(11f, 12.17f)
        close(); moveTo(5f, 19f); lineTo(19f, 19f); lineTo(19f, 21f); lineTo(5f, 21f); close()
    }.build()

    val Mic: ImageVector = ImageVector.Builder("Mic", 24.dp, 24.dp, 24f, 24f).path(
        fill = SolidColor(Color.White),
    ) {
        moveTo(12f, 14f); curveTo(13.66f, 14f, 15f, 12.66f, 15f, 11f)
        lineTo(15f, 5f); curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f)
        curveTo(10.34f, 2f, 9f, 3.34f, 9f, 5f); lineTo(9f, 11f)
        curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f); close()
        moveTo(11f, 18.92f); curveTo(7.06f, 18.43f, 4f, 15.24f, 4f, 11f)
        lineTo(6f, 11f); curveTo(6f, 14.31f, 8.61f, 16.92f, 12f, 16.92f)
        curveTo(15.39f, 16.92f, 18f, 14.31f, 18f, 11f); lineTo(20f, 11f)
        curveTo(20f, 15.24f, 16.94f, 18.43f, 13f, 18.92f); lineTo(13f, 22f); lineTo(11f, 22f); close()
    }.build()

    val LiveTv: ImageVector = ImageVector.Builder("LiveTv", 24.dp, 24.dp, 24f, 24f).path(
        fill = SolidColor(Color.White),
    ) {
        moveTo(21f, 3f); lineTo(3f, 3f); curveTo(1.9f, 3f, 1f, 3.9f, 1f, 5f)
        lineTo(1f, 18f); curveTo(1f, 19.1f, 1.9f, 20f, 3f, 20f)
        lineTo(8f, 20f); lineTo(8f, 22f); lineTo(16f, 22f); lineTo(16f, 20f)
        lineTo(21f, 20f); curveTo(22.1f, 20f, 23f, 19.1f, 23f, 18f)
        lineTo(23f, 5f); curveTo(23f, 3.9f, 22.1f, 3f, 21f, 3f); close()
        moveTo(21f, 18f); lineTo(3f, 18f); lineTo(3f, 5f); lineTo(21f, 5f); close()
        moveTo(10f, 8f); lineTo(16f, 11.5f); lineTo(10f, 15f); close()
    }.build()

    val PictureInPicture: ImageVector = ImageVector.Builder("PictureInPicture", 24.dp, 24.dp, 24f, 24f).path(
        fill = SolidColor(Color.White),
    ) {
        moveTo(19f, 7f); lineTo(11f, 7f); lineTo(11f, 14f); lineTo(19f, 14f); close()
        moveTo(21f, 3f); lineTo(3f, 3f); curveTo(1.9f, 3f, 1f, 3.9f, 1f, 5f)
        lineTo(1f, 19f); curveTo(1f, 20.1f, 1.9f, 21f, 3f, 21f); lineTo(21f, 21f)
        curveTo(22.1f, 21f, 23f, 20.1f, 23f, 19f); lineTo(23f, 5f)
        curveTo(23f, 3.9f, 22.1f, 3f, 21f, 3f); close()
        moveTo(21f, 19f); lineTo(3f, 19f); lineTo(3f, 5f); lineTo(21f, 5f); close()
    }.build()
}
