package com.uvr.hqs_phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.uvr.hqs_phone.data.db.BleScanEntity
import com.uvr.hqs_phone.data.db.DurationSummary
import com.uvr.hqs_phone.data.db.LifelogEntity
import com.uvr.hqs_phone.data.db.PlaceSampleEntity
import com.uvr.hqs_phone.util.KstTimeUtils

// ── Colour tokens ──────────────────────────────────────────────────────────
private val BgDark = Color(0xFF0D1117)
private val SurfaceDark = Color(0xFF161B22)
private val CardDark = Color(0xFF1F2937)
private val AccentPhysical = Color(0xFF22D3EE)   // cyan
private val AccentDigital = Color(0xFFA78BFA)    // purple
private val AccentSocial = Color(0xFF34D399)     // emerald
private val AccentLocation = Color(0xFFFBBF24)   // amber
private val TextPrimary = Color(0xFFF0F6FC)
private val TextSecondary = Color(0xFF8B949E)

@Composable
fun MainScreen(
    onNavigateToSettings: () -> Unit,
    vm: MainViewModel = viewModel()
) {
    val physicalEvents by vm.physicalEvents.collectAsStateWithLifecycle()
    val digitalEvents by vm.digitalEvents.collectAsStateWithLifecycle()
    val physicalSummary by vm.physicalSummary.collectAsStateWithLifecycle()
    val digitalSummary by vm.digitalSummary.collectAsStateWithLifecycle()
    val socialEvents by vm.socialEvents.collectAsStateWithLifecycle()
    val bleScans by vm.bleScans.collectAsStateWithLifecycle()
    val placeSamples by vm.placeSamples.collectAsStateWithLifecycle()
    val socialTotalDurationMs by vm.socialTotalDurationMs.collectAsStateWithLifecycle()
    val selectedDate by vm.selectedDate.collectAsStateWithLifecycle()
    val canGoNextDate by vm.canGoNextDate.collectAsStateWithLifecycle()
    val isRefreshing by vm.isRefreshing.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabTitles = listOf("🏃\nPhysical", "📱\nDigital", "📞\nSocial", "📍\nLocation")

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBarRow(
                date = selectedDate,
                canGoNextDate = canGoNextDate,
                onPreviousDate = vm::showPreviousDate,
                onNextDate = vm::showNextDate,
                onSettings = onNavigateToSettings
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .pointerInput(canGoNextDate) {
                    var totalDrag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { totalDrag = 0f },
                        onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                        onDragEnd = {
                            if (totalDrag > 120f) {
                                vm.showPreviousDate()
                            } else if (totalDrag < -120f && canGoNextDate) {
                                vm.showNextDate()
                            }
                        }
                    )
                }
        ) {
            // ── Tab row ──────────────────────────────────────────────────
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = SurfaceDark,
                contentColor = TextPrimary,
                indicator = { tabPositions ->
                    val accent = when (selectedTab) {
                        0 -> AccentPhysical
                        1 -> AccentDigital
                        2 -> AccentSocial
                        else -> AccentLocation
                    }
                    Box(
                        Modifier
                            .tabIndicatorOffset(tabPositions[selectedTab])
                            .height(3.dp)
                            .background(accent, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                    )
                }
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                title,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2
                            )
                        },
                        selectedContentColor = when (index) {
                            0 -> AccentPhysical
                            1 -> AccentDigital
                            2 -> AccentSocial
                            else -> AccentLocation
                        },
                        unselectedContentColor = TextSecondary
                    )
                }
            }

            // ── Content ───────────────────────────────────────────────────
            RefreshableTabContent(
                isRefreshing = isRefreshing,
                onRefresh = vm::refreshCurrentTab,
                modifier = Modifier.fillMaxSize()
            ) {
                when (selectedTab) {
                    0 -> PhysicalTab(
                        summary = physicalSummary,
                        events = physicalEvents,
                        onDeleteEvent = vm::deleteLifelogRecord
                    )
                    1 -> DigitalTab(
                        summary = digitalSummary,
                        events = digitalEvents,
                        onDeleteEvent = vm::deleteLifelogRecord
                    )
                    2 -> SocialTab(
                        totalDurationMs = socialTotalDurationMs,
                        events = socialEvents,
                        bleScans = bleScans,
                        onDeleteCall = vm::deleteLifelogRecord,
                        onDeleteBle = vm::deleteBleScan
                    )
                    else -> LocationTab(samples = placeSamples, onDeleteSample = vm::deletePlaceSample)
                }
            }
        }
    }
}

@Composable
private fun RefreshableTabContent(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val refreshThresholdPx = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }
    var pullDistance by remember { mutableFloatStateOf(0f) }
    val latestOnRefresh by rememberUpdatedState(onRefresh)

    val nestedScrollConnection = remember(isRefreshing, refreshThresholdPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (!isRefreshing && source == NestedScrollSource.UserInput && available.y > 0f) {
                    pullDistance = (pullDistance + available.y).coerceAtMost(refreshThresholdPx * 1.5f)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!isRefreshing && pullDistance >= refreshThresholdPx) {
                    latestOnRefresh()
                }
                pullDistance = 0f
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                pullDistance = 0f
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = modifier
            .nestedScroll(nestedScrollConnection)
    ) {
        content()
        if (isRefreshing || pullDistance > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
                    .size(32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = TextSecondary,
                    strokeWidth = 2.dp
                )
            }
        }
    }
}

@Composable
private fun TopAppBarRow(
    date: String,
    canGoNextDate: Boolean,
    onPreviousDate: () -> Unit,
    onNextDate: () -> Unit,
    onSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("HQS Background", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onPreviousDate,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous date",
                        tint = TextSecondary
                    )
                }
                Text(
                    date,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = onNextDate,
                    enabled = canGoNextDate,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next date",
                        tint = if (canGoNextDate) TextSecondary else TextSecondary.copy(alpha = 0.35f)
                    )
                }
            }
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = TextSecondary)
        }
    }
}

// ── Physical Tab ──────────────────────────────────────────────────────────

@Composable
private fun PhysicalTab(
    summary: List<DurationSummary>,
    events: List<LifelogEntity>,
    onDeleteEvent: (Long) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { PhysicalSummaryCard(summary) }
        if (events.isEmpty()) {
            item { EmptyState("No physical activity logged for this date") }
        } else {
            items(events, key = { it.id }) { event ->
                PhysicalEventCard(event, onDelete = { onDeleteEvent(event.id) })
            }
        }
    }
}

@Composable
private fun PhysicalSummaryCard(summary: List<DurationSummary>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                "Today's Activity",
                color = AccentPhysical,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Spacer(Modifier.height(12.dp))
            if (summary.isEmpty()) {
                Text("No data yet", color = TextSecondary, fontSize = 14.sp)
            } else {
                summary.forEach { s ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            s.name.replace("_", " ").lowercase()
                                .replaceFirstChar { it.uppercase() },
                            color = TextPrimary, fontSize = 14.sp
                        )
                        Text(
                            KstTimeUtils.formatDurationMs(s.totalDuration),
                            color = AccentPhysical, fontWeight = FontWeight.SemiBold, fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhysicalEventCard(event: LifelogEntity, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentPhysical.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(activityEmoji(event.name), fontSize = 20.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    event.name.replace("_", " "),
                    color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp
                )
                Text(
                    "${KstTimeUtils.formatEpochToTime(event.startTime)}  →  " +
                            KstTimeUtils.formatEpochToTime(event.endTime),
                    color = TextSecondary, fontSize = 12.sp
                )
            }
            RecordTrailingAction(
                text = KstTimeUtils.formatDurationMs(event.duration),
                color = AccentPhysical,
                onDelete = onDelete
            )
        }
    }
}

private fun activityEmoji(name: String) = when (name) {
    "WALKING" -> "🚶"
    "RUNNING" -> "🏃"
    "ON_BICYCLE" -> "🚴"
    "IN_VEHICLE" -> "🚗"
    else -> "⚡"
}

// ── Digital Tab ───────────────────────────────────────────────────────────

@Composable
private fun DigitalTab(
    summary: List<DurationSummary>,
    events: List<LifelogEntity>,
    onDeleteEvent: (Long) -> Unit
) {
    val totalScreenTime = summary.sumOf { it.totalDuration }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { DigitalSummaryCard(totalScreenTime, summary.take(5)) }
        if (events.isEmpty()) {
            item { EmptyState("No app usage logged for this date") }
        } else {
            items(events, key = { it.id }) { event ->
                DigitalEventCard(event, onDelete = { onDeleteEvent(event.id) })
            }
        }
    }
}

@Composable
private fun DigitalSummaryCard(totalMs: Long, topApps: List<DurationSummary>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text("Screen Time Today", color = AccentDigital, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                KstTimeUtils.formatDurationMs(totalMs),
                color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 28.sp
            )
            if (topApps.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Top Categories", color = TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                topApps.forEach { s ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(s.name, color = TextPrimary, fontSize = 13.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            KstTimeUtils.formatDurationMs(s.totalDuration),
                            color = AccentDigital, fontWeight = FontWeight.SemiBold, fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DigitalEventCard(event: LifelogEntity, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentDigital.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text("📱", fontSize = 20.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(event.name, color = TextPrimary, fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${KstTimeUtils.formatEpochToTime(event.startTime)}  →  " +
                            KstTimeUtils.formatEpochToTime(event.endTime),
                    color = TextSecondary, fontSize = 12.sp
                )
            }
            RecordTrailingAction(
                text = KstTimeUtils.formatDurationMs(event.duration),
                color = AccentDigital,
                onDelete = onDelete
            )
        }
    }
}

@Composable
private fun EmptyState(message: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(48.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(message, color = TextSecondary, fontSize = 14.sp)
    }
}

// ── Social Tab ────────────────────────────────────────────────────────────

@Composable
private fun SocialTab(
    totalDurationMs: Long,
    events: List<LifelogEntity>,
    bleScans: List<BleScanEntity>,
    onDeleteCall: (Long) -> Unit,
    onDeleteBle: (Long) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SocialSummaryCard(totalDurationMs) }
        item { SectionHeader("Calls") }
        if (events.isEmpty()) {
            item { EmptyState("No calls logged for this date") }
        } else {
            items(events, key = { it.id }) { event ->
                SocialEventCard(event, onDelete = { onDeleteCall(event.id) })
            }
        }
        item { SectionHeader("Nearby Devices") }
        if (bleScans.isEmpty()) {
            item { EmptyState("No BLE proximity scans logged for this date") }
        } else {
            items(bleScans, key = { "ble-${it.id}" }) { scan ->
                BleScanCard(scan, onDelete = { onDeleteBle(scan.id) })
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        color = TextSecondary,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
    )
}

@Composable
private fun SocialSummaryCard(totalDurationMs: Long) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                "Social Interactions Today",
                color = AccentSocial,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Total Call Duration",
                color = TextSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                formatCallDurationHhMmSs(totalDurationMs),
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp
            )
        }
    }
}

@Composable
private fun SocialEventCard(event: LifelogEntity, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentSocial.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Phone,
                    contentDescription = "Call",
                    tint = AccentSocial,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    listOf(event.name, event.socialDirection)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${KstTimeUtils.formatEpochToTime(event.startTime)}  →  " +
                            KstTimeUtils.formatEpochToTime(event.endTime),
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
            RecordTrailingAction(
                text = KstTimeUtils.formatDurationMs(event.duration),
                color = AccentSocial,
                onDelete = onDelete
            )
        }
    }
}

@Composable
private fun BleScanCard(scan: BleScanEntity, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentSocial.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text("📡", fontSize = 20.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val rssiBands = scan.rssiBandCounts()
                Text(
                    if (scan.scanSuccess) "${rssiBands.total} BLE signal(s)" else "Scan failed",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    if (scan.scanSuccess) {
                        ">=-50 ${rssiBands.geMinus50} · -60s ${rssiBands.minus60ToMinus51} · -70s ${rssiBands.minus70ToMinus61} · -80s ${rssiBands.minus80ToMinus71}"
                    } else {
                        scan.failureReason.ifBlank { "unknown reason" }
                    },
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            RecordTrailingAction(
                text = KstTimeUtils.formatEpochToTime(scan.timestamp),
                color = AccentSocial,
                onDelete = onDelete
            )
        }
    }
}

// ── Location Tab ─────────────────────────────────────────────────────────

@Composable
private fun LocationTab(samples: List<PlaceSampleEntity>, onDeleteSample: (Long) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { LocationSummaryCard(samples) }
        if (samples.isEmpty()) {
            item { EmptyState("No location labels logged for this date") }
        } else {
            items(samples, key = { it.id }) { sample ->
                PlaceSampleCard(sample, onDelete = { onDeleteSample(sample.id) })
            }
        }
    }
}

@Composable
private fun LocationSummaryCard(samples: List<PlaceSampleEntity>) {
    val latest = samples.firstOrNull()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text("Location Labels Today", color = AccentLocation, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(4.dp))
            Text("Samples", color = TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                samples.size.toString(),
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp
            )
            if (latest != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Latest: ${displayPlaceLabel(latest.placeLabel)} · ${KstTimeUtils.formatEpochToTime(latest.timestamp)}",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PlaceSampleCard(sample: PlaceSampleEntity, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentLocation.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(placeEmoji(sample.placeLabel), fontSize = 20.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    displayPlaceLabel(sample.placeLabel),
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            RecordTrailingAction(
                text = KstTimeUtils.formatEpochToTime(sample.timestamp),
                color = AccentLocation,
                onDelete = onDelete
            )
        }
    }
}

private fun placeEmoji(label: String): String = when (label) {
    "unknown" -> "?"
    "other" -> "📍"
    else -> "📍"
}

private fun displayPlaceLabel(label: String): String {
    return when {
        label.startsWith("anchor_") -> label.replace("_", " ")
        label == "home_like" || label == "office" -> "legacy anchor"
        else -> label
    }
}

@Composable
private fun RecordTrailingAction(
    text: String,
    color: Color,
    onDelete: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "Delete record",
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Formats duration as HH:mm:ss (always shows hours for call total). */
private fun formatCallDurationHhMmSs(durationMs: Long): String {
    val totalSec = durationMs / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return "%02d:%02d:%02d".format(h, m, s)
}

