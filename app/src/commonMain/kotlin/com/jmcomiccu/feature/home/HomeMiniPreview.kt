package com.jmcomiccu.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmcomiccu.R
import com.zeroui.kit.components.Text

private val MiniShape = RoundedCornerShape(4.dp)
private val MiniGap = 5.dp

/** Home page thumbnail for the theme preview: section titles above rows of covers. */
@Composable
internal fun HomeMiniPreview(cardColor: Color, textColor: Color, modifier: Modifier = Modifier) {
    val label = textColor.copy(alpha = 0.3f)
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(start = 10.dp, end = 10.dp, top = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
            )
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .padding(start = 5.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(textColor.copy(alpha = 0.55f)),
            )
        }
        repeat(3) {
            MiniBar(label, 26.dp, Modifier.padding(start = 10.dp, top = 6.dp, bottom = 5.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(MiniGap),
            ) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(3f / 4f)
                            .clip(MiniShape)
                            .background(cardColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniBar(color: Color, width: Dp, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(color),
    )
}
