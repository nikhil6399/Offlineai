package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.BlueprintSnippet
import com.example.core.DeviceHardwareSnapshot
import com.example.core.DownloadLiveProgress
import com.example.core.KotlinBlueprintProvider
import com.example.core.RamTier
import com.example.data.local.ModelAssetEntity
import com.example.data.local.ModelCatalogDefaults
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.VaniCard
import com.example.ui.theme.SegmentApp
import com.example.ui.theme.SegmentLlm
import com.example.ui.theme.SegmentStt
import com.example.ui.theme.SegmentTts
import com.example.ui.theme.StatusSuccess
import java.util.Locale

@Composable
fun ModelsScreen(
    hardware: DeviceHardwareSnapshot,
    selectedLlmId: String,
    modelAssets: List<ModelAssetEntity>,
    downloadProgress: Map<String, DownloadLiveProgress>,
    onSelectLlm: (String) -> Unit,
    onDownloadModel: (ModelAssetEntity) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteModel: (ModelAssetEntity) -> Unit,
    onUpdateUrl: (String, String) -> Unit,
    onCodeCopied: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var editingAsset by remember { mutableStateOf<ModelAssetEntity?>(null) }
    var showBlueprints by remember { mutableStateOf(false) }

    val activeLlm = modelAssets.firstOrNull { it.id == selectedLlmId }
        ?: modelAssets.firstOrNull { it.id == hardware.recommendedTier.recommendedLlmId }
    val appMb = 35
    val sttMb = 42
    val ttsMb = 25
    val llmMb = activeLlm?.sizeMb ?: 271
    val totalBudgetMb = appMb + sttMb + ttsMb + llmMb

    val snippets = remember(hardware.recommendedTier, hardware.totalRamGb) {
        KotlinBlueprintProvider.snippetsForDevice(hardware)
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Atmospheric Neural Mesh Hero Banner with Auto-RAM Readout
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Image(
                            painter = painterResource(id = R.drawable.bg_neural_mesh_1797785960811),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(168.dp),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(168.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.25f),
                                            Color.Black.copy(alpha = 0.78f),
                                        )
                                    )
                                ),
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusPill(
                                label = "AUTO-RAM DETECTED",
                                accentColor = MaterialTheme.colorScheme.secondary,
                                icon = Icons.Rounded.Memory,
                            )
                            Text(
                                text = "${String.format(Locale.ROOT, "%.1f", hardware.totalRamGb)} GB RAM • ${hardware.deviceModel}",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Best fit: ${hardware.recommendedTier.label} (~${hardware.recommendedTier.estimatedTotalMb} MB total)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.88f),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    text = "Free RAM: ${String.format(Locale.ROOT, "%.1f", hardware.availableRamGb)} GB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Free Storage: ${String.format(Locale.ROOT, "%.1f", hardware.freeStorageMb / 1024.0)} GB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                }
            }

            // 500 MB Budget Stacked Breakdown Bar
            item {
                VaniCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "Modular Storage Budget",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "App + Vosk STT + Piper TTS + Active LLM",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "$totalBudgetMb MB",
                                style = MaterialTheme.typography.titleLarge,
                                color = if (totalBudgetMb <= 500) StatusSuccess else MaterialTheme.colorScheme.error,
                            )
                            Text(
                                text = "of 500 MB goal",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    BudgetStackedBar(
                        appMb = appMb,
                        sttMb = sttMb,
                        ttsMb = ttsMb,
                        llmMb = llmMb,
                        maxMb = 500,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        LegendDot("APK ${appMb}M", SegmentApp)
                        LegendDot("Vosk ${sttMb}M", SegmentStt)
                        LegendDot("Piper ${ttsMb}M", SegmentTts)
                        LegendDot("LLM ${llmMb}M", SegmentLlm)
                    }
                }
            }

            // Auto-RAM Tier Selector Cards
            item {
                SectionHeader(
                    title = "Auto-RAM Tier Profiles",
                    subtitle = "Phone ki RAM ke hisaab se smart compression auto-select",
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RamTier.entries.forEach { tier ->
                        val isRecommended = tier == hardware.recommendedTier
                        val isActive = activeLlm?.ramTier == tier.code
                        Surface(
                            onClick = { onSelectLlm(tier.recommendedLlmId) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tier_card_${tier.code.lowercase()}"),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = tier.rangeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isRecommended) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                                Text(
                                    text = when (tier) {
                                        RamTier.LITE_4GB -> "4 GB Lite"
                                        RamTier.BALANCED_6GB -> "6 GB Bal"
                                        RamTier.PRO_8GB -> "8 GB+ Pro"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "~${tier.estimatedTotalMb} MB",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                if (isRecommended) {
                                    Text(
                                        text = "Best fit",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = StatusSuccess,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Hugging Face / Open-Source Model Packs
            item {
                SectionHeader(
                    title = "Offline Engine Packs",
                    subtitle = "Hugging Face / Alpha Cephei se passive model files (.gguf / .onnx / .zip) download karein",
                )
            }

            items(modelAssets, key = { it.id }) { asset ->
                val live = downloadProgress[asset.id]
                val isSelectedLlm = asset.componentType == "LLM" && asset.id == (activeLlm?.id ?: "")
                val accent = when (asset.componentType) {
                    "APP" -> SegmentApp
                    "STT" -> SegmentStt
                    "TTS" -> SegmentTts
                    else -> SegmentLlm
                }
                ModelAssetCard(
                    asset = asset,
                    live = live,
                    accent = accent,
                    isSelectedLlm = isSelectedLlm,
                    onSelectLlm = { onSelectLlm(asset.id) },
                    onDownload = { onDownloadModel(asset) },
                    onCancel = { onCancelDownload(asset.id) },
                    onDelete = { onDeleteModel(asset) },
                    onEditUrl = { editingAsset = asset },
                )
            }

            // Collapsible Kotlin Starter Code Blueprint Viewer
            item {
                VaniCard(
                    onClick = { showBlueprints = !showBlueprints },
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.testTag("toggle_blueprint_card"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Kotlin Starter Blueprint",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "RAM Check • Hugging Face Downloader • Vosk/Piper • Prompt",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Icon(
                            imageVector = if (showBlueprints) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AnimatedVisibility(visible = showBlueprints) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            snippets.forEach { snippet ->
                                BlueprintSnippetCard(
                                    snippet = snippet,
                                    onCopy = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText(snippet.title, snippet.code))
                                        onCodeCopied("Copied: ${snippet.title}")
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    editingAsset?.let { asset ->
        EditUrlDialog(
            asset = asset,
            onDismiss = { editingAsset = null },
            onSave = { url ->
                onUpdateUrl(asset.id, url)
                editingAsset = null
            },
        )
    }
}

@Composable
private fun BudgetStackedBar(
    appMb: Int,
    sttMb: Int,
    ttsMb: Int,
    llmMb: Int,
    maxMb: Int,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp)
            .clip(RoundedCornerShape(999.dp)),
    ) {
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
        )
        val total = maxMb.toFloat().coerceAtLeast(1f)
        val gap = 3.dp.toPx()
        var x = 0f
        listOf(appMb to SegmentApp, sttMb to SegmentStt, ttsMb to SegmentTts, llmMb to SegmentLlm).forEach { (mb, color) ->
            val w = ((mb / total) * size.width - gap).coerceAtLeast(4.dp.toPx())
            val clampedW = w.coerceAtMost((size.width - x).coerceAtLeast(0f))
            if (clampedW > 0f) {
                drawRect(
                    color = color,
                    topLeft = Offset(x, 0f),
                    size = Size(clampedW, size.height),
                )
            }
            x += w + gap
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ModelAssetCard(
    asset: ModelAssetEntity,
    live: DownloadLiveProgress?,
    accent: Color,
    isSelectedLlm: Boolean,
    onSelectLlm: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onEditUrl: () -> Unit,
) {
    val isDownloading = live?.status == "DOWNLOADING" || asset.status == "DOWNLOADING"
    val isDownloaded = asset.status == "DOWNLOADED"
    val isBundled = asset.status == "BUNDLED"

    VaniCard(
        borderColor = if (isSelectedLlm) accent else MaterialTheme.colorScheme.outlineVariant,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusPill(label = asset.componentType, accentColor = accent)
                    Text(
                        text = "${asset.sizeMb} MB • ${asset.quantLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = asset.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = asset.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!isBundled) {
                IconButton(onClick = onEditUrl) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.cd_edit_url),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (isDownloading && live != null) {
            Spacer(modifier = Modifier.height(10.dp))
            val fraction = if (live.totalBytes > 0L) (live.downloadedBytes.toFloat() / live.totalBytes).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = accent,
            )
            Spacer(modifier = Modifier.height(4.dp))
            val doneMb = live.downloadedBytes / (1024f * 1024f)
            val totMb = live.totalBytes / (1024f * 1024f)
            Text(
                text = String.format(Locale.ROOT, "%.1f / %.1f MB • %.2f MB/s", doneMb, totMb, live.speedMbps),
                style = MaterialTheme.typography.labelSmall,
                color = accent,
            )
        } else if (live?.status == "ERROR" && !live.errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = live.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isBundled) {
                StatusPill(
                    label = "Pre-installed",
                    accentColor = StatusSuccess,
                    icon = Icons.Rounded.CheckCircle,
                )
            } else {
                if (asset.componentType == "LLM") {
                    OutlinedButton(
                        onClick = onSelectLlm,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(if (isSelectedLlm) "Active Tier" else "Use in Budget")
                    }
                }
                when {
                    isDownloading -> {
                        Button(
                            onClick = onCancel,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_cancel_download),
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cancel")
                        }
                    }
                    isDownloaded -> {
                        StatusPill(
                            label = "Ready Offline",
                            accentColor = StatusSuccess,
                            icon = Icons.Rounded.Storage,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        IconButton(onClick = onDelete) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_model),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    else -> {
                        Button(
                            onClick = onDownload,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("download_model_${asset.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = stringResource(R.string.cd_download_model),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Download")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BlueprintSnippetCard(
    snippet: BlueprintSnippet,
    onCopy: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = snippet.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = snippet.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onCopy) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.cd_copy_code),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = snippet.code,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun EditUrlDialog(
    asset: ModelAssetEntity,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var urlText by remember(asset.id) { mutableStateOf(asset.downloadUrl) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hugging Face URL") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Apne Hugging Face repo se ${asset.fileName} ka direct resolve URL paste karein:",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    singleLine = false,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(urlText) }) { Text("Save URL") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
