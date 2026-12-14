package com.smartledger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartledger.service.ListenerRecovery
import com.smartledger.ui.theme.SmartLedgerColors

@Composable
fun ListenerPausedBody() {
    Column {
        Text(
            text = ListenerRecovery.keepTogether(ListenerRecovery.DISCONNECT_LEAD),
            style = MaterialTheme.typography.bodyMedium,
            color = SmartLedgerColors.fg,
            lineHeight = 22.sp,
        )
        Spacer(Modifier.size(16.dp))
        ListenerRecovery.DISCONNECT_STEPS.forEachIndexed { index, (action, detail) ->
            if (index > 0) Spacer(Modifier.size(12.dp))
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(SmartLedgerColors.accentDim),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${index + 1}",
                        color = SmartLedgerColors.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = ListenerRecovery.keepTogether(action),
                        color = SmartLedgerColors.fg,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 22.sp,
                    )
                    Text(
                        text = ListenerRecovery.keepTogether(detail),
                        color = SmartLedgerColors.fgSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
    }
}
