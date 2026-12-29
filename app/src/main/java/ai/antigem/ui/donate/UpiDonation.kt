package ai.antigem.ui.donate

import ai.antigem.R
import ai.antigem.i18n.L
import ai.antigem.ui.components.rememberFilePickerLauncher
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.SettingsCorner
import ai.antigem.ui.settings.search.searchableSetting
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DonationQr(val image: Bitmap?, val payment: Uri?)

// Keep the bundled QR, saved JPEG and app handoff on the same recipient. Never launch
// arbitrary QR content or carry over an amount. The donor chooses it in their UPI app.
private fun readDonationQr(context: Context): DonationQr {
    val options = BitmapFactory.Options().apply { inSampleSize = 2 }
    val image = BitmapFactory.decodeResource(context.resources, R.drawable.upi_donation, options)
        ?: return DonationQr(null, null)
    val pixels = IntArray(image.width * image.height)
    image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
    val source = RGBLuminanceSource(image.width, image.height, pixels)
    val code = try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text
    } catch (_: ReaderException) {
        return DonationQr(image, null)
    }
    val uri = Uri.parse(code)
    if (uri.scheme != "upi" || uri.authority != "pay") return DonationQr(image, null)
    val address = uri.getQueryParameter("pa")
    val name = uri.getQueryParameter("pn")
    if (address.isNullOrBlank() || name.isNullOrBlank()) return DonationQr(image, null)
    val payment = Uri.Builder().scheme("upi").authority("pay")
        .appendQueryParameter("pa", address)
        .appendQueryParameter("pn", name)
        .appendQueryParameter("cu", "INR")
        .build()
    return DonationQr(image, payment)
}

private fun openUpi(context: Context, payment: Uri): Boolean = try {
    // Let Android resolve the user's handler without enumerating installed apps.
    context.startActivity(Intent(Intent.ACTION_VIEW, payment))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

@Composable
internal fun UpiDonationDialog(onDismiss: () -> Unit, onDone: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val qr by produceState<DonationQr?>(null, context) {
        value = withContext(Dispatchers.IO) { readDonationQr(context) }
    }
    var launchFailed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val save = rememberFilePickerLauncher(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        if (uri == null) return@rememberFilePickerLauncher
        saving = true
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.resources.openRawResource(R.drawable.upi_donation).use { input ->
                        context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                            input.copyTo(output)
                        } != null
                    }
                }.getOrDefault(false)
            }
            saving = false
            val message = if (saved) L.donate.upi.saved else L.components.imageDownloadHelper.failedToSaveImage
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    val upi = L.donate.upi
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(SettingsCorner),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(upi.title) },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Mount the search targets at their final positions, after the image has a size.
                val loaded = qr
                if (loaded == null) {
                    CircularProgressIndicator()
                    return@Column
                }
                val payment = loaded.payment
                val image = loaded.image
                Text(if (image == null) L.components.markdown.failedToLoadImage else upi.instructions)
                Button(
                    onClick = { if (payment != null) launchFailed = !openUpi(context, payment) },
                    enabled = payment != null,
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.DONATE,
                        L.donate.upi.openApp, keywords = "india pay donation phonepe gpay paytm")
                ) { Text(upi.openApp, textAlign = TextAlign.Center) }
                if (launchFailed || (image != null && payment == null)) {
                    Text(upi.unavailable, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error)
                }
                if (image != null) {
                    Image(image.asImageBitmap(), upi.qrDescription,
                        Modifier.widthIn(max = 232.dp).fillMaxWidth().aspectRatio(image.width.toFloat() / image.height))
                }
                OutlinedButton(
                    onClick = { save.launch("AntiGem-UPI.jpg") },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.DONATE,
                        L.donate.upi.saveQr, keywords = "upi india download donation image")
                ) { Text(if (saving) L.common.saving else upi.saveQr, textAlign = TextAlign.Center) }
            }
        },
        confirmButton = { TextButton(onClick = onDone ?: onDismiss) { Text(L.common.done) } },
        dismissButton = {
            if (onDone != null) TextButton(onClick = onDismiss) { Text(L.common.back) }
        }
    )
}
