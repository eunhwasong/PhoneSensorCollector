package com.uvr.hqs_phone

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.sync.BleScanScheduler
import com.uvr.hqs_phone.sync.DigitalUsageScheduler
import com.uvr.hqs_phone.sync.PhoneSyncScheduler
import com.uvr.hqs_phone.sync.PlaceSampleScheduler
import com.uvr.hqs_phone.sync.SensorRecoveryScheduler
import com.uvr.hqs_phone.ui.theme.HQSphoneTheme
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val BgDark       = Color(0xFF0D1117)
private val CardDark     = Color(0xFF1F2937)
private val AccentBlue   = Color(0xFF58A6FF)
private val AccentCyan   = Color(0xFF22D3EE)
private val TextPrimary  = Color(0xFFF0F6FC)
private val TextSecondary = Color(0xFF8B949E)
private val ExperimentDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

class OnboardingActivity : ComponentActivity() {

    private var advanceOnboardingStep: (() -> Unit)? = null
    private var pendingSettingsStep: Int? = null

    private val activityRecognitionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted || hasActivityRecognitionPermission()) {
            advanceOnboardingStep?.invoke()
        } else {
            Toast.makeText(
                this,
                "신체 활동 기록을 위해 신체 활동 권한을 허용해 주세요.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val callPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasPermissions(socialPermissions())) {
            advanceOnboardingStep?.invoke()
        } else {
            Toast.makeText(
                this,
                "사회적 상호작용 기록을 위해 통화 관련 권한을 허용해 주세요.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val bluetoothPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasBlePermissions()) {
            advanceOnboardingStep?.invoke()
        } else {
            Toast.makeText(
                this,
                "주변 기기 밀도 기록을 위해 Bluetooth 권한을 허용해 주세요.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val locationPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasFineLocationPermission()) {
            if (hasBackgroundLocationPermission()) {
                advanceOnboardingStep?.invoke()
            } else {
                openAppLocationSettingsForBackgroundIfNeeded()
            }
        } else {
            Toast.makeText(
                this,
                "공간 라벨 기록을 위해 '정확한 위치'와 '앱 사용 중에만 허용'을 선택해 주세요.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            HQSphoneTheme {
                // step 0 = Participant ID entry
                // step 1 = Welcome
                // step 2 = Physical (ACTIVITY_RECOGNITION)
                // step 3 = App Usage
                // step 4 = Social (call permissions)
                // step 5 = BLE proximity scan
                // step 6 = Place label
                // step 7 = Exact alarm permission
                // step 8 = Battery optimisation
                // step 9 = All set
                var step by rememberSaveable { mutableIntStateOf(0) }
                advanceOnboardingStep = { step++ }

                BackHandler {
                    if (step > 0) {
                        step--
                    } else {
                        finish()
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BgDark)
                ) {
                    AnimatedContent(
                        targetState = step,
                        transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) },
                        label = "onboarding_step"
                    ) { currentStep ->
                        if (currentStep == 0) {
                            // ── Special step: Participant ID entry ───────────────
                            ParticipantIdPage(
                                onSave = { rawId, startDate, endDate ->
                                    lifecycleScope.launch {
                                        UserPreferences.setParticipantId(applicationContext, rawId)
                                        UserPreferences.setExperimentPeriod(applicationContext, startDate, endDate)
                                        step++
                                    }
                                }
                            )
                        } else {
                            // ── Standard info / permission steps ─────────────────
                            OnboardingPage(
                                step = currentStep,
                                onBack = { step-- },
                                onNext = {
                                    when (currentStep) {
                                        1 -> step++
                                        2 -> {
                                            activityRecognitionLauncher.launch(
                                                Manifest.permission.ACTIVITY_RECOGNITION
                                            )
                                        }
                                        3 -> {
                                            if (hasUsageAccess()) {
                                                step++
                                            } else {
                                                pendingSettingsStep = 3
                                                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                            }
                                        }
                                        4 -> {
                                            callPermissionsLauncher.launch(socialPermissions())
                                        }
                                        5 -> {
                                            if (hasBlePermissions()) {
                                                step++
                                            } else {
                                                bluetoothPermissionsLauncher.launch(bluetoothPermissions())
                                            }
                                        }
                                        6 -> {
                                            locationPermissionsLauncher.launch(locationPermissions())
                                        }
                                        7 -> {
                                            if (canScheduleExactAlarms()) {
                                                step++
                                            } else {
                                                pendingSettingsStep = 7
                                                openExactAlarmSettingsIfNeeded()
                                            }
                                        }
                                        8 -> {
                                            if (isIgnoringBatteryOptimizations()) {
                                                step++
                                            } else {
                                                pendingSettingsStep = 8
                                                openBatteryOptimizationSettings()
                                            }
                                        }
                                        9 -> {
                                            lifecycleScope.launch {
                                                UserPreferences.setOnboardingDone(applicationContext)
                                                PhoneSyncScheduler.scheduleNextDailySync(applicationContext)
                                                BleScanScheduler.scheduleNextBleScan(applicationContext)
                                                PlaceSampleScheduler.scheduleNextPlaceSample(applicationContext)
                                                DigitalUsageScheduler.schedulePeriodicBackfill(applicationContext)
                                                DigitalUsageScheduler.enqueueImmediateBackfill(applicationContext)
                                                SensorRecoveryScheduler.schedulePeriodicRecovery(applicationContext)
                                                SensorRecoveryScheduler.enqueueImmediateRecovery(applicationContext)
                                                startActivity(Intent(this@OnboardingActivity, MainActivity::class.java))
                                                finish()
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }

                    // Step indicator dots (10 total)
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        repeat(10) { index ->
                            Box(
                                modifier = Modifier
                                    .size(if (step == index) 10.dp else 6.dp)
                                    .background(
                                        if (step == index) AccentCyan else TextSecondary.copy(alpha = 0.4f),
                                        CircleShape
                                    )
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val pending = pendingSettingsStep ?: return
        val completed = when (pending) {
            3 -> hasUsageAccess()
            6 -> hasBackgroundLocationPermission()
            7 -> canScheduleExactAlarms()
            8 -> isIgnoringBatteryOptimizations()
            else -> false
        }
        if (completed) {
            pendingSettingsStep = null
            advanceOnboardingStep?.invoke()
        }
    }

    private fun openExactAlarmSettingsIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (canScheduleExactAlarms()) return
        startActivity(
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:$packageName")
            }
        )
    }

    private fun openAppLocationSettingsForBackgroundIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        pendingSettingsStep = 6
        Toast.makeText(
            this,
            "애플리케이션 정보 > 권한 > 위치 > 항상 허용을 선택해 주세요.",
            Toast.LENGTH_LONG
        ).show()
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
        )
    }

    private fun openBatteryOptimizationSettings() {
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
        )
    }

    private fun bluetoothPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun hasBlePermissions(): Boolean = hasPermissions(bluetoothPermissions())

    private fun socialPermissions(): Array<String> = arrayOf(
        Manifest.permission.READ_CALL_LOG
    )

    private fun hasPermissions(permissions: Array<String>): Boolean =
        permissions.all { permission ->
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
        }

    private fun hasActivityRecognitionPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACTIVITY_RECOGNITION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    private fun hasBackgroundLocationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun canScheduleExactAlarms(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun isIgnoringBatteryOptimizations(): Boolean =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun locationPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        } else {
            arrayOf(
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }
    }
}

// ── Step 0: Participant ID Entry ──────────────────────────────────────────────

@Composable
private fun ParticipantIdPage(onSave: (String, String, String) -> Unit) {
    var inputId by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf("") }
    var endDate by remember { mutableStateOf("") }
    var activeDatePicker by remember { mutableStateOf<ExperimentDateField?>(null) }
    val isValid = inputId.trim().isNotEmpty() && inputId.trim().toIntOrNull() != null
    val isPeriodValid = UserPreferences.isValidExperimentPeriod(startDate, endDate)
    val canSave = isValid && isPeriodValid

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("📋", fontSize = 72.sp)
        Spacer(Modifier.height(32.dp))
        Text(
            "참가자 번호 입력",
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "연구자로부터 받은 참가자 번호를 입력해 주세요.",
            color = TextSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(40.dp))

        OutlinedTextField(
            value = inputId,
            onValueChange = { new ->
                // Accept only digits, max 4 characters
                if (new.all { it.isDigit() } && new.length <= 4) inputId = new
            },
            label = { Text("참가자 번호") },
            placeholder = { Text("예: 01, 12, 100") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedBorderColor = AccentCyan,
                unfocusedBorderColor = TextSecondary,
                focusedLabelColor = AccentCyan,
                unfocusedLabelColor = TextSecondary,
                cursorColor = AccentCyan
            ),
            shape = RoundedCornerShape(12.dp)
        )

        Spacer(Modifier.height(16.dp))
        ExperimentDatePickerField(
            label = "실험 시작일",
            date = startDate,
            placeholder = "날짜 선택",
            onClick = { activeDatePicker = ExperimentDateField.START }
        )

        Spacer(Modifier.height(12.dp))
        ExperimentDatePickerField(
            label = "실험 종료일",
            date = endDate,
            placeholder = if (startDate.isBlank()) "시작일 선택 후 자동 설정" else "날짜 선택",
            onClick = { activeDatePicker = ExperimentDateField.END }
        )

        // Live preview of the formatted ID
        if (isValid || startDate.isNotBlank() || endDate.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                if (isPeriodValid) {
                    "저장될 설정: P%02d · $startDate ~ $endDate".format(inputId.trim().toIntOrNull() ?: 0)
                } else {
                    "날짜는 yyyy-MM-dd 형식으로, 종료일은 시작일 이후여야 합니다."
                },
                color = if (isPeriodValid) AccentCyan else TextSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(40.dp))
        Button(
            onClick = { if (canSave) onSave(inputId.trim(), startDate.trim(), endDate.trim()) },
            enabled = canSave,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentBlue,
                disabledContainerColor = AccentBlue.copy(alpha = 0.4f)
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("저장 후 계속", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }

    val pickerTarget = activeDatePicker
    if (pickerTarget != null) {
        ExperimentDatePickerDialog(
            initialDate = when (pickerTarget) {
                ExperimentDateField.START -> startDate
                ExperimentDateField.END -> endDate.ifBlank { defaultEndDateFor(startDate) }
            },
            onDismiss = { activeDatePicker = null },
            onDateSelected = { selectedDate ->
                when (pickerTarget) {
                    ExperimentDateField.START -> {
                        startDate = selectedDate
                        endDate = defaultEndDateFor(selectedDate)
                    }
                    ExperimentDateField.END -> {
                        endDate = selectedDate
                    }
                }
                activeDatePicker = null
            }
        )
    }
}

private enum class ExperimentDateField {
    START,
    END
}

@Composable
private fun ExperimentDatePickerField(
    label: String,
    date: String,
    placeholder: String,
    onClick: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = date,
            onValueChange = {},
            readOnly = true,
            enabled = false,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                disabledTextColor = TextPrimary,
                disabledBorderColor = TextSecondary,
                disabledLabelColor = TextSecondary,
                disabledPlaceholderColor = TextSecondary,
                disabledContainerColor = Color.Transparent
            ),
            shape = RoundedCornerShape(12.dp)
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(onClick = onClick)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExperimentDatePickerDialog(
    initialDate: String,
    onDismiss: () -> Unit,
    onDateSelected: (String) -> Unit
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialDate.toUtcStartOfDayMillisOrNull()
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    datePickerState.selectedDateMillis
                        ?.toIsoDateFromUtcMillis()
                        ?.let(onDateSelected)
                },
                enabled = datePickerState.selectedDateMillis != null
            ) {
                Text("선택")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("취소")
            }
        }
    ) {
        DatePicker(state = datePickerState)
    }
}

internal fun defaultEndDateFor(startDate: String): String =
    startDate.toLocalDateOrNull()
        ?.plusDays(20)
        ?.lastWeekdayOnOrBefore()
        ?.format(ExperimentDateFormatter)
        .orEmpty()

private fun LocalDate.lastWeekdayOnOrBefore(): LocalDate =
    when (dayOfWeek) {
        DayOfWeek.SATURDAY -> minusDays(1)
        DayOfWeek.SUNDAY -> minusDays(2)
        else -> this
    }

private fun String.toLocalDateOrNull(): LocalDate? =
    runCatching { LocalDate.parse(trim(), ExperimentDateFormatter) }.getOrNull()

private fun String.toUtcStartOfDayMillisOrNull(): Long? =
    toLocalDateOrNull()
        ?.atStartOfDay(ZoneOffset.UTC)
        ?.toInstant()
        ?.toEpochMilli()

private fun Long.toIsoDateFromUtcMillis(): String =
    Instant.ofEpochMilli(this)
        .atZone(ZoneOffset.UTC)
        .toLocalDate()
        .format(ExperimentDateFormatter)

// ── Steps 1–9: Standard info / permission pages ───────────────────────────────

@Composable
private fun OnboardingPage(step: Int, onBack: () -> Unit, onNext: () -> Unit) {
    // step index 1–9 maps to pages list index 0–8
    val pages = listOf(
        OnboardingData(
            emoji = "🔬",
            title = "환영합니다!",
            description = "이 앱은 백그라운드에서 조용히 동작하며 사용자의 신체 활동과 앱 사용 기록을 수집합니다.",
            buttonText = "시작하기"
        ),
        OnboardingData(
            emoji = "🏃",
            title = "신체 활동",
            description = "걷기, 달리기, 자전거 이동, 차량 이동을 감지하기 위해 Activity Recognition API를 사용합니다. 이를 위해 신체 활동 권한이 필요합니다.",
            buttonText = "권한 허용"
        ),
        OnboardingData(
            emoji = "📱",
            title = "앱 사용 기록 접근",
            description = "어떤 앱을 얼마나 사용했는지 기록하기 위해 사용정보 접근 권한이 필요합니다. 설정 화면으로 이동하면 HQS Background를 선택하고 사용정보 접근을 허용해 주세요.",
            buttonText = "설정 열기"
        ),
        OnboardingData(
            emoji = "📞",
            title = "사회적 상호작용",
            description = "통화 시간을 기록하기 위해 통화가 끝난 뒤 통화기록을 확인합니다. 연락처 이름이나 전화번호는 저장하지 않고 익명 ID와 통화 시간만 저장하며, 음성이나 대화 내용은 수집하지 않습니다.",
            buttonText = "권한 허용"
        ),
        OnboardingData(
            emoji = "📡",
            title = "주변 기기 밀도",
            description = "하루 6회 짧은 Bluetooth 스캔으로 주변 BLE 기기 수와 신호 세기 목록을 기록합니다. 기기 이름이나 주소는 저장하지 않습니다. Bluetooth 권한을 허용해야 다음 단계로 넘어갑니다.",
            buttonText = "권한 허용"
        ),
        OnboardingData(
            emoji = "📍",
            title = "공간 라벨",
            description = "GPS 좌표 자체는 업로드하지 않고 anchor 1, anchor 2, other, unknown 같은 익명 공간 라벨로만 기록됩니다.",
            buttonText = "권한 허용"
        ),
        OnboardingData(
            emoji = "⏰",
            title = "정확한 자동 업로드",
            description = "매일 새벽 1시에 스마트폰 기록을 자동 업로드하려면 알람 및 리마인더 권한이 필요합니다. 설정 화면이 열리면 HQS Background의 정확한 알람을 허용해 주세요.",
            buttonText = "알람 권한 설정"
        ),
        OnboardingData(
            emoji = "🔋",
            title = "배터리 최적화 예외",
            description = "데이터가 안정적으로 수집되도록 배터리 최적화 예외를 허용해 주세요. 확인 창이 열리면 허용을 선택해야 다음 단계로 넘어갑니다.",
            buttonText = "최적화 예외 설정"
        ),
        OnboardingData(
            emoji = "✅",
            title = "설정 완료!",
            description = "설정이 완료되었습니다. 앱은 백그라운드에서 조용히 실행되며, 안정적인 수집을 위해 고정 알림이 표시됩니다.",
            buttonText = "수집 시작"
        )
    )

    val page = pages[step - 1]  // step 1→index 0, step 6→index 5

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp)
            .pointerInput(step) {
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        totalDrag += dragAmount
                    },
                    onDragEnd = {
                        if (kotlin.math.abs(totalDrag) > 120f) {
                            onBack()
                        }
                    }
                )
            }
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(page.emoji, fontSize = 72.sp)
            Spacer(Modifier.height(32.dp))
            Text(
                page.title, color = TextPrimary,
                fontWeight = FontWeight.Bold, fontSize = 26.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            if (step == 6) {
                PlaceLabelInstructions(page.description)
            } else {
                Text(
                    page.description, color = TextSecondary,
                    fontSize = 15.sp, lineHeight = 22.sp,
                    textAlign = TextAlign.Justify
                )
            }
            Spacer(Modifier.height(48.dp))
            Button(
                onClick = onNext,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(page.buttonText, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

private data class OnboardingData(
    val emoji: String,
    val title: String,
    val description: String,
    val buttonText: String
)

@Composable
private fun PlaceLabelInstructions(description: String) {
    val emphasis = SpanStyle(
        color = TextPrimary,
        fontWeight = FontWeight.Bold,
        textDecoration = TextDecoration.Underline
    )

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            description,
            color = TextSecondary,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Justify
        )
        Text(
            buildAnnotatedString {
                append("① 권한 화면에서 ")
                pushStyle(emphasis)
                append("정확한 위치")
                pop()
                append("와 ")
                pushStyle(emphasis)
                append("앱 사용 중에만 허용")
                pop()
                append("을 선택해 주세요.")
            },
            color = TextSecondary,
            fontSize = 15.sp,
            lineHeight = 22.sp
        )
        Text(
            buildAnnotatedString {
                append("② 애플리케이션 정보 화면이 열리면 ")
                pushStyle(emphasis)
                append("권한")
                pop()
                append(" > ")
                pushStyle(emphasis)
                append("위치")
                pop()
                append(" > ")
                pushStyle(emphasis)
                append("항상 허용")
                pop()
                append("을 선택해 주세요.")
            },
            color = TextSecondary,
            fontSize = 15.sp,
            lineHeight = 22.sp
        )
    }
}
