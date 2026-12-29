package com.kerymov.ui_core.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.DialogProperties

data class CustomAlertDialogColors(
    val containerColor: Color,
    val titleTextColor: Color,
    val messageTextColor: Color,
    val confirmButtonColor: Color,
    val dismissButtonColor: Color
)

object CustomAlertDialogDefaults {

    @Composable
    fun alertColors(
        containerColor: Color = MaterialTheme.colorScheme.surface,
        titleTextColor: Color = MaterialTheme.colorScheme.onBackground,
        messageTextColor: Color = MaterialTheme.colorScheme.onBackground,
        confirmButtonColor: Color = MaterialTheme.colorScheme.onBackground,
        dismissButtonColor: Color = MaterialTheme.colorScheme.onBackground,
    ) = CustomAlertDialogColors(
        containerColor = containerColor,
        titleTextColor = titleTextColor,
        messageTextColor = messageTextColor,
        confirmButtonColor = confirmButtonColor,
        dismissButtonColor = dismissButtonColor
    )
}

@Composable
fun CustomAlertDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmButtonText: String,
    dismissButtonText: String,
    message: String? = null,
    colors: CustomAlertDialogColors = CustomAlertDialogDefaults.alertColors(),
    confirmEnabled: Boolean = true,
    properties: DialogProperties = DialogProperties()
) = AlertDialog(
    title = {
        CenterDialogWindow()
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = colors.titleTextColor
        )
    },
    text = {
        message?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.messageTextColor,
            )
        }
    },
    onDismissRequest = onDismiss,
    confirmButton = {
        TextButton(
            onClick = onConfirm,
            enabled = confirmEnabled
        ) {
            Text(
                text = confirmButtonText,
                style = MaterialTheme.typography.titleMedium,
                color = if (confirmEnabled) colors.confirmButtonColor else colors.confirmButtonColor.copy(alpha = 0.4f)
            )
        }
    },
    dismissButton = if (dismissButtonText.isNotBlank()) {
        {
            TextButton(onClick = onDismiss) {
                Text(
                    text = dismissButtonText,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.dismissButtonColor
                )
            }
        }
    } else {
        null
    },
    containerColor = colors.containerColor,
    properties = properties
)
