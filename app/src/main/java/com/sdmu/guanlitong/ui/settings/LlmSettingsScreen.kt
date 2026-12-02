package com.sdmu.guanlitong.ui.settings

import android.graphics.Paint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sdmu.guanlitong.data.llm.DeepSeekAccountApi
import com.sdmu.guanlitong.data.llm.DeepSeekAccountStore
import com.sdmu.guanlitong.data.llm.DeepSeekResult
import com.sdmu.guanlitong.data.llm.LlmBalanceApi
import com.sdmu.guanlitong.data.llm.LlmBalanceResult
import com.sdmu.guanlitong.data.llm.LlmConfig
import com.sdmu.guanlitong.data.llm.LlmConfigPolicy
import com.sdmu.guanlitong.data.llm.LlmConfigStore
import com.sdmu.guanlitong.data.llm.LlmModelCatalog
import com.sdmu.guanlitong.data.llm.LlmProviders
import com.sdmu.guanlitong.data.llm.OpenCodeUsage
import com.sdmu.guanlitong.data.llm.OpenCodeUsageApi
import com.sdmu.guanlitong.data.llm.OpenCodeUsageResult
import com.sdmu.guanlitong.data.llm.LlmUsageDay
import com.sdmu.guanlitong.data.llm.LlmUsageSourceTotal
import com.sdmu.guanlitong.data.llm.LlmUsageStats
import com.sdmu.guanlitong.data.llm.LlmUsageStore
import com.sdmu.guanlitong.data.llm.formatMoney
import com.sdmu.guanlitong.ui.navigation.Routes
import com.sdmu.guanlitong.ui.page.PageActivity
import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 「大模型 API」配置列表页：最多 5 个槽位，编辑与添加各自是独立的 PageActivity。
 *
 * 纯本地页面：不登录、不联网、不发起模型请求。
 * 从编辑页返回时 Activity 会重新 onResume，这里在 ON_RESUME 重新读一次配置，
 * 保证刚保存或删除的结果立刻反映到列表。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LlmSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = remember(context) { LlmConfigStore(context) }
    val accountStore = remember(context) { DeepSeekAccountStore(context) }
    val usageStore = remember(context) { LlmUsageStore(context) }
    val configs = remember { mutableStateListOf<LlmConfig>() }
    var usageDays by remember { mutableStateOf<List<LlmUsageDay>>(emptyList()) }
    var usageSourceTotals by remember { mutableStateOf<List<LlmUsageSourceTotal>>(emptyList()) }
    var usageDailyBySource by remember {
        mutableStateOf<Map<String, List<LlmUsageDay>>>(emptyMap())
    }
    var accountLoggedIn by remember { mutableStateOf(false) }
    var selectedConfigId by remember { mutableStateOf<String?>(null) }
    var configsVersion by remember { mutableIntStateOf(0) }
    var configBalance by remember { mutableStateOf<ConfigBalance?>(null) }
    var configBalanceLoading by remember { mutableStateOf(false) }
    var configUsage by remember { mutableStateOf<OpenCodeUsage?>(null) }
    var configUsageLoading by remember { mutableStateOf(false) }

    fun reload() {
        configs.clear()
        configs.addAll(store.load().map { it.toConfig() })
        selectedConfigId = store.selectedId()
        // 每次重新读取（首进/ON_RESUME）驱动一次选中卡片的余额刷新。
        configsVersion += 1
        accountLoggedIn = accountStore.token() != null
        usageDays = usageStore.dailyTotals(7)
        usageSourceTotals = usageStore.sourceTotals(7)
        usageDailyBySource = usageStore.dailyBySource(7)
    }

    LaunchedEffect(Unit) { reload() }

    // 编辑页是独立 Activity，返回时本页走 onResume；只靠首次 LaunchedEffect 会显示旧列表。
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) reload()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // 只对选中的 DeepSeek 配置自动查余额；重组不会重复请求，页面重进或状态变化才刷新。
    LaunchedEffect(selectedConfigId, accountLoggedIn, configsVersion) {
        val config = configs.firstOrNull { it.id == selectedConfigId }
        configBalance = null
        configBalanceLoading = false
        if (config == null || !isDeepSeekConfig(config)) return@LaunchedEffect

        configBalanceLoading = true
        val officialToken = accountStore.token()
        if (config.isDeepSeekAccount) {
            // 官方账号配置直接用其 token 查官方余额，不走 API Key 余额接口。
            val token = store.apiKeyOf(config.id) ?: officialToken
            if (token != null) {
                when (val result = DeepSeekAccountApi.balance(token)) {
                    is DeepSeekResult.Success -> {
                        val normal = result.value.preferredNormal()
                        val bonus = result.value.preferredBonus()?.amountText()
                        normal?.amountText()?.let { total ->
                            configBalance = ConfigBalance(total, bonus)
                        }
                    }
                    is DeepSeekResult.Failure -> if (result.authInvalid) {
                        accountStore.clear()
                        accountLoggedIn = false
                    }
                }
            }
        } else if (officialToken != null) {
            when (val result = DeepSeekAccountApi.balance(officialToken)) {
                is DeepSeekResult.Success -> {
                    val normal = result.value.preferredNormal()
                    val bonus = result.value.preferredBonus()?.amountText()
                    normal?.amountText()?.let { total ->
                        configBalance = ConfigBalance(total, bonus)
                    }
                }
                is DeepSeekResult.Failure -> if (result.authInvalid) {
                    accountStore.clear()
                    accountLoggedIn = false
                }
            }
        } else {
            // 官方账号未登录时回退到该配置自己的 API Key。
            val key = store.apiKeyOf(config.id)
            if (key != null) {
                when (val result = LlmBalanceApi.query(config.baseUrl, key)) {
                    is LlmBalanceResult.Success -> formatMoney(
                        result.balance.currency,
                        result.balance.total,
                    )?.let { configBalance = ConfigBalance(it) }
                    is LlmBalanceResult.Failure -> Unit
                }
            }
        }
        configBalanceLoading = false
    }

    // 选中的 OpenCode Go 配置自动查一次限额；失败静默，不影响 DeepSeek 的余额逻辑。
    LaunchedEffect(selectedConfigId, configsVersion) {
        val config = configs.firstOrNull { it.id == selectedConfigId }
        configUsage = null
        configUsageLoading = false
        if (config == null || !isOpenCodeConfig(config)) return@LaunchedEffect
        val key = store.apiKeyOf(config.id) ?: return@LaunchedEffect
        configUsageLoading = true
        when (val result = OpenCodeUsageApi.query(config.baseUrl, key)) {
            is OpenCodeUsageResult.Success -> configUsage = result.usage
            is OpenCodeUsageResult.Failure -> Unit
        }
        configUsageLoading = false
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("大模型 API") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = "最多保存 5 个模型配置，密钥只加密保存在本机。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }

            configs.forEach { config ->
                item(key = config.id) {
                    val selected = config.id == selectedConfigId
                    val deepSeek = isDeepSeekConfig(config)
                    val openCode = isOpenCodeConfig(config)
                    val selectedBalance = if (selected && deepSeek) configBalance else null
                    val balanceLine = when {
                        selected && deepSeek && configBalanceLoading -> "余额 查询中…"
                        selectedBalance != null -> buildString {
                            append("余额 ").append(selectedBalance.total)
                            selectedBalance.bonus?.let { append(" · 赠送 ").append(it) }
                        }
                        selected && openCode && configUsageLoading -> "限额 查询中…"
                        selected && openCode -> configUsage?.let(::openCodeSummaryLine)
                        else -> null
                    }
                    ConfigCard(
                        config = config,
                        selected = selected,
                        balanceText = balanceLine,
                        balanceIsError = selected && openCode &&
                            configUsage?.hasLimitedMeter == true,
                        onClick = {
                            PageActivity.start(context, Routes.llmEditorEdit(config.id))
                        },
                        onSelect = {
                            if (store.select(config.id)) selectedConfigId = config.id
                        },
                    )
                }
            }

            item {
                AddSlotCard(
                    canAdd = LlmConfigPolicy.canAdd(configs.size),
                    onClick = { PageActivity.start(context, Routes.llmEditorAdd()) },
                )
            }

            item {
                UsageStatsCard(
                    days = usageDays,
                    sourceTotals = usageSourceTotals,
                    dailyBySource = usageDailyBySource,
                )
            }
        }
    }
}

/** 折线图上的一个来源：名称、窗口合计与每日合计 token。 */
private data class SourceLine(
    val label: String,
    val input: Long,
    val output: Long,
    val daily: List<Long>,
) {
    val total: Long get() = input + output
}

/**
 * 最近 7 天用量：顶部仍是今日与合计；折线图每个来源一条线
 * （最多 5 条，超出合并为「其他」），下方是图例与按来源的明细。
 * 无记录时只显示一行空态，不画空坐标系。
 */
@Composable
private fun UsageStatsCard(
    days: List<LlmUsageDay>,
    sourceTotals: List<LlmUsageSourceTotal>,
    dailyBySource: Map<String, List<LlmUsageDay>>,
) {
    val today = days.lastOrNull()
    val totalInput = days.sumOf { it.input }
    val totalOutput = days.sumOf { it.output }
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Text(
                text = "用量统计",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "今日 输入 ${formatTokenCount(today?.input ?: 0)} / " +
                    "输出 ${formatTokenCount(today?.output ?: 0)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "近 7 天合计 输入 ${formatTokenCount(totalInput)} / " +
                    "输出 ${formatTokenCount(totalOutput)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            if (totalInput + totalOutput == 0L) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "暂无用量记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            } else {
                val palette = sourceLineColors()
                val lines = buildSourceLines(sourceTotals, dailyBySource)
                UsageLineChart(
                    days = days,
                    lines = lines,
                    colors = palette,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(168.dp),
                )
                Spacer(Modifier.height(12.dp))
                SourceLegend(lines = lines, colors = palette)
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "近 7 天按来源",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                SourceTotalList(lines = lines, colors = palette)
            }
        }
    }
}

/** 主题色系里的 5 种线色，与来源顺序一一对应；来源超过 5 个时由「其他」合并。 */
@Composable
private fun sourceLineColors(): List<Color> = listOf(
    MaterialTheme.colorScheme.primary,
    MaterialTheme.colorScheme.tertiary,
    MaterialTheme.colorScheme.secondary,
    MaterialTheme.colorScheme.error,
    MaterialTheme.colorScheme.outline,
)

/**
 * 把来源合计与每日序列整理成图上的线：最多 [maxSources] 条。
 * 超出时保留合计最高的前几条，其余（含已有的「其他」）合并成一条「其他」。
 */
private fun buildSourceLines(
    sourceTotals: List<LlmUsageSourceTotal>,
    dailyBySource: Map<String, List<LlmUsageDay>>,
    maxSources: Int = 5,
): List<SourceLine> {
    val sorted = sourceTotals.sortedWith(
        compareByDescending<LlmUsageSourceTotal> { it.total }.thenBy { it.source },
    )
    fun toLine(total: LlmUsageSourceTotal): SourceLine = SourceLine(
        label = total.source,
        input = total.input,
        output = total.output,
        daily = dailyBySource[total.source].orEmpty().map { it.total },
    )
    if (sorted.size <= maxSources) return sorted.map(::toLine)

    // 前 maxSources-1 条直接保留；若其中已有「其他」，并进下面的合并桶避免重名。
    val kept = sorted.take(maxSources - 1)
        .filterNot { it.source == LlmUsageStats.DEFAULT_SOURCE }
    val merged = sorted.filter { total ->
        total.source == LlmUsageStats.DEFAULT_SOURCE || kept.none { it === total }
    }
    val seriesLength = merged.maxOfOrNull { dailyBySource[it.source]?.size ?: 0 } ?: 0
    val mergedLine = SourceLine(
        label = LlmUsageStats.DEFAULT_SOURCE,
        input = merged.sumOf { it.input },
        output = merged.sumOf { it.output },
        daily = List(seriesLength) { index ->
            merged.sumOf { total ->
                dailyBySource[total.source]?.getOrNull(index)?.total ?: 0L
            }
        },
    )
    return kept.map(::toLine) + mergedLine
}

@Composable
private fun SourceLegend(lines: List<SourceLine>, colors: List<Color>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.indices.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { index ->
                    UsageLegendDot(
                        color = colors[index % colors.size],
                        label = lines[index].label,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** 来源明细：每行一个来源，按合计降序；最多 5 行，由 [buildSourceLines] 收敛。 */
@Composable
private fun SourceTotalList(lines: List<SourceLine>, colors: List<Color>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lines.forEachIndexed { index, line ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors[index % colors.size]),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${line.label} · 近 7 天 输入 ${formatTokenCount(line.input)} / " +
                        "输出 ${formatTokenCount(line.output)} / 合计 ${formatTokenCount(line.total)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun UsageLegendDot(color: Color, label: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 多来源折线图：横轴日期、纵轴 token；每个来源一条线，三条水平刻度（0 / 中值 / 上限）。 */
@Composable
private fun UsageLineChart(
    days: List<LlmUsageDay>,
    lines: List<SourceLine>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Canvas(modifier = modifier) {
        if (days.isEmpty()) return@Canvas
        val left = 44.dp.toPx()
        val right = 6.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = 20.dp.toPx()
        val plotWidth = (size.width - left - right).coerceAtLeast(1f)
        val plotHeight = (size.height - top - bottom).coerceAtLeast(1f)
        val maxValue = lines.flatMap { it.daily }.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        val niceMax = niceTokenMax(maxValue)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 10.sp.toPx()
            color = labelColor.toArgb()
        }
        val count = days.size
        val stepX = if (count > 1) plotWidth / (count - 1) else 0f
        fun xAt(index: Int): Float =
            if (count > 1) left + stepX * index else left + plotWidth / 2f

        fun yAt(value: Long): Float {
            val ratio = (value.toDouble() / niceMax).coerceIn(0.0, 1.0)
            return top + plotHeight * (1f - ratio.toFloat())
        }

        // 水平刻度与纵轴数值。
        for (i in 0..2) {
            val ratio = i / 2.0
            val y = top + plotHeight * (1f - ratio.toFloat())
            drawLine(
                color = gridColor,
                start = Offset(left, y),
                end = Offset(left + plotWidth, y),
                strokeWidth = 1.dp.toPx(),
            )
            val text = formatAxisValue(niceMax * ratio)
            val textWidth = labelPaint.measureText(text)
            drawContext.canvas.nativeCanvas.drawText(
                text,
                left - 6.dp.toPx() - textWidth,
                y + labelPaint.textSize / 3f,
                labelPaint,
            )
        }

        fun drawSeries(values: List<Long>, color: Color) {
            val path = Path()
            values.forEachIndexed { index, value ->
                val x = xAt(index)
                val y = yAt(value)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                ),
            )
            values.forEachIndexed { index, value ->
                drawCircle(
                    color = color,
                    radius = 2.5.dp.toPx(),
                    center = Offset(xAt(index), yAt(value)),
                )
            }
        }

        lines.forEachIndexed { index, line ->
            val values = days.indices.map { line.daily.getOrElse(it) { 0L } }
            drawSeries(values, colors[index % colors.size])
        }

        // 横轴日期：每个点正下方居中。
        val dateBaseline = size.height - 4.dp.toPx()
        days.forEachIndexed { index, day ->
            val textWidth = labelPaint.measureText(day.date)
            drawContext.canvas.nativeCanvas.drawText(
                day.date,
                (xAt(index) - textWidth / 2f).coerceAtLeast(0f),
                dateBaseline,
                labelPaint,
            )
        }
    }
}

/** 1000 以内按原值取整；更大用 k/万 缩短，图表放得下。 */
private fun formatTokenCount(value: Long): String = when {
    value >= 100_000_000 -> "${oneDecimal(value / 100_000_000.0)}亿"
    value >= 10_000 -> "${oneDecimal(value / 10_000.0)}万"
    value >= 1_000 -> "${oneDecimal(value / 1_000.0)}k"
    else -> value.toString()
}

private fun formatAxisValue(value: Double): String = when {
    value >= 100_000_000 -> "${oneDecimal(value / 100_000_000)}亿"
    value >= 10_000 -> "${oneDecimal(value / 10_000)}万"
    value >= 1_000 -> "${oneDecimal(value / 1_000)}k"
    else -> value.roundToInt().toString()
}

private fun oneDecimal(value: Double): String =
    String.format(Locale.ROOT, "%.1f", value).removeSuffix(".0")

/** 取 1/2/5×10^n 作为纵轴上限，让刻度落在整数上。 */
private fun niceTokenMax(value: Long): Long {
    if (value <= 2L) return 2L
    val magnitude = 10.0.pow(floor(log10(value.toDouble())).toInt())
    val normalized = value / magnitude
    val nice = when {
        normalized <= 1.0 -> 1.0
        normalized <= 2.0 -> 2.0
        normalized <= 5.0 -> 5.0
        else -> 10.0
    }
    return (nice * magnitude).toLong().coerceAtLeast(1L)
}


@Composable
private fun ConfigCard(
    config: LlmConfig,
    selected: Boolean,
    balanceText: String?,
    balanceIsError: Boolean = false,
    onClick: () -> Unit,
    onSelect: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        border = if (selected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 点单选圈只切选中，不进入编辑页；卡片其他区域保持原行为。
            RadioButton(selected = selected, onClick = onSelect)
            Spacer(Modifier.width(6.dp))
            ProviderMark(config.initial)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = config.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (selected) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "使用中",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = config.model.ifBlank { "未设置模型" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = configMetaLine(config),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                balanceText?.let { line ->
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (balanceIsError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * 卡片第三行的轻量元信息：脱敏密钥 · 格式 · 上下文 · 图片。
 * 保持现有三行密度，未知项不显示，不写小作文。
 */
private fun configMetaLine(config: LlmConfig): String {
    val parts = buildList {
        add(
            if (config.isDeepSeekAccount) {
                "官方账号"
            } else {
                config.apiKeyMasked.ifBlank { "未保存密钥" }
            },
        )
        add(config.apiFormat.displayName)
        // 上下文已统一为 128K，忽略旧配置里可能存过的厂商历史值。
        LlmModelCatalog.contextShort(LlmModelCatalog.DEFAULT_CONTEXT_WINDOW)?.let(::add)
        if (config.supportsVision) add("图片")
    }
    return parts.joinToString(" · ")
}

/** 选中卡片自动查询到的余额；失败时为 null，不显示红字。 */
private data class ConfigBalance(val total: String, val bonus: String? = null)

private fun isDeepSeekConfig(config: LlmConfig): Boolean =
    config.providerId == LlmProviders.DEEPSEEK_ID ||
        config.baseUrl.contains("deepseek", ignoreCase = true)

/** 预设为 OpenCode Go，或自定义地址落在 opencode.ai 上。 */
private fun isOpenCodeConfig(config: LlmConfig): Boolean =
    config.providerId == LlmProviders.OPENCODE_GO_ID ||
        OpenCodeUsageApi.isOpenCodeBaseUrl(config.baseUrl)

/** 卡片副标题：「限额 5h 4% · 周 35% · 月 33%」。 */
private fun openCodeSummaryLine(usage: OpenCodeUsage): String {
    val parts = buildList {
        usage.rolling?.let { add("5h ${it.percent}%") }
        usage.weekly?.let { add("周 ${it.percent}%") }
        usage.monthly?.let { add("月 ${it.percent}%") }
    }
    return if (parts.isEmpty()) "限额" else "限额 " + parts.joinToString(" · ")
}

/** 厂商圆形首字母标记：列表与编辑页共用。 */
@Composable
internal fun ProviderMark(initial: String, size: Dp = 46.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun AddSlotCard(canAdd: Boolean, onClick: () -> Unit) {
    val tint = if (canAdd) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.outline
    }
    val container = if (canAdd) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    Card(
        onClick = { if (canAdd) onClick() },
        enabled = canAdd,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = container,
            disabledContainerColor = container,
            disabledContentColor = tint,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (canAdd) "添加模型" else "最多保存 5 个配置",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = tint,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (canAdd) "选择厂商并填写地址、模型与密钥" else "删除一个已有配置后可再添加",
                    style = MaterialTheme.typography.bodySmall,
                    color = tint.copy(alpha = 0.8f),
                )
            }
        }
    }
}