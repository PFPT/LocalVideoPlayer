package com.pfpt.localvideoplayer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pfpt.localvideoplayer.R
import com.pfpt.localvideoplayer.data.ThemePreferencesStore
import com.pfpt.localvideoplayer.ui.theme.IconStyle
import com.pfpt.localvideoplayer.ui.theme.LocalAppIcons
import com.pfpt.localvideoplayer.ui.theme.LocalVideoPlayerTheme
import com.pfpt.localvideoplayer.ui.theme.LumenOnVideo
import com.pfpt.localvideoplayer.ui.theme.ThemeState

@Composable
fun FloatingTransportControls(
    playing: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    FloatingControlTheme {
        val icons = LocalAppIcons.current
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingGlassButton(
                icon = icons.skipPrevious,
                contentDescription = stringResource(R.string.previous),
                size = 34.dp,
                iconSize = 18.dp,
                enabled = hasPrevious,
                onClick = onPrevious,
            )
            FloatingGlassButton(
                icon = if (playing) icons.pause else icons.play,
                contentDescription = stringResource(if (playing) R.string.pip_pause else R.string.pip_play),
                size = 40.dp,
                iconSize = 22.dp,
                onClick = onPlayPause,
            )
            FloatingGlassButton(
                icon = icons.skipNext,
                contentDescription = stringResource(R.string.next),
                size = 34.dp,
                iconSize = 18.dp,
                enabled = hasNext,
                onClick = onNext,
            )
        }
    }
}

@Composable
fun FloatingActionControls(
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    FloatingControlTheme {
        val icons = LocalAppIcons.current
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingGlassButton(
                icon = icons.fullscreen,
                contentDescription = stringResource(R.string.floating_return),
                size = 32.dp,
                iconSize = 16.dp,
                onClick = onOpen,
            )
            FloatingGlassButton(
                icon = icons.close,
                contentDescription = stringResource(R.string.floating_close),
                size = 32.dp,
                iconSize = 16.dp,
                onClick = onClose,
            )
        }
    }
}

@Composable
private fun FloatingControlTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val store = remember { ThemePreferencesStore(context) }
    val theme by store.themeState.collectAsStateWithLifecycle(initialValue = ThemeState())
    val iconStyle by store.iconStyle.collectAsStateWithLifecycle(initialValue = IconStyle.Filled)
    LocalVideoPlayerTheme(
        mode = theme.mode,
        colors = theme.colors,
        iconStyle = iconStyle,
        content = content,
    )
}

@Composable
private fun FloatingGlassButton(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    GlassSurface(
        modifier = Modifier
            .size(size)
            .clickable(enabled = enabled, onClick = onClick),
        shape = CircleShape,
        fillAlpha = 0.35f,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = LumenOnVideo.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier
                .align(Alignment.Center)
                .size(iconSize),
        )
    }
}
