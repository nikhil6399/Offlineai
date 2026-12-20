package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.OfflineBrainTrainer
import com.example.data.local.LearnedPatternEntity
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@Composable
fun OfflineBrainCard(
    patterns: List<LearnedPatternEntity>,
    tokenWeightsCount: Int,
    onTeachNewClick: () -> Unit,
    onDeletePattern: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAll by remember { mutableStateOf(false) }
    val visiblePatterns = if (showAll) patterns else patterns.take(6)

    VaniCard(
        modifier = modifier.testTag("offline_brain_card"),
        borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(22.dp),
                )
                Column {
                    Text(
                        text = "Offline Self-Learning Brain",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${patterns.size} patterns • $tokenWeightsCount trained tokens",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            StatusPill(
                label = "Protected",
                accentColor = StatusSuccess,
                icon = Icons.Rounded.VerifiedUser,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Training permanently saved hai — app band ya restart hone par bhi kabhi delete nahi hoti. Har hands-free task se AI khud aur smart hota hai.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onTeachNewClick,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("brain_teach_new_button"),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Teach New Phrase (Permanent)")
        }

        if (visiblePatterns.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))

            visiblePatterns.forEach { pattern ->
                val isProtected = pattern.source == OfflineBrainTrainer.SOURCE_USER_TAUGHT
                val tagColor = when (pattern.source) {
                    OfflineBrainTrainer.SOURCE_USER_TAUGHT -> MaterialTheme.colorScheme.primary
                    OfflineBrainTrainer.SOURCE_REINFORCED -> StatusSuccess
                    else -> StatusWarning
                }
                val tagLabel = when (pattern.source) {
                    OfflineBrainTrainer.SOURCE_USER_TAUGHT -> "PERMANENT"
                    OfflineBrainTrainer.SOURCE_REINFORCED -> "SURE"
                    else -> "AUTO"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "\"${pattern.phrase}\"",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "→ ${pattern.cmdCode}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = "• $tagLabel • ${pattern.hitCount}x • ${(pattern.confidence * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = tagColor,
                            )
                        }
                    }
                    if (isProtected) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Permanent training protected",
                            tint = StatusSuccess,
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .size(18.dp),
                        )
                    } else {
                        IconButton(
                            onClick = { onDeletePattern(pattern.id) },
                            modifier = Modifier.testTag("delete_pattern_${pattern.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete auto-learned pattern",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (patterns.size > 6) {
                TextButton(
                    onClick = { showAll = !showAll },
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(if (showAll) "Show less" else "Show all (${patterns.size})")
                }
            }
        }
    }
}
