package com.delfan.tv.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.delfan.tv.R
import com.delfan.tv.ui.theme.DelfanPalette

@Composable
fun DelfanSplashScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DelfanPalette.Background),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_delfan_logo),
            contentDescription = null,
            modifier = Modifier.size(96.dp),
        )
        androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp))
        androidx.compose.material3.Text(
            text = "Nexa",
            style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
        )
        androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp))
        CircularProgressIndicator(
            modifier = Modifier.size(40.dp),
            color = DelfanPalette.Accent,
            strokeWidth = 3.dp,
        )
    }
}