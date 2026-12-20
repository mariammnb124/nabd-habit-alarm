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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.Calendar
import java.util.concurrent.Executors

val CreamBg = Color(0xFFF5F3EE)
val SageGreen = Color(0xFFA3B18A)
val DarkSage = Color(0xFF588157)
val Terracotta = Color(0xFFD4A373)
val DeepSlate = Color(0xFF2B2D42)
val CardWhite = Color(0xFFFFFFFF)
val SoftRed = Color(0xFFB56576)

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
    var selectedTab by remember { mutableIntStateOf(0) } // 0: اليوم, 1: أسبوعي, 2: شهري
    val todayKey = DateUtils.todayKey()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    LaunchedEffect(Unit) {
        val perms = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())

        // إعادة تسجيل كل المنبهات مع كل فتح للتطبيق: لو الموبايل اترسترت وإذاعة
        // إعادة التشغيل متوصلتش، أول ما التطبيق يتفتح المنبهات بترجع تاني.
        AlarmScheduler.rescheduleAll(context)

        // بنسأل عن إذن المنبهات الدقيقة مرة واحدة بس، وبعد كده التنبيه فوق بيوضح الحالة.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !AlarmPermission.canScheduleExactAlarms(context)) {
            val prefs = context.getSharedPreferences("nabd_permissions", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("asked_exact_alarm", false)) {
                prefs.edit().putBoolean("asked_exact_alarm", true).apply()
                AlarmPermission.openExactAlarmSettings(context)
            }
        }
    }

    // حالة أذونات المنبه، بتتحدث كل مرة التطبيق يرجع للمقدمة (بعد ما المستخدمة تخرج من الإعدادات)
    var exactAlarmAllowed by remember { mutableStateOf(AlarmPermission.canScheduleExactAlarms(context)) }
    var fullScreenAllowed by remember { mutableStateOf(AlarmPermission.canUseFullScreenIntent(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exactAlarmAllowed = AlarmPermission.canScheduleExactAlarms(context)
                fullScreenAllowed = AlarmPermission.canUseFullScreenIntent(context)
                // المهام اللي بتتحفظ من شاشة المشاركة لازم تظهر فوراً من غير ما التطبيق يتقفل ويتفتح
                habits = HabitStorage.loadHabits(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val activeHabit = habits.find { it.id == activeAlarmId }
    if (activeHabit != null) {
        AlarmChallengeScreen(
            habit = activeHabit,
            onDismissSuccess = { isEmergency ->
                val stopIntent = Intent(context, WatchRingService::class.java).apply {
                    action = WatchRingService.ACTION_STOP_ALARM
                }
                context.startService(stopIntent)

                if (!isEmergency) {
                    val updated = habits.map {
                        if (it.id == activeHabit.id) {
                            val newSet = it.completedDates.toMutableSet().apply { add(todayKey) }
                            it.copy(completedDates = newSet)
                        } else it
                    }.toMutableList()
                    habits = updated
                    HabitStorage.saveHabits(context, updated)
                    Toast.makeText(context, "أحسنتِ! تم إيقاف الساعة وتسجيل العادة 🎉", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(context, "تم استخدام إيقاف الطوارئ.", Toast.LENGTH_LONG).show()
                }
                activeAlarmId = -1
            }
        )
        return
    }

    val completedTodayCount = habits.count { it.completedDates.contains(todayKey) }

    Scaffold(
        containerColor = CreamBg,
        topBar = {
            Column(modifier = Modifier.background(CreamBg)) {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            "نَبْض • العادات ومنبه الساعة",
                            fontWeight = FontWeight.Bold,
                            color = DeepSlate,
                            fontSize = 19.sp
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = CreamBg)
                )
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = CreamBg,
                    contentColor = DarkSage
                ) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("اليوم") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("أسبوعي") })
                    Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("شهري") })
                }
            }
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { showAddDialog = true },
                    containerColor = DarkSage,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("إضافة عادة", fontWeight = FontWeight.Bold) }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (!exactAlarmAllowed || !fullScreenAllowed) {
                AlarmPermissionNotice(
                    exactAlarmAllowed = exactAlarmAllowed,
                    fullScreenAllowed = fullScreenAllowed,
                    onFixExactAlarm = { AlarmPermission.openExactAlarmSettings(context) },
                    onFixFullScreen = { AlarmPermission.openFullScreenIntentSettings(context) }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
            when (selectedTab) {
                0 -> TodayTabContent(
                    habits = habits,
                    todayKey = todayKey,
                    completedTodayCount = completedTodayCount,
                    onToggleComplete = { habit ->
                        val updated = habits.map {
                            if (it.id == habit.id) {
                                val newSet = it.completedDates.toMutableSet()
                                if (newSet.contains(todayKey)) newSet.remove(todayKey) else newSet.add(todayKey)
                                it.copy(completedDates = newSet)
                            } else it
                        }.toMutableList()
                        habits = updated
                        HabitStorage.saveHabits(context, updated)
                    },
                    onToggleAlarm = { habit, enabled ->
                        val updated = habits.map {
                            if (it.id == habit.id) it.copy(isEnabled = enabled) else it
                        }.toMutableList()
                        habits = updated
                        HabitStorage.saveHabits(context, updated)
                        if (enabled && habit.hasAlarm) {
                            AlarmScheduler.scheduleHabit(context, habit.copy(isEnabled = true))
                            AlarmPermission.warnIfInexact(context)
                        } else {
                            AlarmScheduler.cancelHabit(context, habit.id)
                        }
                    },
                    onTestRing = { habit ->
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
                    onDelete = { habit ->
                        AlarmScheduler.cancelHabit(context, habit.id)
                        val updated = habits.filter { it.id != habit.id }.toMutableList()
                        habits = updated
                        HabitStorage.saveHabits(context, updated)
                    }
                )
                1 -> WeeklyOverviewTab(habits = habits)
                2 -> MonthlyOverviewTab(habits = habits)
            }
        }

        if (showAddDialog) {
            AddHabitDialog(
                onDismiss = { showAddDialog = false },
                onSave = { newHabit ->
                    val updated = (habits + newHabit).toMutableList()
                    habits = updated
                    HabitStorage.saveHabits(context, updated)
                    if (newHabit.hasAlarm && newHabit.isEnabled) {
                        AlarmScheduler.scheduleHabit(context, newHabit)
                        AlarmPermission.warnIfInexact(context)
                    }
                    showAddDialog = false
                }
            )
        }
    }
}

@Composable
fun AlarmPermissionNotice(
    exactAlarmAllowed: Boolean,
    fullScreenAllowed: Boolean,
    onFixExactAlarm: () -> Unit,
    onFixFullScreen: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Terracotta.copy(alpha = 0.18f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (!exactAlarmAllowed) {
                Text(
                    text = "المنبه مش هيشتغل في وقته بالظبط",
                    fontWeight = FontWeight.Bold,
                    color = DeepSlate,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "إذن «المنبهات والتذكيرات» مقفول، فالمنبه بيتسجل بشكل تقريبي وممكن يتأخر دقايق. لو حابة يشتغل في الثانية بالظبط، فعّليه من الإعدادات.",
                    color = DeepSlate.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
                TextButton(onClick = onFixExactAlarm, contentPadding = PaddingValues(0.dp)) {
                    Text("فتح إعدادات المنبهات", color = DarkSage, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            if (!fullScreenAllowed) {
                Text(
                    text = "المنبه مش هيفتح الشاشة لوحده",
                    fontWeight = FontWeight.Bold,
                    color = DeepSlate,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "إشعار المنبه مش مسموح يظهر فوق شاشة القفل، فهييجي كإشعار عادي بدل ما يفتح الشاشة. تقدري تسمحي بيه من الإعدادات.",
                    color = DeepSlate.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
                TextButton(onClick = onFixFullScreen, contentPadding = PaddingValues(0.dp)) {
                    Text("فتح إعدادات الشاشة الكاملة", color = DarkSage, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun TodayTabContent(
    habits: List<HabitAlarm>,
    todayKey: String,
    completedTodayCount: Int,
    onToggleComplete: (HabitAlarm) -> Unit,
    onToggleAlarm: (HabitAlarm, Boolean) -> Unit,
    onTestRing: (HabitAlarm) -> Unit,
    onDelete: (HabitAlarm) -> Unit
) {
    val context = LocalContext.current
    val remainingEmergency = HabitStorage.getRemainingEmergencyUses(context)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SageGreen.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("إنجازك اليوم", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DeepSlate)
                Text(
                    "أتممتِ $completedTodayCount من ${habits.size} عادات  •  الطوارئ المتبقي: $remainingEmergency",
                    fontSize = 13.sp,
                    color = DeepSlate.copy(alpha = 0.8f)
                )
            }
            Surface(shape = RoundedCornerShape(14.dp), color = Terracotta) {
                Text(
                    text = if (habits.isEmpty()) "0%" else "${(completedTodayCount * 100) / habits.size}%",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    if (habits.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "لا توجد عادات بعد.\nاضغطي (+ إضافة عادة) للبدء!",
                textAlign = TextAlign.Center,
                color = DeepSlate.copy(alpha = 0.6f),
                fontSize = 16.sp
            )
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 90.dp)
        ) {
            items(habits, key = { it.id }) { habit ->
                HabitCardItem(
                    habit = habit,
                    isDoneToday = habit.completedDates.contains(todayKey),
                    onToggleComplete = { onToggleComplete(habit) },
                    onToggleAlarm = { onToggleAlarm(habit, it) },
                    onTestRing = { onTestRing(habit) },
                    onDelete = { onDelete(habit) }
                )
            }
        }
    }
}

@Composable
fun WeeklyOverviewTab(habits: List<HabitAlarm>) {
    val weekDays = remember { DateUtils.getLast7DaysKeys() }

    if (habits.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("أضيفي عادات لمتابعة تقدمك الأسبوعي.", color = DeepSlate.copy(alpha = 0.6f))
        }
        return
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(habits, key = { it.id }) { habit ->
            val doneCount = weekDays.count { habit.completedDates.contains(it.first) }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(habit.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = DeepSlate)
                        Text("$doneCount / 7 أيام", color = DarkSage, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        weekDays.forEach { (dateKey, dayLabel) ->
                            val isDone = habit.completedDates.contains(dateKey)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(if (isDone) DarkSage else CreamBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isDone) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(dayLabel, fontSize = 11.sp, color = DeepSlate.copy(alpha = 0.7f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MonthlyOverviewTab(habits: List<HabitAlarm>) {
    val monthDays = remember { DateUtils.getCurrentMonthDaysKeys() }
    val totalDays = monthDays.size

    if (habits.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("أضيفي عادات لمتابعة تقدمك الشهري.", color = DeepSlate.copy(alpha = 0.6f))
        }
        return
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(habits, key = { it.id }) { habit ->
            val doneCount = monthDays.count { habit.completedDates.contains(it) }
            val progress = if (totalDays > 0) doneCount.toFloat() / totalDays.toFloat() else 0f

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(habit.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = DeepSlate)
                        Text("${(progress * 100).toInt()}%", color = Terracotta, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = progress,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        color = DarkSage,
                        trackColor = CreamBg
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "أنجزتِ $doneCount يوم من أصل $totalDays يوم هذا الشهر",
                        fontSize = 13.sp,
                        color = DeepSlate.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

@Composable
fun HabitCardItem(
    habit: HabitAlarm,
    isDoneToday: Boolean,
    onToggleComplete: () -> Unit,
    onToggleAlarm: (Boolean) -> Unit,
    onTestRing: () -> Unit,
    onDelete: () -> Unit
) {
    val subtitleText = if (habit.hasAlarm) {
        val timeText = String.format("%02d:%02d", habit.hour, habit.minute)
        val challengeLabel = if (habit.challengeType == ChallengeType.QR_CODE) "QR Code" else "جملة تأكيدية"
        "⏰ $timeText  •  $challengeLabel"
    } else {
        "📝 متتبع عادة فقط (بدون منبه)"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = isDoneToday,
                        onCheckedChange = { onToggleComplete() },
                        colors = CheckboxDefaults.colors(checkedColor = DarkSage)
                    )
                    Column {
                        Text(habit.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DeepSlate)
                        Text(subtitleText, fontSize = 12.sp, color = DeepSlate.copy(alpha = 0.65f))
                    }
                }
                if (habit.hasAlarm) {
                    Switch(
                        checked = habit.isEnabled,
                        onCheckedChange = onToggleAlarm,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = DarkSage)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (habit.hasAlarm) {
                    AssistChip(
                        onClick = onTestRing,
                        label = { Text("تجربة الرنين", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Watch, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "حذف", tint = SoftRed)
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
    var hasAlarm by remember { mutableStateOf(true) }
    var hour by remember { mutableIntStateOf(now.get(Calendar.HOUR_OF_DAY)) }
    var minute by remember { mutableIntStateOf(now.get(Calendar.MINUTE)) }
    var selectedChallenge by remember { mutableStateOf(ChallengeType.TEXT_OR_MATH) }
    var phrase by remember { mutableStateOf("أنا ملتزمة بأهدافي اليوم") }
    var qrText by remember { mutableStateOf("NABD_WAKE_UP") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CreamBg,
        title = { Text("إضافة عادة جديدة", fontWeight = FontWeight.Bold, color = DeepSlate) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("اسم العادة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("تفعيل منبه للساعة؟", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = DeepSlate)
                    Switch(checked = hasAlarm, onCheckedChange = { hasAlarm = it })
                }

                if (hasAlarm) {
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
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(String.format("الوقت: %02d:%02d", hour, minute))
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = selectedChallenge == ChallengeType.TEXT_OR_MATH,
                            onClick = { selectedChallenge = ChallengeType.TEXT_OR_MATH }
                        )
                        Text("كتابة جملة تأكيدية", fontSize = 13.sp)
                    }
                    if (selectedChallenge == ChallengeType.TEXT_OR_MATH) {
                        OutlinedTextField(
                            value = phrase,
                            onValueChange = { phrase = it },
                            label = { Text("الجملة المطلوبة") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = selectedChallenge == ChallengeType.QR_CODE,
                            onClick = { selectedChallenge = ChallengeType.QR_CODE }
                        )
                        Text("مسح باركود QR Code", fontSize = 13.sp)
                    }
                    if (selectedChallenge == ChallengeType.QR_CODE) {
                        OutlinedTextField(
                            value = qrText,
                            onValueChange = { qrText = it },
                            label = { Text("نص الباركود") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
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
                                hasAlarm = hasAlarm,
                                hour = hour,
                                minute = minute,
                                isEnabled = hasAlarm,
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
                Text("حفظ")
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
    onDismissSuccess: (isEmergency: Boolean) -> Unit
) {
    val context = LocalContext.current
    var typedInput by remember { mutableStateOf("") }
    var remainingEmergency by remember { mutableIntStateOf(HabitStorage.getRemainingEmergencyUses(context)) }
    var showEmergencyConfirm by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize(), color = DeepSlate) {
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
                modifier = Modifier.size(60.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(habit.title, fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "الساعة ستستمر في الرنين حتى تنفذي التحدي هنا",
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(22.dp))

            if (habit.challengeType == ChallengeType.TEXT_OR_MATH) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CreamBg),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("اكتبي الجملة التالية بدقة:", fontSize = 14.sp, color = DeepSlate)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(habit.challengePhrase, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkSage)
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = typedInput,
                            onValueChange = { typedInput = it },
                            placeholder = { Text("اكتبي الجملة هنا...") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                if (typedInput.trim() == habit.challengePhrase.trim()) {
                                    onDismissSuccess(false)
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
                    "وجّهي الكاميرا نحو الباركود (${habit.customQrValue})",
                    color = SageGreen,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(270.dp)
                        .background(Color.Black, RoundedCornerShape(20.dp))
                ) {
                    QrScannerCameraView(
                        targetValue = habit.customQrValue,
                        onQrMatched = { onDismissSuccess(false) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // زر إيقاف الطوارئ بحد أقصى شهري
            OutlinedButton(
                onClick = {
                    if (remainingEmergency > 0) {
                        showEmergencyConfirm = true
                    } else {
                        Toast.makeText(context, "استنفدتِ الحد الأقصى لإيقاف الطوارئ هذا الشهر!", Toast.LENGTH_SHORT).show()
                    }
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = if (remainingEmergency > 0) Terracotta else Color.Gray),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("إيقاف طوارئ (متبقي $remainingEmergency من ${HabitStorage.MAX_EMERGENCY_PER_MONTH} هذا الشهر)")
            }
        }

        if (showEmergencyConfirm) {
            AlertDialog(
                onDismissRequest = { showEmergencyConfirm = false },
                title = { Text("تأكيد إيقاف الطوارئ") },
                text = { Text("سيتم خصم مرة واحدة من رصيد الطوارئ الشهري (${remainingEmergency} متبقي). هل أنتِ متأكدة؟") },
                confirmButton = {
                    Button(
                        onClick = {
                            if (HabitStorage.consumeEmergencyUse(context)) {
                                remainingEmergency = HabitStorage.getRemainingEmergencyUses(context)
                                showEmergencyConfirm = false
                                onDismissSuccess(true)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SoftRed)
                    ) { Text("نعم، إيقاف") }
                },
                dismissButton = {
                    TextButton(onClick = { showEmergencyConfirm = false }) { Text("تراجع") }
                }
            )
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
