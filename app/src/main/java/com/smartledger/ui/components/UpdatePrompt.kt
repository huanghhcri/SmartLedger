package com.smartledger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartledger.ui.theme.SmartLedgerColors

/**
 * 发现新版本时的说明。只有落后很多个版本时才显示强烈建议。
 */
@Composable
fun UpdatePromptContent(
    currentVersion: String,
    latestVersion: String,
    releaseNotes: String,
    stronglyRecommend: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (stronglyRecommend) {
            RecommendBanner(currentVersion, latestVersion)
        }
        Text(
            releaseNotes.ifBlank { "有新版本可用。" },
            style = MaterialTheme.typography.bodyMedium,
            color = SmartLedgerColors.fgSecondary
        )
    }
}

@Composable
private fun RecommendBanner(currentVersion: String, latestVersion: String) {
    Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(SmartLedgerColors.expense.copy(alpha = 0.12f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = SmartLedgerColors.expense,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "当前版本较低，\n强烈建议更新",
                    color = SmartLedgerColors.expense,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
                Text(
                    "当前 $currentVersion  ·  最新 $latestVersion",
                    color = SmartLedgerColors.fgSecondary,
                    fontSize = 12.sp
                )
            }
        }
}
