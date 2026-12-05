package dev.gnacho.netgrip.ui.login

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
actual fun QrScanButton(onScanned: (String) -> Unit, modifier: Modifier) {
    val launcher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.trim()?.takeIf { it.isNotEmpty() }?.let(onScanned)
    }
    OutlinedButton(
        onClick = {
            launcher.launch(
                ScanOptions()
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt("Escanea el QR del router")
                    .setBeepEnabled(false)
                    .setOrientationLocked(false),
            )
        },
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
    ) {
        Icon(
            painterResource(android.R.drawable.ic_menu_camera),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text("Escanear QR")
    }
}
