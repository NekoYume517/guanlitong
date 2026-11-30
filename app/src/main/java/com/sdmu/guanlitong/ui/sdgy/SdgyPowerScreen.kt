package com.sdmu.guanlitong.ui.sdgy

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sdmu.guanlitong.data.sdgy.SdgyPowerApi
import com.sdmu.guanlitong.data.sdgy.SdgyPowerInsights
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val POWER_PREFS = "sdgy_power"

private data class PowerSelection(
    val building: SdgyPowerApi.Building? = null,
    val floor: Int = -1,
    val room: SdgyPowerApi.Room? = null,
)

/** 宿舍用电：余额、表状态、真实日用量与费用，以及基于已有样本的余额估算。 */
@Composable
fun SdgyPowerScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(POWER_PREFS, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    var buildings by remember { mutableStateOf<List<SdgyPowerApi.Building>>(emptyList()) }
    var selection by remember {
        mutableStateOf(
            prefs.getString("b_id", null)?.let { id ->
                PowerSelection(
                    building = SdgyPowerApi.Building(
                        id = id,
                        name = prefs.getString("b_name", "").orEmpty(),
                        floorFrom = prefs.getInt("b_from", 1),
                        floorTo = prefs.getInt("b_to", 5),
                    ),
                    floor = prefs.getInt("floor", -1),
                    room = prefs.getString("r_id", null)?.let { rid ->
                        SdgyPowerApi.Room(rid, prefs.getString("r_name", "").orEmpty())
                    },
                )
            } ?: PowerSelection()
        )
    }
    var rooms by remember { mutableStateOf<List<SdgyPowerApi.Room>>(emptyList()) }
    var meter by remember { mutableStateOf<SdgyPowerApi.Meter?>(null) }
    var usage by remember { mutableStateOf<SdgyPowerApi.Usage?>(null) }
    var daily by remember { mutableStateOf<List<SdgyPowerApi.DayUsage>>(emptyList()) }
    var dailyError by remember { mutableStateOf<String?>(null) }
    var loadedAt by remember { mutableStateOf<Long?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var pickerStep by remember { mutableStateOf<String?>(null) }

    fun save(sel: PowerSelection) {
        prefs.edit()
            .putString("b_id", sel.building?.id)
            .putString("b_name", sel.building?.name)
            .putInt("b_from", sel.building?.floorFrom ?: 1)
            .putInt("b_to", sel.building?.floorTo ?: 5)
            .putInt("floor", sel.floor)
            .putString("r_id", sel.room?.id)
            .putString("r_name", sel.room?.name)
            .apply()
    }

    LaunchedEffect(Unit) {
        val list = withContext(Dispatchers.IO) {
            val area = SdgyPowerApi.areas().firstOrNull() ?: return@withContext emptyList()
            SdgyPowerApi.buildings(area.id)
        }
        buildings = list
        if (list.isEmpty()) error = "楼栋列表没加载出来"
    }

    LaunchedEffect(selection.room, tick) {
        val room = selection.room ?: return@LaunchedEffect
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            val meters = SdgyPowerApi.meters(room.id)
            val m = meters.firstOrNull { it.type.contains("电") } ?: meters.firstOrNull()
            val u = m?.let { SdgyPowerApi.usage(it.id) }
            val d = m?.let { SdgyPowerApi.dailyUsage(it.id, SdgyPowerInsights.REQUESTED_DAYS) }.orEmpty()
            val dError = SdgyPowerApi.lastErr.takeIf { it.isNotBlank() }
            val timestamp = System.currentTimeMillis()
            PowerQuery(m, u, SdgyPowerInsights.normalizeDaily(d), dError, timestamp)
        }
        meter = result.meter
        usage = result.usage
        daily = result.daily
        dailyError = result.dailyError
        loadedAt = result.loadedAt
        when {
            result.meter == null -> error = "没有找到这个房间的电表"
            result.usage == null -> error = "用电数据没加载出来"
        }
        loading = false
    }

    SdgyScaffold(
        title = "宿舍用电",
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(onClick = { tick++ }, enabled = !loading) {
                Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "宿舍",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            if (selection.building == null) "未选择"
                            else "${selection.building!!.name}" +
                                (if (selection.floor > 0) " ${selection.floor}层" else "") +
                                (selection.room?.let { " · ${it.name}室" } ?: ""),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    TextButton(onClick = { pickerStep = "building" }) {
                        Text(if (selection.building == null) "选择" else "更换")
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            when {
                selection.room == null -> PowerMessage(
                    text = error ?: "请选择宿舍房间",
                    isError = error != null,
                    action = "选择楼栋",
                    onAction = { pickerStep = "building" },
                )

                loading -> PowerLoading()
                error != null -> PowerMessage(error!!, isError = true, onAction = { tick++ })
                usage != null -> PowerContent(usage!!, meter, daily, dailyError, loadedAt)
            }
        }
    }

    when (pickerStep) {
        "building" -> PickerDialog(
            title = "选择楼栋",
            options = buildings.map { it.id to it.name },
            onClose = { pickerStep = null },
            onPick = { id, _ ->
                val b = buildings.firstOrNull { it.id == id }
                if (b != null) {
                    selection = PowerSelection(building = b)
                    save(selection)
                    pickerStep = "floor"
                }
            },
        )

        "floor" -> {
            val b = selection.building
            if (b == null) pickerStep = null else PickerDialog(
                title = "选择楼层 · ${b.name}",
                options = (b.floorFrom..b.floorTo).map { it.toString() to "${it}层" },
                onClose = { pickerStep = null },
                onPick = { v, _ ->
                    val floor = v.toIntOrNull() ?: return@PickerDialog
                    selection = selection.copy(floor = floor, room = null)
                    save(selection)
                    scope.launch {
                        rooms = withContext(Dispatchers.IO) { SdgyPowerApi.rooms(b.id, floor) }
                        if (rooms.isEmpty()) {
                            error = "这个楼层没有房间"
                            pickerStep = null
                        } else {
                            pickerStep = "room"
                        }
                    }
                },
            )
        }

        "room" -> PickerDialog(
            title = "选择房间 · ${selection.floor}层",
            options = rooms.map { it.id to "${it.name}室" },
            onClose = { pickerStep = null },
            onPick = { id, _ ->
                val room = rooms.firstOrNull { it.id == id } ?: return@PickerDialog
                selection = selection.copy(room = room)
                save(selection)
                pickerStep = null
            },
        )

        else -> Unit
    }
}

private data class PowerQuery(
    val meter: SdgyPowerApi.Meter?,
    val usage: SdgyPowerApi.Usage?,
    val daily: List<SdgyPowerApi.DayUsage>,
    val dailyError: String?,
    val loadedAt: Long,
)

@Composable
private fun PowerContent(
    usage: SdgyPowerApi.Usage,
    meter: SdgyPowerApi.Meter?,
    daily: List<SdgyPowerApi.DayUsage>,
    dailyError: String?,
    loadedAt: Long?,
) {
    val balance = usage.remain.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                "剩余${if (usage.unit.contains("元")) "金额" else "电量"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    balance?.let(SdgyPowerInsights::formatNumber) ?: usage.remain.ifBlank { "—" },
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    " ${usage.unit.ifBlank { "—" }}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "电表读数 ${usage.total.ifBlank { "—" }}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
            )
            Text(
                "抄表时间 ${usage.readTime.ifBlank { "—" }}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
            )
            loadedAt?.let {
                Text(
                    "本次查询 ${formatQueryTime(it)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth()) {
        PowerInfoCard("电表状态", usage.state, Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        PowerInfoCard("供电开关", usage.valve, Modifier.weight(1f))
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth()) {
        PowerInfoCard("电表类型", meter?.name.orEmpty(), Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        PowerInfoCard("表号", meter?.id.orEmpty(), Modifier.weight(1f))
    }
    Spacer(Modifier.height(20.dp))
    PowerForecastCard(usage, daily)
    Spacer(Modifier.height(20.dp))
    PowerTrendCard(daily, dailyError)
}

@Composable
private fun PowerForecastCard(usage: SdgyPowerApi.Usage, daily: List<SdgyPowerApi.DayUsage>) {
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val forecast = remember(usage, daily, now) {
        SdgyPowerInsights.forecast(usage.remain, usage.unit, daily, now, zone)
    }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("余额估算", style = MaterialTheme.typography.titleMedium)
            when {
                forecast.overall != null -> {
                    Text(
                        "按近 30 天查询样本，预计还可用 ${forecast.overall.toInt()} 天",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    forecast.exhaustedDate?.let {
                        Text(
                            "预计于 ${it.monthValue}月${it.dayOfMonth}日耗尽",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val moneyBasis = forecast.basis.contains("费用")
                    SdgyKeyValueRow(
                        if (moneyBasis) "近 7 个费用样本（不含今日）" else "近 7 个有效用量样本（不含今日）",
                        forecast.recent?.let { "预计 ${it.toInt()} 天" } ?: "暂不估算",
                    )
                    SdgyKeyValueRow(
                        if (moneyBasis) {
                            "全部 ${forecast.overallSamples} 个有效费用样本"
                        } else {
                            "全部 ${forecast.overallSamples} 个有效用量样本"
                        },
                        "预计 ${forecast.overall.toInt()} 天",
                    )
                }
                else -> Text(
                    if (forecast.basis.isNotBlank() &&
                        forecast.recentSamples < SdgyPowerInsights.RECENT_SAMPLE_DAYS
                    ) {
                        "暂无可靠预测"
                    } else {
                        "暂无可估算的数据"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                when {
                    forecast.basis.isBlank() -> "余额单位无法与日用量或费用对应，不估算可用天数。"
                    forecast.recentSamples < SdgyPowerInsights.RECENT_SAMPLE_DAYS ->
                        if (forecast.basis.contains("费用")) {
                            "至少需要 7 个有费用的有效日样本，当前仅 ${forecast.recentSamples} 个，不补造历史。"
                        } else {
                            "至少需要 7 个完整有效用量日样本，当前仅 ${forecast.recentSamples} 个，不补造历史。"
                        }
                    forecast.overall == null -> "有效样本的${forecast.basis}为零，暂不估算。"
                    else -> "按${forecast.basis}平均估算，仅供参考；充值、用电变化和接口缺报都会影响结果。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PowerTrendCard(daily: List<SdgyPowerApi.DayUsage>, dailyError: String?) {
    val summary = remember(daily) { SdgyPowerInsights.summary(daily) }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("用量与费用", style = MaterialTheme.typography.titleMedium)
            Text(
                "最近 ${SdgyPowerInsights.REQUESTED_DAYS} 天 · ${daily.size} 个有效日样本",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            if (summary == null) {
                Text(
                    if (dailyError == null) "接口暂未返回日用量记录。"
                    else "日用量暂时没加载出来，请稍后重试。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    PowerMetric("日均用量", "${SdgyPowerInsights.formatNumber(summary.averageUsage ?: 0.0)} ${summary.unit}")
                }
                Column(Modifier.weight(1f)) {
                    PowerMetric("日均费用", summary.averageCost?.let {
                        "${SdgyPowerInsights.formatNumber(it)} 元"
                    } ?: "—")
                }
            }
            Text(
                "${summary.dateRange} · 合计 ${SdgyPowerInsights.formatNumber(summary.usageSum)} ${summary.unit} / " +
                    (summary.costSum?.let { "${SdgyPowerInsights.formatNumber(it)} 元" } ?: "费用缺失"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            UsageChart(daily, summary.unit)
            Spacer(Modifier.height(16.dp))
            Text("每日记录", style = MaterialTheme.typography.titleSmall)
            Text(
                "当天可能尚未结算，不计入近 7 天估算。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            daily.asReversed().forEach { day ->
                val usageValue = day.value.toDoubleOrNull()?.let(SdgyPowerInsights::formatNumber) ?: "—"
                val costValue = day.money.toDoubleOrNull()?.let(SdgyPowerInsights::formatNumber) ?: "—"
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(SdgyPowerInsights.shortDate(day.date), Modifier.weight(0.8f), style = MaterialTheme.typography.bodySmall)
                    Text("$usageValue ${day.unit}", Modifier.weight(1.2f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall)
                    Text("$costValue 元", Modifier.weight(0.8f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun PowerMetric(label: String, value: String) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

/** 真实日用量折线；完整日期、数值和费用保留在下方每日记录中。 */
@Composable
private fun UsageChart(days: List<SdgyPowerApi.DayUsage>, unit: String) {
    val values = days.mapNotNull { it.value.toDoubleOrNull()?.takeIf(Double::isFinite) }
    if (values.size < 2) {
        Text("至少需要 2 个有效日样本才能绘制趋势。", style = MaterialTheme.typography.bodySmall)
        return
    }
    val accent = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val maxValue = values.max().coerceAtLeast(0.001)
    val description = days.joinToString("；") {
        "${it.date} ${it.value} ${it.unit}，${it.money.ifBlank { "无费用数据" }} 元"
    }
    Column {
        Text("最高 ${SdgyPowerInsights.formatNumber(maxValue)} $unit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(
            Modifier.fillMaxWidth().height(144.dp).padding(vertical = 12.dp)
                .semantics { contentDescription = description },
        ) {
            drawLine(grid, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
            drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            val stepX = size.width / (values.lastIndex)
            val points = values.mapIndexed { index, value ->
                Offset(index * stepX, size.height * (1f - (value / maxValue * 0.92f).toFloat()))
            }
            for (index in 1 until points.size) {
                drawLine(accent, points[index - 1], points[index], 2.dp.toPx())
            }
            points.forEach { drawCircle(accent, 2.5.dp.toPx(), it) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(days.first(), days[days.size / 2], days.last()).distinctBy { it.date }.forEach {
                Text(SdgyPowerInsights.shortDate(it.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0 $unit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("每日用量", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun formatQueryTime(time: Long): String = DateTimeFormatter.ofPattern("M月d日 HH:mm")
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time))

@Composable
private fun PowerLoading() {
    Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            Spacer(Modifier.height(10.dp))
            Text("正在查询用电…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PowerMessage(
    text: String,
    isError: Boolean,
    action: String = "重试",
    onAction: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun PowerInfoCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value.ifBlank { "—" }, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

@Composable
private fun PickerDialog(
    title: String,
    options: List<Pair<String, String>>,
    onClose: () -> Unit,
    onPick: (String, String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            if (options.isEmpty()) {
                Text("暂无可选项", style = MaterialTheme.typography.bodySmall)
            } else {
                Column(Modifier.height((options.size.coerceAtMost(7) * 48).dp).verticalScroll(rememberScrollState())) {
                    options.forEach { (id, name) ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(id, name) }.padding(vertical = 12.dp)) {
                            Text(name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("取消") } },
    )
}
