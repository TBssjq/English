package com.ssjq.english.ui.localai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.ssjq.english.ai.LocalModelSpec
import com.ssjq.english.ai.ModelTransfer
import com.ssjq.english.ai.formatBytes
import com.ssjq.english.ai.formatSpeed
import com.ssjq.english.ui.common.LiquidGlassDialog

/**
 * 首次启动时的模型下载提示。
 *
 * 权重不进 APK，装好应用后本地还没有权重，这里先说明体积与网络建议，
 * 由用户决定什么时候下载。下载本身挂在应用作用域上，
 * 收起弹窗后仍在继续，界面上的进度来自同一份状态。
 */
@Composable
fun ModelOnboardingDialog(
    backdrop: Backdrop,
    transfer: ModelTransfer,
    onStartDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val running = transfer as? ModelTransfer.Running

    LiquidGlassDialog(backdrop = backdrop, onDismissRequest = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.SmartToy,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "需要下载离线模型",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "本地 AI 助手需要约 ${formatBytes(LocalModelSpec.EXPECTED_BYTES)} 的模型文件，" +
                "建议连接 Wi-Fi 后下载。下载在后台进行，期间照常背单词、查词，退出页面也不会中断；" +
                "中途失败或关闭应用，会从中断的位置继续。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (running != null) {
            Spacer(Modifier.height(14.dp))
            if (running.progress.totalKnown) {
                LinearProgressIndicator(
                    progress = { running.progress.fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (running.progress.totalKnown) {
                        "${running.progress.percent}% · " +
                            "${formatBytes(running.progress.downloadedBytes)} / " +
                            formatBytes(running.progress.totalBytes)
                    } else {
                        formatBytes(running.progress.downloadedBytes)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    formatSpeed(running.progress.bytesPerSecond),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        val failed = transfer as? ModelTransfer.Failed
        if (failed != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                failed.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            if (failed.partialBytes > 0L) {
                Text(
                    "已保留 ${formatBytes(failed.partialBytes)}，继续下载不会从头开始。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDismiss) {
                Text(if (running != null) "后台下载" else "稍后再说")
            }
            if (running == null) {
                TextButton(onClick = onStartDownload) {
                    Text(if (failed != null) "继续下载" else "开始下载")
                }
            }
        }

        if (running == null) {
            Text(
                "也可以填入自己服务器或 CDN 的直链，在本地 AI 助手页面更换下载源。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
