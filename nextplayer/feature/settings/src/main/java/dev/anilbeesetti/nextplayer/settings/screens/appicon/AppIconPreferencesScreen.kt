package dev.anilbeesetti.nextplayer.settings.screens.appicon

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.AppIconStyle
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextSegmentedListItem
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme

private const val DEFAULT_PLAY_PATH =
    "M36.7 92.81c-1.3 0-2.57-0.34-3.7-0.98-2.53-1.44-4.1-4.22-4.1-7.24V23.4" +
        "c0-3.03 1.57-5.8 4.1-7.24 1.15-0.66 2.46-1 3.79-0.98 1.33 0.01 2.62 0.39 " +
        "3.76 1.08l52.28 31.3c1.09 0.68 1.99 1.62 2.61 2.75 0.62 1.12 0.95 2.39 " +
        "0.95 3.68 0 1.28-0.33 2.55-0.95 3.67-0.62 1.13-1.52 2.08-2.61 2.76" +
        "l-52.29 31.3c-1.16 0.7-2.49 1.08-3.85 1.08Z"

private val DefaultBackgroundColor = Color(color = 0xFF1F2526)
private val DefaultForegroundColor = Color(color = 0xFF8FD4D1)

@Composable
fun AppIconPreferencesScreen(viewModel: AppIconPreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    AppIconPreferencesScreenContent(
        state = state,
        drawableProvider = viewModel::previewDrawable,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
internal fun AppIconPreferencesScreenContent(
    state: AppIconPreferencesUiState,
    drawableProvider: (AppIconStyle) -> Drawable? = { null },
    onAction: (AppIconPreferencesUiEvent) -> Unit,
) {
    val listFocusRequester = rememberTvListFocusRequester()

    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.app_icon),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = { onAction(AppIconPreferencesUiEvent.NavigateUp) },
                        modifier = Modifier.tvFocusDown(target = listFocusRequester),
                    ) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(id = R.string.navigate_up),
                        )
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(state = rememberScrollState())
                .tvListFocus(focusRequester = listFocusRequester)
                .padding(paddingValues = innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            ListSectionTitle(text = stringResource(id = R.string.app_icon_preview))
            AppIconShowcaseCard(
                style = state.selectedIcon,
                previewDrawable = drawableProvider(state.selectedIcon),
            )

            ListSectionTitle(text = stringResource(id = R.string.app_icon_available))
            Column(
                verticalArrangement = Arrangement.spacedBy(space = ListItemDefaults.SegmentedGap),
            ) {
                state.availableIcons.forEachIndexed { index, style ->
                    val isSelected = style == state.selectedIcon
                    NextSegmentedListItem(
                        selected = isSelected,
                        isFirstItem = index == 0,
                        isLastItem = index == state.availableIcons.lastIndex,
                        onClick = { onAction(AppIconPreferencesUiEvent.SelectAppIcon(style)) },
                        leadingContent = {
                            AppIconArtwork(
                                style = style,
                                previewDrawable = drawableProvider(style),
                                size = 48.dp,
                                cornerRadius = 14.dp,
                            )
                        },
                        supportingContent = {
                            Text(text = stringResource(id = style.descriptionResId()))
                        },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                            ) {
                                if (isSelected) {
                                    Surface(
                                        shape = RoundedCornerShape(size = 50.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                    ) {
                                        Text(
                                            text = stringResource(id = R.string.app_icon_active),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(
                                                horizontal = 10.dp,
                                                vertical = 4.dp,
                                            ),
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (isSelected) {
                                        NextIcons.CheckBox
                                    } else {
                                        NextIcons.CheckBoxOutline
                                    },
                                    contentDescription = null,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        },
                        content = {
                            Text(text = stringResource(id = style.titleResId()))
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(height = 16.dp))
        }
    }
}

@Composable
private fun AppIconShowcaseCard(
    style: AppIconStyle,
    previewDrawable: Drawable?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    vertical = 24.dp,
                    horizontal = 16.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(space = 12.dp),
        ) {
            AppIconArtwork(
                style = style,
                previewDrawable = previewDrawable,
                size = 88.dp,
                cornerRadius = 24.dp,
                modifier = Modifier.shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(size = 24.dp),
                    clip = false,
                ),
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(space = 2.dp),
            ) {
                Text(
                    text = stringResource(id = style.titleResId()),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(id = R.string.app_icon_selected_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AppIconArtwork(
    style: AppIconStyle,
    previewDrawable: Drawable?,
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
) {
    val sizePx = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(minimumValue = 1) }
    val bitmap = remember(
        style,
        previewDrawable,
        sizePx,
    ) {
        previewDrawable?.toSquareIconBitmap(sizePx = sizePx)
    }
    val shape = RoundedCornerShape(size = cornerRadius)

    Box(
        modifier = modifier
            .size(size = size)
            .clip(shape = shape),
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = stringResource(id = style.titleResId()),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            DefaultAppIconFallbackArtwork(modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun DefaultAppIconFallbackArtwork(modifier: Modifier = Modifier) {
    val playPath = remember { PathParser().parsePathString(DEFAULT_PLAY_PATH).toPath() }
    Canvas(
        modifier = modifier.background(color = DefaultBackgroundColor),
    ) {
        // Maps 108dp adaptive viewport (scale=0.4, translate=32.4) onto the visible 72dp safe tile.
        val scale = (0.4f / 72f) * size.minDimension
        val offset = ((32.4f - 18f) / 72f) * size.minDimension
        withTransform(
            transformBlock = {
                translate(
                    left = offset,
                    top = offset,
                )
                scale(
                    scaleX = scale,
                    scaleY = scale,
                    pivot = Offset.Zero,
                )
            },
        ) {
            drawPath(
                path = playPath,
                color = DefaultForegroundColor,
            )
        }
    }
}

private fun Drawable.toSquareIconBitmap(sizePx: Int): ImageBitmap {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && this is AdaptiveIconDrawable) {
        val bitmap = Bitmap.createBitmap(
            sizePx,
            sizePx,
            Bitmap.Config.ARGB_8888,
        )
        val canvas = AndroidCanvas(bitmap)
        val inset = sizePx / 4
        val layerBounds = Rect(
            -inset,
            -inset,
            sizePx + inset,
            sizePx + inset,
        )
        background?.constantState?.newDrawable()?.apply {
            bounds = layerBounds
            draw(canvas)
        }
        foreground?.constantState?.newDrawable()?.apply {
            bounds = layerBounds
            draw(canvas)
        }
        return bitmap.asImageBitmap()
    }
    return toBitmap(
        width = sizePx,
        height = sizePx,
    ).asImageBitmap()
}

@StringRes
private fun AppIconStyle.titleResId(): Int = when (this) {
    AppIconStyle.DEFAULT -> R.string.app_icon_default
}

@StringRes
private fun AppIconStyle.descriptionResId(): Int = when (this) {
    AppIconStyle.DEFAULT -> R.string.app_icon_default_desc
}

@PreviewLightDark
@Composable
private fun AppIconPreferencesScreenPreview() {
    NextPlayerTheme {
        AppIconPreferencesScreenContent(
            state = AppIconPreferencesUiState(),
            onAction = {},
        )
    }
}
