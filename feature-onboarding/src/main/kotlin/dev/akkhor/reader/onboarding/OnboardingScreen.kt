package dev.akkhor.reader.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.R as DesignR

/**
 * Onboarding (O02 to O05) arrives in A2. A1 placeholder: the mark on the
 * ground, as the welcome screen opens.
 */
@Composable
fun OnboardingScreen(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(AkTheme.colors.bg), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(DesignR.drawable.akkhor_mark),
            contentDescription = null,
            modifier = Modifier.size(112.dp).clip(RoundedCornerShape(29.dp)),
        )
    }
}
