package com.sdmu.guanlitong.ui.rating

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.rating.RatingRepository
import com.sdmu.guanlitong.data.rating.RatingSummary
import com.sdmu.guanlitong.data.rating.ScoreBucket
import com.sdmu.guanlitong.ui.components.CenteredLoading
import com.sdmu.guanlitong.ui.components.CenteredMessage
import com.sdmu.guanlitong.ui.format.formatMonthDayTime
import java.util.Locale

/**
 * 课程评价详情：平均分、分数分布曲线、大家常选的词条、匿名留言。
 * 右上角可直接进「我的评价」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RatingCourseDetailScreen(
    courseKey: String,
    onBack: () -> Unit,
    onOpenMyRatings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { RatingRepository(context) }
    var summary by remember { mutableStateOf<RatingSummary?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(courseKey, reload) {
        if (!repository.configured) {
            loading = false
            error = "评价服务未配置"
            return@LaunchedEffect
        }
        loading = true
        error = null
        runCatching { repository.courseDetail(courseKey) }
            .onSuccess { summary = it }
            .onFailure { error = it.message ?: "暂时取不到评价，稍后再试" }
        loading = false
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        summary?.courseName?.ifBlank { "课程评价" } ?: "课程评价",
                        maxLines = 1,
                    )
                },
                subtitle = {
                    val teacher = summary?.teacherName.orEmpty()
                    if (teacher.isNotBlank()) Text(teacher)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = onOpenMyRatings) { Text("我的评价") }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        when {
            loading -> CenteredLoading(Modifier.fillMaxSize().padding(padding))
            error != null -> CenteredMessage(
                text = error.orEmpty(),
                modifier = Modifier.fillMaxSize().padding(padding),
                onRetry = { reload++ },
            )
            summary == null -> Unit
            else -> {
                val data = summary!!
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 32.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                data.courseName.ifBlank { "未命名课程" },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (data.teacherName.isNotBlank()) {
                                Text(
                                    data.teacherName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    item { ScoreCard(data) }

                    if (data.distribution.any { it.count > 0 }) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "分数分布",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                DistributionChart(data.distribution)
                            }
                        }
                    }

                    if (data.tags.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "大家常选的词条",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    data.tags.forEach { tag ->
                                        Surface(
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                        ) {
                                            Text(
                                                "${tag.label} · ${tag.count}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(
                                                    horizontal = 16.dp,
                                                    vertical = 8.dp,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "大家的留言",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            when {
                                data.comments.isNotEmpty() -> data.comments.forEach { comment ->
                                    CommentRow(comment.comment, comment.createdAt)
                                }
                                !data.sampleSufficient -> Text(
                                    "样本足够后显示留言",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                                else -> Text(
                                    "还没有留言",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreCard(data: RatingSummary) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val average = data.averageScore
            val displayed = if (data.sampleSufficient && data.score != null) {
                data.score
            } else {
                average
            }
            Text(
                if (displayed != null) {
                    String.format(Locale.US, "平均分 %.1f", displayed)
                } else {
                    "暂无评价"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                buildString {
                    append("${data.n} 人评价")
                    if (!data.sampleSufficient && data.n > 0) {
                        append(" · 样本不足，仅供参考")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
private fun DistributionChart(buckets: List<ScoreBucket>) {
    val maxCount = buckets.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    val lineColor = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(120.dp),
        ) {
            if (buckets.isEmpty()) return@Canvas
            val count = buckets.size
            val top = size.height * 0.12f
            val bottom = size.height * 0.86f
            val step = if (count > 1) size.width / (count - 1) else size.width
            val points = buckets.mapIndexed { index, bucket ->
                val x = if (count == 1) size.width / 2 else index * step
                val ratio = bucket.count.toFloat() / maxCount
                Offset(x, bottom - ratio * (bottom - top))
            }
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(path, color = lineColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            points.forEach { point ->
                drawCircle(color = lineColor, radius = 4.dp.toPx(), center = point)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            buckets.forEach { bucket ->
                Text(
                    bucket.label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            buckets.forEach { bucket ->
                Text(
                    "${bucket.count}人",
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

@Composable
private fun CommentRow(comment: String, createdAt: Long) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(comment, style = MaterialTheme.typography.bodyMedium)
        if (createdAt > 0L) {
            Text(
                formatMonthDayTime(createdAt * 1000),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        HorizontalDivider(
            Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}
