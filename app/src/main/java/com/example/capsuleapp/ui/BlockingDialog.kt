package com.example.capsuleapp.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
fun BlockingDialog(visible: Boolean, text: String = "확인 중입니다…") {
    if (!visible) return
    Dialog(onDismissRequest = {}) {
        Surface(tonalElevation = 4.dp, shape = MaterialTheme.shapes.medium) {
            Text(
                text = text,
                modifier = Modifier.padding(24.dp),
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}
