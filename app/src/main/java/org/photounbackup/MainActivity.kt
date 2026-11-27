package org.photounbackup

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

private data class Media(val uri: Uri, val name: String, val mime: String, val path: String, val size: Long) {
    val video get() = mime.startsWith("video/")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface { Screen(this) } } }
    }
}

private fun localFolderPath(uri: Uri): String? {
    if (uri.authority != "com.android.externalstorage.documents") return null
    val id = DocumentsContract.getTreeDocumentId(uri)
    val path = id.substringAfter(':', "").trim('/')
    if (path.isEmpty() || path.substringBefore('/').equals("DCIM", ignoreCase = true)) return null
    return path
}

private fun scan(context: Context): List<Media> {
    val result = mutableListOf<Media>()
    val columns = arrayOf("_id", "_display_name", "mime_type", "relative_path", "_size")
    for (base in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)) {
        context.contentResolver.query(base, columns, null, null, "date_added DESC")?.use { c ->
            while (c.moveToNext()) {
                val path = c.getString(3) ?: ""
                if (!path.startsWith("DCIM/Camera/", ignoreCase = true)) continue
                result.add(Media(ContentUris.withAppendedId(base, c.getLong(0)), c.getString(1) ?: "media", c.getString(2) ?: "application/octet-stream", path, c.getLong(4)))
            }
        }
    }
    return result
}

private fun digest(context: Context, uri: Uri): Pair<Long, String> {
    val md = MessageDigest.getInstance("SHA-256")
    var size = 0L
    requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
        val buffer = ByteArray(256 * 1024)
        while (true) { val n = input.read(buffer); if (n < 0) break; md.update(buffer, 0, n); size += n }
    }
    return size to md.digest().joinToString("") { "%02x".format(it) }
}

private fun copyVerified(context: Context, folder: DocumentFile, media: Media): String {
    require(folder.findFile(media.name) == null) { "Le fichier existe deja : ${media.name}" }
    val before = digest(context, media.uri)
    val dest = requireNotNull(folder.createFile(media.mime, media.name)) { "Creation impossible" }
    try {
        requireNotNull(context.contentResolver.openInputStream(media.uri)).use { input ->
            requireNotNull(context.contentResolver.openOutputStream(dest.uri, "w")).use { output -> input.copyTo(output) }
        }
        check(digest(context, dest.uri) == before && digest(context, media.uri) == before) { "Verification SHA-256 echouee" }
        return "OK : ${dest.name} (${before.first} octets)"
    } catch (e: Exception) {
        // Preserve the original; remove only the newly created incomplete copy.
        runCatching { dest.delete() }
        throw e
    }
}

@Composable
private fun Screen(context: Context) {
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var folder by remember { mutableStateOf(prefs.getString("folder", null)?.let(Uri::parse)?.takeIf { uri -> runCatching { localFolderPath(uri) != null && context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission } }.getOrDefault(false) }) }
    var items by remember { mutableStateOf(emptyList<Media>()) }
    var selected by remember { mutableStateOf(emptySet<Uri>()) }
    var filter by remember { mutableStateOf("Videos") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Autorisez l'acces aux medias pour commencer.") }
    var report by remember { mutableStateOf("") }
    fun refresh() { scope.launch { busy = true; try { items = withContext(Dispatchers.IO) { scan(context) }; selected = emptySet(); status = "${items.size} fichiers dans DCIM/Camera" } catch (e: Exception) { status = e.message ?: "Lecture impossible" } finally { busy = false } } }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                require(localFolderPath(uri) != null) { "Choisissez un dossier local hors DCIM (par exemple Movies/Local)." }
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                require(DocumentFile.fromTreeUri(context, uri)?.canWrite() == true) { "Dossier non accessible en ecriture." }
                folder = uri
                prefs.edit().putString("folder", uri.toString()).apply()
                status = "Destination enregistree. Verifiez son exclusion dans Google Photos."
            } catch (e: Exception) { status = e.message ?: "Acces au dossier impossible" }
        }
    }
    val visible = items.filter { filter == "Tout" || (filter == "Videos" && it.video) || (filter == "Photos" && !it.video) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("PhotoUnbackup", style = MaterialTheme.typography.headlineSmall)
        Text("0.1.1-beta | Copie locale uniquement", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = { permissions.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)) }) { Text("Scanner") }

        }
        OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text("Dossier de destination", style = MaterialTheme.typography.titleMedium)
                Text(folder?.let { localFolderPath(it) } ?: "Aucun dossier selectionne")
                OutlinedButton(enabled = !busy, onClick = { picker.launch(folder) }) {
                    Text(if (folder == null) "Choisir ou creer un dossier" else "Modifier le dossier")
                }
                Text("Dans le selecteur Android, utilisez Nouveau dossier pour le creer, puis Utiliser ce dossier. Excluez-le de la sauvegarde Google Photos.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Tout", "Photos", "Videos").forEach { f -> FilterChip(selected = filter == f, enabled = !busy, onClick = { filter = f; selected = emptySet() }, label = { Text(f) }) }
        }
        Row { TextButton(enabled = !busy, onClick = { selected = visible.map { it.uri }.toSet() }) { Text("Tout selectionner") }; TextButton(enabled = !busy, onClick = { selected = emptySet() }) { Text("Annuler") } }
        Text("${selected.size} selectionnes | $status")
        LazyVerticalGrid(columns = GridCells.Adaptive(105.dp), modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(visible, key = { it.uri.toString() }) { media ->
                val thumbnail by produceState<Bitmap?>(null, media.uri) { value = withContext(Dispatchers.IO) { runCatching { context.contentResolver.loadThumbnail(media.uri, Size(200,200), null) }.getOrNull() } }
                Card(Modifier.clickable(enabled = !busy) { selected = if (media.uri in selected) selected - media.uri else selected + media.uri }) {
                    Box { thumbnail?.let { Image(it.asImageBitmap(), media.name, Modifier.fillMaxWidth().height(95.dp), contentScale = ContentScale.Crop) } ?: Spacer(Modifier.height(95.dp)); Checkbox(checked = media.uri in selected, enabled = !busy, onCheckedChange = { checked -> selected = if (checked) selected + media.uri else selected - media.uri }) }
                    Text(media.name, style = MaterialTheme.typography.labelSmall, maxLines = 2, modifier = Modifier.padding(4.dp))
                    Text("${media.size / 1024 / 1024} Mo", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(modifier = Modifier.fillMaxWidth(), enabled = !busy && folder != null && selected.isNotEmpty(), onClick = {
            val batch = items.filter { it.uri in selected }; val target = folder ?: return@Button
            scope.launch {
                busy = true
                try {
                    val lines = withContext(Dispatchers.IO) {
                        val doc = requireNotNull(DocumentFile.fromTreeUri(context, target))
                        require(doc.canWrite()) { "Dossier non accessible" }
                        batch.map { m -> runCatching { copyVerified(context, doc, m) }.getOrElse { "ERREUR : ${m.name} : ${it.message}" } }
                    }
                    report = lines.joinToString("\n"); status = "${lines.count { it.startsWith("OK") }}/${batch.size} copies verifiees. Originaux conserves."
                } catch (e: Exception) { status = e.message ?: "Erreur" } finally { busy = false }
            }
        }) { Text("Copier et verifier (${selected.size})") }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://photos.google.com/"))) }) { Text("Ouvrir Google Photos Web") }
        Text("Suppression cloud automatique non implementee. Ne supprimez rien sans copie de securite.", style = MaterialTheme.typography.labelSmall)
        if (report.isNotEmpty()) TextButton(onClick = { status = "Rapport disponible"; val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, report) }; context.startActivity(Intent.createChooser(send, "Rapport")) }) { Text("Partager le rapport") }
    }
}
