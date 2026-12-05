package com.smartring.app.migrate

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.smartring.app.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class MigrateViewModel @Inject constructor(val migrator: PhoneMigrator) : ViewModel()

/**
 * Settings -> "Move to a new phone". Step 1 on the old phone sends one file through the system share
 * sheet (Bluetooth, Quick Share, WhatsApp, Drive...); step 2 on the new phone picks it. Nothing is
 * sent unless the person chooses where, and no new permission is needed.
 */
@Composable
fun MigrateCard(vm: MigrateViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().take(MigrationJson.MAX_BYTES + 1).toByteArray().toString(Charsets.UTF_8) } }.getOrNull()
            }
            val r = runCatching { vm.migrator.receive(raw) }.getOrNull()
            msg = if (r == null) ctx.getString(R.string.migrate_bad_file) else ctx.getString(R.string.migrate_received, r.alarms, r.templates)
        }
    }

    fun send() {
        scope.launch {
            msg = try {
                val file = withContext(Dispatchers.IO) { vm.migrator.export() }
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                val i = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_SUBJECT, ctx.getString(R.string.migrate_subject)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                i.clipData = ClipData.newRawUri(file.name, uri)
                ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                null
            } catch (e: ActivityNotFoundException) { ctx.getString(R.string.migrate_no_app) }
            catch (e: Exception) { ctx.getString(R.string.migrate_failed) }
        }
    }

    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.migrate_hint), style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { send() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.migrate_send)) }
        OutlinedButton(onClick = { picker.launch(arrayOf("application/json", "text/*", "*/*")) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.migrate_receive)) }
        msg?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}
