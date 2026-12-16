package com.nabd.habitalarm

import android.Manifest
import android.app.AlarmManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Size
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.Calendar
import java.util.concurrent.Executors

// لوحة ألوان باستيل وترابية مريحة للعين
val CreamBg = Color(0xFFF5F3EE)
val SageGreen = Color(0xFFA3B18A)
val DarkSage = Color(0xFF588157)
val Terracotta = Color(0xFFD4A373)
val DeepSlate = Color(0xFF2B2D42)
val CardWhite = Color(0xFFFFFFFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val incomingAlarmId = intent?.getIntExtra("ACTIVE_ALARM_ID", -1) ?: -1

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    NabdAppScreen(initialActiveAlarmId = incomingAlarmId)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NabdAppScreen(initialActiveAlarmId: Int) {
    val context = LocalContext.current
    var habits by remember { mutableStateOf(HabitStorage.loadHabits(context)) }
    var activeAlarmId by remember { mutableIntStateOf(initialActiveAlarmId) }
    var showAddDialog by remember { mutableStateOf(false) }

    // طلب الصلاحيات الأساسية عند فتح التطبيق
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    LaunchedEffect(Unit) {
        val perms = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!alarmManager.canScheduleExactAlarms()) {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                context.startActivity(intent)
            }
        }
    }

    // إذا كان هناك منبه نشط حالياً، نعرض شاشة التحدي الإجباري
    val activeHabit = habits.find { it.id == activeAlarmId }
    if (activeHabit != null) {
        AlarmChallengeScreen(
            habit = activeHabit,
            onDismissSuccess = {
                val stopIntent = Intent(context, WatchRingService::class.java).apply {
                    action = WatchRingService.ACTION_STOP_ALARM
                }
                context.startService(stopIntent)

                val updated = habits.map {
                    if (it.id == activeHabit.id) it.copy(isCompletedToday = true) else it
                }.toMutableList()
                habits = updated
                HabitStorage.saveHabits(context, updated)
                activeAlarmId = -1
                Toast.makeText(context, "أحسنتِ! تم إيقاف الساعة وتسجيل العادة 🎉", Toast.LENGTH_LONG).show()
            }
        )
        return
    }

    val completedCount = habits.count { it.isCompletedToday }

    Scaffold(
        containerColor = CreamBg,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        "نَبْض • العادات ومنبه الساعة",
                        fontWeight = FontWeight.Bold,
                        color = DeepSlate,
                        fontSize = 20.sp
                    )
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = CreamBg)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = DarkSage,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("عادة / منبه جديد", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            // بطاقة ملخص التقدم اليومي
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = SageGreen.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("إنجازك اليوم", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = DeepSlate)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "أتممتِ $completedCount من أصل ${habits.size} عادات",
                            fontSize = 14.sp,
                            color = DeepSlate.copy(alpha = 0.8f)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Terracotta
                    ) {
                        Text(
                            text = if (habits.isEmpty()) "0%" else "${(completedCount * 100) / habits.size}%",
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (habits.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "لا توجد عادات مضافة بعد.\nاضغطي على (+ عادة / منبه جديد) للبدء!",
                        textAlign = TextAlign.Center,
                        color = DeepSlate.copy(alpha = 0.6f),
                        fontSize = 16.sp
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 90.dp)
                ) {
                    items(habits, key = { it.id }) { habit ->
                        HabitCardItem(
                            habit = habit,
                            onToggleComplete = {
                                val updated = habits.map {
                                    if (it.id == habit.id) it.copy(isCompletedToday = !it.isCompletedToday) else it
                                }.toMutableList()
                                habits = updated
                                HabitStorage.saveHabits(context, updated)
                            },
                            onToggleAlarm = { enabled ->
                                val updated = habits.map {
                                    if (it.id == habit.id) it.copy(isEnabled = enabled) else it
                                }.toMutableList()
                                habits = updated
                                HabitStorage.saveHabits(context, updated)
                                if (enabled) {
                                    AlarmScheduler.scheduleHabit(context, habit.copy(isEnabled = true))
                                } else {
                                    AlarmScheduler.cancelHabit(context, habit.id)
                                }
                            },
                            onTestRing = {
                                val serviceIntent = Intent(context, WatchRingService::class.java).apply {
                                    putExtra(WatchRingService.EXTRA_HABIT_ID, habit.id)
                                    putExtra(WatchRingService.EXTRA_HABIT_TITLE, habit.title)
                                    putExtra(WatchRingService.EXTRA_URGENT_MODE, habit.watchUrgentMode)
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    context.startForegroundService(serviceIntent)
                                } else {
                                    context.startService(serviceIntent)
                                }
                                activeAlarmId = habit.id
                            },
                            onDelete = {
                                AlarmScheduler.cancelHabit(context, habit.id)
                                val updated = habits.filter { it.id != habit.id }.toMutableList()
                                habits = updated
                                HabitStorage.saveHabits(context, updated)
                            }
                        )
                    }
                }
            }
        }

        if (showAddDialog) {
            AddHabitDialog(
                onDismiss = { showAddDialog = false },
                onSave = { newHabit ->
                    val updated = (habits + newHabit).toMutableList()
                    habits = updated
                    HabitStorage.saveHabits(context, updated)
                    if (newHabit.isEnabled) {
                        AlarmScheduler.scheduleHabit(context, newHabit)
                    }
                    showAddDialog = false
                }
            )
        }
    }
}

@Composable
fun HabitCardItem(
    habit: HabitAlarm,
    onToggleComplete: () -> Unit,
    onToggleAlarm: (Boolean) -> Unit,
    onTestRing: () -> Unit,
    onDelete: () -> Unit
) {
    val timeText = String.format("%02d:%02d", habit.hour, habit.minute)
    val challengeLabel = if (habit.challengeType == ChallengeType.QR_CODE) "إيقاف بـ QR Code" else "إيقاف بكتابة جملة"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = habit.isCompletedToday,
                        onCheckedChange = { onToggleComplete() },
                        colors = CheckboxDefaults.colors(checkedColor = DarkSage)
                    )
                    Column {
                        Text(
                            text = habit.title,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = DeepSlate
                        )
                        Text(
                            text = "⏰ $timeText  •  $challengeLabel",
                            fontSize = 13.sp,
                            color = DeepSlate.copy(alpha = 0.65f)
                        )
                    }
                }
                Switch(
                    checked = habit.isEnabled,
                    onCheckedChange = onToggleAlarm,
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = DarkSage)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = onTestRing,
                    label = { Text("تجربة رنين الساعة الآن", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Watch, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "حذف", tint = Color(0xFFB56576))
                }
            }
        }
    }
}

@Composable
fun AddHabitDialog(
    onDismiss: () -> Unit,
    onSave: (HabitAlarm) -> Unit
) {
    val context = LocalContext.current
    val now = Calendar.getInstance()
    var title by remember { mutableStateOf("") }
    var hour by remember { mutableIntStateOf(now.get(Calendar.HOUR_OF_DAY)) }
    var minute by remember { mutableIntStateOf(now.get(Calendar.MINUTE)) }
    var selectedChallenge by remember { mutableStateOf(ChallengeType.TEXT_OR_MATH) }
    var phrase by remember { mutableStateOf("أنا ملتزمة بأهدافي اليوم") }
    var qrText by remember { mutableStateOf("NABD_WAKE_UP") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CreamBg,
        title = { Text("إضافة عادة ومنبه للساعة", fontWeight = FontWeight.Bold, color = DeepSlate) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("اسم العادة (مثال: شرب ماء / استيقاظ)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        TimePickerDialog(context, { _, h, m ->
                            hour = h
                            minute = m
                        }, hour, minute, true).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AccessTime, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(String.format("الوقت المختار: %02d:%02d", hour, minute))
                }

                Text("طريقة إيقاف الرنين من الموبايل:", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = DeepSlate)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = selectedChallenge == ChallengeType.TEXT_OR_MATH,
                        onClick = { selectedChallenge = ChallengeType.TEXT_OR_MATH }
                    )
                    Text("كتابة جملة تأكيدية", fontSize = 14.sp)
                }

                if (selectedChallenge == ChallengeType.TEXT_OR_MATH) {
                    OutlinedTextField(
                        value = phrase,
                        onValueChange = { phrase = it },
                        label = { Text("الجملة المطلوب كتابتها") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = selectedChallenge == ChallengeType.QR_CODE,
                        onClick = { selectedChallenge = ChallengeType.QR_CODE }
                    )
                    Text("مسح باركود (QR Code) بالكاميرا", fontSize = 14.sp)
                }

                if (selectedChallenge == ChallengeType.QR_CODE) {
                    OutlinedTextField(
                        value = qrText,
                        onValueChange = { qrText = it },
                        label = { Text("نص الباركود (أو اتركيه NABD_WAKE_UP)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(
                            HabitAlarm(
                                id = (System.currentTimeMillis() % 100000).toInt(),
                                title = title.trim(),
                                hour = hour,
                                minute = minute,
                                watchUrgentMode = true,
                                challengeType = selectedChallenge,
                                customQrValue = qrText.trim().ifEmpty { "NABD_WAKE_UP" },
                                challengePhrase = phrase.trim().ifEmpty { "أنا ملتزمة بأهدافي اليوم" }
                            )
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = DarkSage)
            ) {
                Text("حفظ وتفعيل")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
fun AlarmChallengeScreen(
    habit: HabitAlarm,
    onDismissSuccess: () -> Unit
) {
    var typedInput by remember { mutableStateOf("") }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = DeepSlate
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Default.NotificationsActive,
                contentDescription = null,
                tint = Terracotta,
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = habit.title,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "الساعة ستستمر في الرنين حتى تنفذي التحدي هنا",
                fontSize = 15.sp,
                color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(28.dp))

            if (habit.challengeType == ChallengeType.TEXT_OR_MATH) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CreamBg),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("اكتبي الجملة التالية بدقة لإيقاف المنبه:", fontSize = 14.sp, color = DeepSlate)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = habit.challengePhrase,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkSage
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = typedInput,
                            onValueChange = { typedInput = it },
                            placeholder = { Text("اكتبي الجملة هنا...") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                if (typedInput.trim() == habit.challengePhrase.trim()) {
                                    onDismissSuccess()
                                }
                            },
                            enabled = typedInput.trim() == habit.challengePhrase.trim(),
                            colors = ButtonDefaults.buttonColors(containerColor = DarkSage),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("إيقاف الساعة الآن", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                Text(
                    text = "وجّهي الكاميرا نحو الباركود (${habit.customQrValue})",
                    color = SageGreen,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .background(Color.Black, RoundedCornerShape(20.dp))
                ) {
                    QrScannerCameraView(
                        targetValue = habit.customQrValue,
                        onQrMatched = onDismissSuccess
                    )
                }
            }
        }
    }
}

@Composable
fun QrScannerCameraView(
    targetValue: String,
    onQrMatched: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var alreadyMatched by remember { mutableStateOf(false) }

    val hasCameraPermission = ContextCompat.checkSelfPermission(
        context, Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    if (!hasCameraPermission) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("يرجى السماح بصلاحية الكاميرا من إعدادات الهاتف", color = Color.White)
        }
        return
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)

            cameraProviderFuture.addListener({
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val scanner = BarcodeScanning.getClient()
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(1280, 720))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(Executors.newSingleThreadExecutor()) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null && !alreadyMatched) {
                        val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                        scanner.process(image)
                            .addOnSuccessListener { barcodes ->
                                for (barcode in barcodes) {
                                    val raw = barcode.rawValue ?: ""
                                    if (raw.contains(targetValue, ignoreCase = true) || targetValue == "ANY") {
                                        alreadyMatched = true
                                        onQrMatched()
                                    }
                                }
                            }
                            .addOnCompleteListener {
                                imageProxy.close()
                            }
                    } else {
                        imageProxy.close()
                    }
                }

                try {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                } catch (_: Exception) {
                }
            }, ContextCompat.getMainExecutor(ctx))

            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}
