package com.futurecoders.intellidrawsolver.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.futurecoders.intellidrawsolver.data.local.TokenManager
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
fun ServerConfigDialog(
    onDismiss: () -> Unit
) {
    var urlInput by remember { mutableStateOf(TokenManager.serverUrl) }

    val barcodeLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        if (result.contents != null) {
            urlInput = result.contents
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = "配置服务器地址")
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "请输入后端的局域网 IP 与端口\n例如: http://192.168.x.x:8081/",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        val options = ScanOptions()
                        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        options.setPrompt("请对准终端输出的二维码")
                        options.setCameraId(0) // Use a specific camera of the device
                        options.setBeepEnabled(false)
                        options.setBarcodeImageEnabled(false)
                        options.setOrientationLocked(true) // Lock orientation
                        options.setCaptureActivity(CustomScannerActivity::class.java)
                        barcodeLauncher.launch(options)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = "扫码",
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text("扫描终端二维码")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    TokenManager.serverUrl = urlInput
                    onDismiss()
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
