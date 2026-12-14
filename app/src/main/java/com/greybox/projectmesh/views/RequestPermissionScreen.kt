package com.greybox.projectmesh.views

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.greybox.projectmesh.R

@Composable
fun RequestPermissionsScreen(skipPermissions: Boolean) {
    val context = LocalContext.current

    // Saveable, so a rotation does not restart the walk and repeat its prompts.
    var currentStep by rememberSaveable { mutableIntStateOf(if (skipPermissions) 6 else 0) }
    // The battery prompt shows at most once per walk; closing it ends the walk
    // whether or not the user changed the setting.
    if (currentStep == 5 && !isBatteryOptimizationDisabled(context)) {
        BatteryOptimizationDialog(onDismiss = { currentStep = 6 })
    }

    val nearbyWifiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Move to next permission
        currentStep = 1
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Move to next permission
        currentStep = 2
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Move to next permission
        currentStep = 3
    }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        // Move to next step permission
        currentStep = 4
    }
    
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Move to next step (Battery Optimization)
        currentStep = 5
    }

    LaunchedEffect(currentStep) {
        if (currentStep == 6) return@LaunchedEffect
        when (currentStep) {
            0 -> { // Request Nearby Wi-Fi Permission
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                    !hasPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES)) {
                    nearbyWifiPermissionLauncher.launch(Manifest.permission.NEARBY_WIFI_DEVICES)
                } else {
                    currentStep = 1
                }
            }
            1 -> { // Request Location Permission
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                    !hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)) {
                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                } else {
                    currentStep = 2
                }
            }
            2 -> { // Request Notification Permission (Android 13+)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    currentStep = 3
                }
            }
            3 -> { // Request Storage Permission (Android 13+ has different permissions)
                val storagePermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    arrayOf(
                        Manifest.permission.READ_MEDIA_IMAGES,
                        Manifest.permission.READ_MEDIA_VIDEO
                    )
                } else {
                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                }

                if (!hasAnyPermission(context, storagePermissions)) {
                    storagePermissionLauncher.launch(storagePermissions)
                } else {
                    currentStep = 4
                }
            }
            4 -> { // Request Camera Permission
                if (!hasPermission(context, Manifest.permission.CAMERA)) {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                } else {
                    currentStep = 5
                }
            }
            5 -> { // Battery optimization: the dialog above handles the prompt
                if (isBatteryOptimizationDisabled(context)) {
                    currentStep = 6
                }
            }
        }
    }
}

/** Function to Check If Permission is Granted */
fun hasPermission(context: Context, permission: String): Boolean {
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

/** Function to Check If Any Permission from a List is Granted */
fun hasAnyPermission(context: Context, permissions: Array<String>): Boolean {
    return permissions.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
}

/** Function to Check If Battery Optimization is Disabled */
fun isBatteryOptimizationDisabled(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        powerManager.isIgnoringBatteryOptimizations(context.packageName)
    } else {
        true // Battery optimization doesn't apply below Android 6.0
    }
}

/** Asks the user to turn off battery optimization, and takes them to the setting. */
@Composable
private fun BatteryOptimizationDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.battery_dialog_title)) },
        text = {
            // Scrolls: the steps do not fit a small screen at a large font size.
            Text(
                text = stringResource(R.string.battery_dialog_body),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    try {
                        // Navigate to Battery Optimization Settings
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        // Fallback to App Info screen
                        val appSettingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(android.net.Uri.fromParts("package", context.packageName, null))
                        context.startActivity(appSettingsIntent)
                    }
                },
            ) {
                Text(stringResource(R.string.open_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
