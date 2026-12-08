package com.greybox.projectmesh.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.greybox.projectmesh.ui.theme.MeshTheme

/**
 * What a list screen shows when it has nothing to list, or could not load: an icon, a
 * heading, one line saying what to do next, and optionally a button.
 */
@Composable
fun MeshEmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    iconTint: Color = MeshTheme.colors.primary,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                // Scrolls, so the text is still reachable at 200% font scale in landscape.
                .verticalScroll(rememberScrollState())
                .padding(MeshTheme.spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(MeshTheme.size.iconEmptyState),
            tint = iconTint,
        )
        Spacer(modifier = Modifier.height(MeshTheme.spacing.md))
        Text(
            text = title,
            style = MeshTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(MeshTheme.spacing.sm))
        Text(
            text = body,
            style = MeshTheme.typography.bodyMedium,
            color = MeshTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = MeshTheme.spacing.xl),
        )
        if (action != null) {
            Spacer(modifier = Modifier.height(MeshTheme.spacing.md))
            action()
        }
    }
}
