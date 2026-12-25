package dev.anilbeesetti.nextplayer.feature.network.screens.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.ClearKeyParser
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import dev.anilbeesetti.nextplayer.core.model.NetworkConnection
import dev.anilbeesetti.nextplayer.core.model.NetworkProtocol
import dev.anilbeesetti.nextplayer.core.model.StreamDrmScheme
import dev.anilbeesetti.nextplayer.core.model.StreamManifestType
import dev.anilbeesetti.nextplayer.core.model.StreamPlaybackSpec
import dev.anilbeesetti.nextplayer.core.model.StreamUriParser
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.BindTopLevelFab
import dev.anilbeesetti.nextplayer.core.ui.components.LocalNavigationBottomPadding
import dev.anilbeesetti.nextplayer.core.ui.components.NextDialog
import dev.anilbeesetti.nextplayer.core.ui.components.NextOutlinedTextField
import dev.anilbeesetti.nextplayer.core.ui.components.NextSegmentedListItem
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.TopLevelFabKey
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusRing
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.extensions.copy
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme

@Composable
fun NetworkScreen(viewModel: NetworkViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    NetworkScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@Composable
internal fun NetworkScreenContent(state: NetworkUiState, onAction: (NetworkAction) -> Unit) {
    var connectionToDelete by remember { mutableStateOf<NetworkConnection?>(value = null) }
    var streamUrl by rememberSaveable { mutableStateOf(value = "") }
    var userAgent by rememberSaveable { mutableStateOf(value = "") }
    var cookie by rememberSaveable { mutableStateOf(value = "") }
    var referer by rememberSaveable { mutableStateOf(value = "") }
    var origin by rememberSaveable { mutableStateOf(value = "") }
    var customHeaders by rememberSaveable { mutableStateOf(value = "") }
    var licenseKey by rememberSaveable { mutableStateOf(value = "") }
    var licenseHeaders by rememberSaveable { mutableStateOf(value = "") }
    var selectedManifestType by rememberSaveable {
        mutableStateOf<StreamManifestType?>(value = null)
    }
    var selectedDrmScheme by rememberSaveable {
        mutableStateOf<StreamDrmScheme?>(value = null)
    }

    val trimmedStreamUrl = streamUrl.trim()
    val fabUpFocusRequester = remember { FocusRequester() }

    val showEmptyState = state.connections.isEmpty() && !state.isLoading
    BindTopLevelFab(
        key = TopLevelFabKey.NETWORK,
        icon = NextIcons.Add,
        upFocusRequester = fabUpFocusRequester,
        onClick = { onAction(NetworkAction.AddConnection) },
    )
    val navigationBottomPadding = LocalNavigationBottomPadding.current

    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(R.string.network),
                fontWeight = FontWeight.Bold,
                actions = {
                    IconButton(
                        onClick = {
                            onAction(NetworkAction.OpenSettings)
                        },
                        modifier = Modifier.tvFocusRing(),
                    ) {
                        Icon(
                            imageVector = NextIcons.Settings,
                            contentDescription = stringResource(R.string.settings),
                        )
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { scaffoldPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding.copy(bottom = 0.dp))
                .clip(
                    shape = RoundedCornerShape(
                        topStart = 24.dp,
                        topEnd = 24.dp,
                    ),
                )
                .background(MaterialTheme.colorScheme.background),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .tvListFocus(),
                contentPadding = PaddingValues(8.dp).copy(
                    bottom = scaffoldPadding.calculateBottomPadding() + navigationBottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item {
                    NetworkStreamCard(
                        url = streamUrl,
                        onUrlChange = { streamUrl = it },
                        userAgent = userAgent,
                        onUserAgentChange = { userAgent = it },
                        cookie = cookie,
                        onCookieChange = { cookie = it },
                        referer = referer,
                        onRefererChange = { referer = it },
                        origin = origin,
                        onOriginChange = { origin = it },
                        customHeaders = customHeaders,
                        onCustomHeadersChange = { customHeaders = it },
                        licenseKey = licenseKey,
                        onLicenseKeyChange = { licenseKey = it },
                        licenseHeaders = licenseHeaders,
                        onLicenseHeadersChange = { licenseHeaders = it },
                        selectedManifestType = selectedManifestType,
                        onManifestTypeSelected = { selectedManifestType = it },
                        selectedDrmScheme = selectedDrmScheme,
                        onDrmSchemeSelected = { selectedDrmScheme = it },
                        onOpenStream = {
                            val builtUri = buildNetworkStreamUri(
                                rawUrl = trimmedStreamUrl,
                                userAgent = userAgent,
                                cookie = cookie,
                                referer = referer,
                                origin = origin,
                                customHeaders = customHeaders,
                                licenseKey = licenseKey,
                                licenseHeaders = licenseHeaders,
                                manifestType = selectedManifestType,
                                drmScheme = selectedDrmScheme,
                            )
                            onAction(NetworkAction.OpenStream(builtUri.toUri()))
                        },
                        enabled = trimmedStreamUrl.isNotEmpty(),
                        fabUpFocusRequester = fabUpFocusRequester,
                    )
                }
                if (showEmptyState) {
                    item { NetworkEmptyState() }
                } else {
                    itemsIndexed(
                        items = state.connections,
                        key = { _, connection -> connection.id },
                    ) { index, connection ->
                        ConnectionItem(
                            connection = connection,
                            isFirstItem = index == 0,
                            isLastItem = index == state.connections.lastIndex,
                            onClick = { onAction(NetworkAction.OpenConnection(connection.id)) },
                            onEdit = { onAction(NetworkAction.EditConnection(connection.id)) },
                            onDelete = { connectionToDelete = connection },
                        )
                    }
                }
            }
        }
    }

    connectionToDelete?.let { connection ->
        NextDialog(
            onDismissRequest = { connectionToDelete = null },
            title = { Text(text = stringResource(R.string.delete_connection)) },
            content = {
                Text(
                    text = stringResource(
                        R.string.delete_connection_confirmation,
                        connection.name,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAction(NetworkAction.DeleteConnection(connection.id))
                        connectionToDelete = null
                    },
                ) { Text(text = stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { connectionToDelete = null }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }
}

internal fun buildNetworkStreamUri(
    rawUrl: String,
    userAgent: String,
    cookie: String,
    referer: String,
    origin: String,
    customHeaders: String,
    licenseKey: String,
    licenseHeaders: String,
    manifestType: StreamManifestType?,
    drmScheme: StreamDrmScheme?,
): String {
    val baseSpec = StreamUriParser.parse(rawUrl)
    val explicitHeaders = linkedMapOf<String, String>()
    if (userAgent.isNotBlank()) explicitHeaders["User-Agent"] = userAgent.trim()
    if (cookie.isNotBlank()) explicitHeaders["Cookie"] = cookie.trim()
    if (referer.isNotBlank()) explicitHeaders["Referer"] = referer.trim()
    if (origin.isNotBlank()) explicitHeaders["Origin"] = origin.trim()
    val parsedCustomHeaders = HttpHeaderSanitizer.parseHeaderBlock(customHeaders)
    val parsedLicenseKey = StreamUriParser.parseKodiLicenseKey(licenseKey)
    val directClearKey = parsedLicenseKey.clearKeyPayload ?: ClearKeyParser.parse(licenseKey)
    val parsedLicenseHeaders = HttpHeaderSanitizer.mergeHeaders(
        parsedLicenseKey.licenseHeaders,
        HttpHeaderSanitizer.parseHeaderBlock(licenseHeaders),
    )

    val overrideSpec = StreamPlaybackSpec(
        streamUri = baseSpec.streamUri,
        headers = HttpHeaderSanitizer.mergeHeaders(
            explicitHeaders,
            parsedCustomHeaders,
        ),
        drmScheme = drmScheme ?: baseSpec.drmScheme,
        drmLicenseUri = if (directClearKey != null) {
            null
        } else {
            parsedLicenseKey.licenseUri ?: baseSpec.drmLicenseUri
        },
        drmLicenseHeaders = parsedLicenseHeaders,
        clearKeyJson = directClearKey?.jwkJson,
        clearKeyCount = directClearKey?.keyCount ?: 0,
        manifestType = manifestType ?: baseSpec.manifestType,
    )
    return baseSpec.mergedWith(overrideSpec).toEncodedUriString()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NetworkStreamCard(
    modifier: Modifier = Modifier,
    url: String,
    onUrlChange: (String) -> Unit,
    userAgent: String,
    onUserAgentChange: (String) -> Unit,
    cookie: String,
    onCookieChange: (String) -> Unit,
    referer: String,
    onRefererChange: (String) -> Unit,
    origin: String,
    onOriginChange: (String) -> Unit,
    customHeaders: String,
    onCustomHeadersChange: (String) -> Unit,
    licenseKey: String,
    onLicenseKeyChange: (String) -> Unit,
    licenseHeaders: String,
    onLicenseHeadersChange: (String) -> Unit,
    selectedManifestType: StreamManifestType?,
    onManifestTypeSelected: (StreamManifestType?) -> Unit,
    selectedDrmScheme: StreamDrmScheme?,
    onDrmSchemeSelected: (StreamDrmScheme?) -> Unit,
    onOpenStream: () -> Unit,
    enabled: Boolean,
    fabUpFocusRequester: FocusRequester,
) {
    var optionsExpanded by rememberSaveable { mutableStateOf(value = false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (optionsExpanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "streamOptionsChevronRotation",
    )
    val expandSpec = MaterialTheme.motionScheme.slowEffectsSpec<IntSize>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    Column(
        modifier = modifier
            .clip(shape = RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.network_stream),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        NextOutlinedTextField(
            value = url,
            onValueChange = onUrlChange,
            modifier = Modifier
                .fillMaxWidth()
                .thenIf(condition = !enabled) {
                    focusRequester(focusRequester = fabUpFocusRequester)
                },
            placeholder = { Text(text = stringResource(R.string.example_url)) },
            singleLine = true,
        )
        Text(
            text = stringResource(R.string.network_stream_youtube_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape = MaterialTheme.shapes.medium)
                .clickable { optionsExpanded = !optionsExpanded }
                .padding(
                    horizontal = 4.dp,
                    vertical = 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
        ) {
            Icon(
                imageVector = NextIcons.ExtraSettings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size = 20.dp),
            )
            Column(modifier = Modifier.weight(weight = 1f)) {
                Text(
                    text = stringResource(R.string.stream_options),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.stream_options_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = NextIcons.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(size = 22.dp)
                    .rotate(degrees = chevronRotation),
            )
        }

        AnimatedVisibility(
            visible = optionsExpanded,
            enter = expandVertically(
                animationSpec = expandSpec,
                expandFrom = Alignment.Top,
            ) + fadeIn(animationSpec = effectsSpec),
            exit = shrinkVertically(
                animationSpec = expandSpec,
                shrinkTowards = Alignment.Top,
            ) + fadeOut(animationSpec = effectsSpec),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(space = 10.dp)) {
                Text(
                    text = stringResource(R.string.stream_format),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StreamFormatSelector(
                    options = listOf(
                        null to stringResource(R.string.stream_format_auto),
                        StreamManifestType.DASH to stringResource(R.string.stream_format_dash),
                        StreamManifestType.HLS to stringResource(R.string.stream_format_hls),
                    ),
                    selected = selectedManifestType,
                    onSelected = onManifestTypeSelected,
                )

                Text(
                    text = stringResource(R.string.stream_drm_scheme),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StreamFormatSelector(
                    options = listOf(
                        null to stringResource(R.string.stream_format_auto),
                        StreamDrmScheme.WIDEVINE to stringResource(R.string.stream_drm_widevine),
                        StreamDrmScheme.CLEARKEY to stringResource(R.string.stream_drm_clearkey),
                        StreamDrmScheme.PLAYREADY to stringResource(R.string.stream_drm_playready),
                    ),
                    selected = selectedDrmScheme,
                    onSelected = onDrmSchemeSelected,
                )

                NextOutlinedTextField(
                    value = licenseKey,
                    onValueChange = onLicenseKeyChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.stream_license_key)) },
                    placeholder = {
                        Text(text = stringResource(R.string.stream_license_key_placeholder))
                    },
                    singleLine = true,
                )
                NextOutlinedTextField(
                    value = licenseHeaders,
                    onValueChange = onLicenseHeadersChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.stream_license_headers)) },
                    placeholder = {
                        Text(text = stringResource(R.string.stream_custom_headers_placeholder))
                    },
                )
                NextOutlinedTextField(
                    value = userAgent,
                    onValueChange = onUserAgentChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.stream_user_agent)) },
                    singleLine = true,
                )
                NextOutlinedTextField(
                    value = cookie,
                    onValueChange = onCookieChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.stream_cookie)) },
                    singleLine = true,
                )
                NextOutlinedTextField(
                    value = referer,
                    onValueChange = onRefererChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.stream_referer)) },
                    singleLine = true,
                )
                NextOutlinedTextField(
                    value = origin,
                    onValueChange = onOriginChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.stream_origin)) },
                    singleLine = true,
                )
                NextOutlinedTextField(
                    value = customHeaders,
                    onValueChange = onCustomHeadersChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.stream_custom_headers)) },
                    placeholder = {
                        Text(text = stringResource(R.string.stream_custom_headers_placeholder))
                    },
                )
            }
        }

        Button(
            onClick = onOpenStream,
            enabled = enabled,
            modifier = Modifier
                .align(Alignment.End)
                .thenIf(condition = enabled) {
                    focusRequester(focusRequester = fabUpFocusRequester)
                },
        ) { Text(text = stringResource(R.string.open_network_stream)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> StreamFormatSelector(
    options: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit,
) {
    val compactSegments = options.size > 3
    val colors = SegmentedButtonDefaults.colors(
        activeContentColor = MaterialTheme.colorScheme.primary,
        activeBorderColor = MaterialTheme.colorScheme.primary,
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (optionValue, label) ->
            val isSelected = selected == optionValue
            val shape = SegmentedButtonDefaults.itemShape(
                index = index,
                count = options.size,
            )
            if (compactSegments) {
                val segmentWeight = label.length.coerceAtLeast(minimumValue = 6).toFloat()
                Surface(
                    selected = isSelected,
                    onClick = { onSelected(optionValue) },
                    shape = shape,
                    color = if (isSelected) {
                        colors.activeContainerColor
                    } else {
                        colors.inactiveContainerColor
                    },
                    contentColor = if (isSelected) {
                        colors.activeContentColor
                    } else {
                        colors.inactiveContentColor
                    },
                    border = SegmentedButtonDefaults.borderStroke(
                        color = if (isSelected) {
                            colors.activeBorderColor
                        } else {
                            colors.inactiveBorderColor
                        },
                    ),
                    modifier = Modifier
                        .weight(weight = segmentWeight)
                        .zIndex(zIndex = if (isSelected) 1f else 0f)
                        .defaultMinSize(minHeight = 40.dp)
                        .tvFocusRing(shape = shape)
                        .semantics { role = Role.RadioButton },
                ) {
                    Box(
                        modifier = Modifier.padding(
                            horizontal = 4.dp,
                            vertical = 6.dp,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp,
                                letterSpacing = 0.sp,
                                fontWeight = if (isSelected) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Medium
                                },
                            ),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                SegmentedButton(
                    selected = isSelected,
                    onClick = { onSelected(optionValue) },
                    shape = shape,
                    colors = colors,
                    icon = { SegmentedButtonDefaults.Icon(active = isSelected) },
                    modifier = Modifier.tvFocusRing(shape = shape),
                ) {
                    Text(
                        text = label,
                        style = LocalTextStyle.current,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectionItem(
    connection: NetworkConnection,
    isFirstItem: Boolean,
    isLastItem: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by rememberSaveable { mutableStateOf(value = false) }

    NextSegmentedListItem(
        contentPadding = PaddingValues(8.dp),
        isFirstItem = isFirstItem,
        isLastItem = isLastItem,
        onClick = onClick,
        leadingContent = {
            Box(
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .size(48.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = connection.protocol.icon(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        },
        content = {
            Text(
                text = connection.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = "${connection.protocol.name} · ${connection.host}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        NextIcons.ExtraSettings,
                        contentDescription = null,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.edit)) },
                        leadingIcon = {
                            Icon(
                                NextIcons.Edit,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.delete)) },
                        leadingIcon = {
                            Icon(
                                NextIcons.Delete,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        },
    )
}

@Composable
private fun NetworkEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(
            horizontal = 32.dp,
            vertical = 48.dp,
        ),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = NextIcons.Network,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.size(16.dp))
        Text(
            text = stringResource(R.string.no_connections_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.no_connections_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

internal fun NetworkProtocol.icon(): ImageVector = when (this) {
    NetworkProtocol.SMB -> NextIcons.Storage
    NetworkProtocol.FTP -> NextIcons.Dns
    NetworkProtocol.SFTP -> NextIcons.Dns
    NetworkProtocol.WEBDAV -> NextIcons.Cloud
}

@PreviewLightDark
@Composable
private fun NetworkScreenPreview() {
    NextPlayerTheme {
        NetworkScreenContent(
            state = NetworkUiState(
                connections = listOf(NetworkConnection.sample),
                isLoading = false,
            ),
            onAction = {},
        )
    }
}
