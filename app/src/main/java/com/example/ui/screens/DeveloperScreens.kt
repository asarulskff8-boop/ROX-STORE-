package com.example.ui.screens

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.AppCategory
import com.example.model.AppStatus
import com.example.model.DeveloperProfile
import com.example.model.StoreApp
import com.example.ui.components.AppIconThumb
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.LocalSweetClickLoader
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary
import kotlinx.coroutines.delay

@Composable
fun DeveloperOnboardingScreen(
    onBack: () -> Unit,
    onSubmitProfile: (
        mobile: String,
        fullName: String,
        dob: String,
        address: String,
        privacyAccepted: Boolean,
        onResult: (Result<DeveloperProfile>) -> Unit
    ) -> Unit,
    onCompleted: () -> Unit
) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(1) }
    var mobile by rememberSaveable { mutableStateOf("") }
    var fullName by rememberSaveable { mutableStateOf("") }
    var dob by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var privacyAccepted by rememberSaveable { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showSuccessCelebration by remember { mutableStateOf(false) }

    if (showSuccessCelebration) {
        val scale by animateFloatAsState(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
            label = "checkScale"
        )
        LaunchedEffect(Unit) {
            playSuccessSoundAndVibration(context)
            delay(1500)
            onCompleted()
        }
        Box(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(128.dp)
                        .scale(scale)
                        .clip(CircleShape)
                        .background(StatusSuccess.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Success",
                        tint = StatusSuccess,
                        modifier = Modifier.size(92.dp)
                    )
                }
                Text(
                    text = "Developer Verified!",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Opening your Developer Studio…",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    text = "Developer Registration",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Step $step of 3",
                    style = MaterialTheme.typography.labelMedium,
                    color = StorePrimary
                )
            }
        }

        LinearProgressIndicator(
            progress = { step / 3f },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
        )

        GlassSurface(shape = RoundedCornerShape(24.dp)) {
            AnimatedContent(targetState = step, label = "onboardingStep") { currentStep ->
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (currentStep) {
                        1 -> {
                            Text("Step 1: Mobile Number", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = mobile,
                                onValueChange = { mobile = it; errorMsg = null },
                                label = { Text("Mobile Number (with country code)") },
                                placeholder = { Text("+8801712345678") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier.fillMaxWidth().testTag("dev_mobile_input")
                            )
                        }
                        2 -> {
                            Text("Step 2: Identity Details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = fullName,
                                onValueChange = { fullName = it; errorMsg = null },
                                label = { Text("Full Legal Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("dev_name_input")
                            )
                            OutlinedTextField(
                                value = dob,
                                onValueChange = { dob = it; errorMsg = null },
                                label = { Text("Date of Birth (YYYY-MM-DD)") },
                                placeholder = { Text("1998-05-14") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("dev_dob_input")
                            )
                        }
                        3 -> {
                            Text("Step 3: Address & Consent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = address,
                                onValueChange = { address = it; errorMsg = null },
                                label = { Text("Full Street Address & City") },
                                minLines = 3,
                                modifier = Modifier.fillMaxWidth().testTag("dev_address_input")
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = privacyAccepted,
                                    onCheckedChange = { privacyAccepted = it; errorMsg = null },
                                    modifier = Modifier.testTag("dev_privacy_checkbox")
                                )
                                Text(
                                    text = "I accept the ROX STORE Developer Privacy Policy.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    if (errorMsg != null) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (step > 1) {
                            OutlinedButton(
                                onClick = { step -= 1; errorMsg = null },
                                modifier = Modifier.weight(1f).height(50.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text("Back")
                            }
                        }
                        Button(
                            onClick = {
                                when (step) {
                                    1 -> {
                                        val digits = mobile.filter { it.isDigit() }
                                        if (digits.length < 7) {
                                            errorMsg = "Enter a valid mobile number (at least 7 digits)."
                                        } else {
                                            step = 2
                                        }
                                    }
                                    2 -> {
                                        if (fullName.trim().length < 2) {
                                            errorMsg = "Enter your full name."
                                        } else if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(dob.trim())) {
                                            errorMsg = "Use YYYY-MM-DD format for date of birth."
                                        } else {
                                            step = 3
                                        }
                                    }
                                    3 -> {
                                        onSubmitProfile(mobile, fullName, dob, address, privacyAccepted) { res ->
                                            res.onSuccess { showSuccessCelebration = true }
                                                .onFailure { errorMsg = it.localizedMessage }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).height(50.dp).testTag("dev_next_submit_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = StorePrimary)
                        ) {
                            Text(if (step < 3) "Next" else "Submit")
                        }
                    }
                }
            }
        }
    }
}

private fun playSuccessSoundAndVibration(context: Context) {
    try {
        ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85).startTone(ToneGenerator.TONE_PROP_ACK, 240)
    } catch (_: Exception) {
    }
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    } catch (_: Exception) {
    }
}

@Composable
fun DeveloperDashboardScreen(
    developerProfile: DeveloperProfile?,
    developerApps: List<StoreApp>,
    categories: List<AppCategory>,
    onBack: () -> Unit,
    onUploadNewApp: () -> Unit,
    onUploadNewVersion: (StoreApp) -> Unit,
    onEditAppListing: (appId: String, name: String, shortDesc: String, fullDesc: String, whatsNew: String, categoryId: String, onDone: (Result<Unit>) -> Unit) -> Unit
) {
    var editingApp by remember { mutableStateOf<StoreApp?>(null) }

    val pendingCount = developerApps.count { it.status == AppStatus.PENDING }
    val publishedCount = developerApps.count { it.status == AppStatus.PUBLISHED }
    val rejectedCount = developerApps.count { it.status == AppStatus.REJECTED }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onUploadNewApp,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Upload App") },
                containerColor = StorePrimary,
                contentColor = Color.White,
                modifier = Modifier.testTag("dev_upload_fab")
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text(
                        text = "Developer Dashboard",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (developerProfile != null) {
                        Text(
                            text = "${developerProfile.fullName} • ${developerProfile.mobileNumber}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DevStatPill("Total", developerApps.size, StorePrimary, Modifier.weight(1f))
                        DevStatPill("Pending", pendingCount, StatusWarning, Modifier.weight(1f))
                        DevStatPill("Published", publishedCount, StatusSuccess, Modifier.weight(1f))
                        DevStatPill("Rejected", rejectedCount, StatusError, Modifier.weight(1f))
                    }
                }

                if (developerApps.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.Upload,
                            title = "No uploads yet",
                            subtitle = "Tap Upload App to submit your first APK with screenshots and automatic manifest parsing.",
                            actionLabel = "Upload App",
                            onAction = onUploadNewApp
                        )
                    }
                } else {
                    items(developerApps, key = { it.id }) { app ->
                        GlassSurface(shape = RoundedCornerShape(20.dp)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AppIconThumb(iconPath = app.iconPath, appName = app.name, size = 54.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(app.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "${app.packageName} • v${app.versionName} (${app.versionCode})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            StatusPill(app.status)
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(14.dp), tint = StoreSecondary)
                                                Spacer(Modifier.width(2.dp))
                                                Text("${app.downloadsCount} downloads", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }

                                if (app.status == AppStatus.REJECTED && !app.rejectionReason.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = StatusError.copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            text = "Rejection reason: ${app.rejectionReason}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StatusError,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { editingApp = app },
                                        modifier = Modifier.weight(1f).height(46.dp),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Edit")
                                    }
                                    Button(
                                        onClick = { onUploadNewVersion(app) },
                                        modifier = Modifier.weight(1f).height(46.dp),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("New Version")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingApp?.let { target ->
        var name by remember { mutableStateOf(target.name) }
        var shortDesc by remember { mutableStateOf(target.shortDesc) }
        var fullDesc by remember { mutableStateOf(target.fullDesc) }
        var whatsNew by remember { mutableStateOf(target.whatsNew) }
        var categoryId by remember { mutableStateOf(target.categoryId) }
        val filteredCats = categories.filter { it.isGame == target.isGame }

        AlertDialog(
            onDismissRequest = { editingApp = null },
            title = { Text("Edit ${target.name}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("App Name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = shortDesc, onValueChange = { shortDesc = it }, label = { Text("Short Description") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = fullDesc, onValueChange = { fullDesc = it }, label = { Text("Full Description") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = whatsNew, onValueChange = { whatsNew = it }, label = { Text("What's New") }, modifier = Modifier.fillMaxWidth())
                    if (filteredCats.isNotEmpty()) {
                        Text("Category: ${filteredCats.firstOrNull { it.id == categoryId }?.nameEn ?: categoryId}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onEditAppListing(target.id, name, shortDesc, fullDesc, whatsNew, categoryId) {
                        editingApp = null
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingApp = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DevStatPill(label: String, count: Int, accent: Color, modifier: Modifier = Modifier) {
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(16.dp)) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(count.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = accent)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun StatusPill(status: AppStatus) {
    val color = when (status) {
        AppStatus.PUBLISHED -> StatusSuccess
        AppStatus.PENDING -> StatusWarning
        AppStatus.REJECTED, AppStatus.REMOVED -> StatusError
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.16f)
    ) {
        Text(
            text = status.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
