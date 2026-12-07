package com.moneymind.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Wallet
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import com.moneymind.app.ui.theme.*

enum class NavigationTab(val title: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    ANALYSIS("Analysis", Icons.Default.PieChart),
    TRANSACTIONS("Manage Tx", Icons.Default.ReceiptLong),
    BUDGET("Budget", Icons.Default.Wallet),
    AI_INSIGHT("AI", Icons.Default.AutoAwesome),
    PROFILE("Profile", Icons.Default.Person),
    ALERTS("Alerts", Icons.Default.Notifications)
}

@Composable
fun MoneyMindBottomBar(
    currentTab: NavigationTab,
    onTabSelected: (NavigationTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val bottomBarTabs = listOf(
        NavigationTab.HOME,
        NavigationTab.ANALYSIS,
        NavigationTab.TRANSACTIONS,
        NavigationTab.BUDGET,
        NavigationTab.AI_INSIGHT
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceGlass)
                .border(1.dp, CardBorder, RoundedCornerShape(24.dp))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            bottomBarTabs.forEach { tab ->
                val selected = tab == currentTab
                val isCenterTab = tab == NavigationTab.TRANSACTIONS

                val contentColor = when {
                    isCenterTab -> DeepNavy
                    selected -> GoldLight
                    else -> TextMuted
                }

                val itemModifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .let { base ->
                        when {
                            isCenterTab -> base.background(
                                Brush.linearGradient(listOf(GoldLight, AccentGold))
                            )
                            selected -> base.background(AccentGold.copy(alpha = 0.16f))
                            else -> base
                        }
                    }
                    .clickable { onTabSelected(tab) }

                Column(
                    modifier = itemModifier,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.title,
                        tint = contentColor,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = tab.title,
                        color = contentColor,
                        fontSize = 10.sp,
                        fontWeight = if (selected || isCenterTab) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Reusable avatar composable: shows photo if available, otherwise gradient initials. */
@Composable
fun ProfileAvatar(
    profilePictureBase64: String?,
    initials: String,
    size: Int,
    isSelected: Boolean = false,
    borderWidth: Int = 2
) {
    val borderColor = if (isSelected) GoldLight else CardBorder
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .border(borderWidth.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (!profilePictureBase64.isNullOrBlank()) {
            val bitmap = decodeBase64ToBitmap(profilePictureBase64)
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = "Profile Picture",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                InitialsCircle(initials = initials, size = size)
            }
        } else {
            InitialsCircle(initials = initials, size = size)
        }
    }
}

@Composable
private fun InitialsCircle(initials: String, size: Int) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(listOf(AccentGold, AccentBlue)),
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials.take(2),
            fontSize = (size * 0.38f).sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White
        )
    }
}

fun decodeBase64ToBitmap(base64: String): ImageBitmap? {
    return try {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}
