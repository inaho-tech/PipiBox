package com.mrl.pixiv

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import jp.fanbox.client.ui.MainPage

internal val mainNavigationItems = MainPage.entries.map { it to it.label }

@Composable
internal fun MainNavigationIcon(page: MainPage, tint: Color) {
    Icon(page.icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = tint)
}

