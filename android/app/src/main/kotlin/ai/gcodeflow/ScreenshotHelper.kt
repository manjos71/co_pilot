package ai.gcodeflow

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Utilitário para salvar e organizar capturas de tela e vídeos separados por plataforma:
 * - Se configurada pasta personalizada pelo usuário: <PastaPersonalizada>/<Platform>/
 * - Padrão: Pictures/CoPilot/<Platform>/ (Galeria do Android)
 */
object ScreenshotHelper {
    private val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    /**
     * Garante a criação prévia de pastas para cada plataforma (Uber, 99, inDrive)
     * tanto no armazenamento padrão (Pictures/CoPilot/ e Movies/CoPilot/)
     * quanto na pasta personalizada (se configurada pelo usuário).
     */
    fun ensureFoldersExist(context: Context) {
        val platforms = listOf("Uber", "99", "inDrive")
        try {
            val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)

            for (p in platforms) {
                val pDir = File(picturesDir, "CoPilot/$p")
                if (!pDir.exists()) pDir.mkdirs()

                val mDir = File(moviesDir, "CoPilot/$p")
                if (!mDir.exists()) mDir.mkdirs()
            }
        } catch (e: Exception) {
            android.util.Log.w("CoPilot", "Erro ao criar pastas padrão do CoPilot: ${e.message}")
        }

        val store = Store(context)
        val customUriStr = store.settings().customStorageDirUri
        if (!customUriStr.isNullOrEmpty()) {
            try {
                val treeUri = Uri.parse(customUriStr)
                val rootDir = DocumentFile.fromTreeUri(context, treeUri)
                if (rootDir != null && rootDir.canWrite()) {
                    for (p in platforms) {
                        if (rootDir.findFile(p) == null) {
                            rootDir.createDirectory(p)
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro ao criar pastas personalizadas do CoPilot: ${e.message}")
            }
        }
    }

    /**
     * Salva um Bitmap na pasta configurada pelo usuário ou na galeria padrão.
     */
    fun saveBitmap(context: Context, bitmap: Bitmap, source: String, offer: Offer? = null): Uri? {
        ensureFoldersExist(context)
        val platformFolder = sanitizePlatform(source)
        val timestamp = dateFormat.format(Date())
        val priceTag = if (offer != null) "_R$${"%.2f".format(offer.price).replace(',', '.')}" else ""
        val fileName = "${platformFolder}_${timestamp}${priceTag}.jpg"

        val store = Store(context)
        val customUriStr = store.settings().customStorageDirUri

        // 1. Tenta salvar na pasta personalizada escolhida pelo usuário via SAF (Storage Access Framework)
        if (!customUriStr.isNullOrEmpty()) {
            try {
                val treeUri = Uri.parse(customUriStr)
                val rootDir = DocumentFile.fromTreeUri(context, treeUri)
                if (rootDir != null && rootDir.canWrite()) {
                    val targetDir = rootDir.findFile(platformFolder) ?: rootDir.createDirectory(platformFolder) ?: rootDir
                    val newFile = targetDir.createFile("image/jpeg", fileName)
                    if (newFile != null) {
                        context.contentResolver.openOutputStream(newFile.uri)?.use { out ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        }
                        android.util.Log.i("CoPilot", "Screenshot salvo na pasta personalizada: ${newFile.uri}")
                        return newFile.uri
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Falha ao gravar na pasta personalizada, usando padrão: ${e.message}")
            }
        }

        // 2. Fallback padrão: Pictures/CoPilot/<Platform>/ via MediaStore (Galeria)
        return saveToDefaultMediaStore(context, bitmap, platformFolder, fileName)
    }

    /**
     * Cria um arquivo de vídeo (.mp4) na pasta configurada pelo usuário ou na padrão.
     */
    fun createVideoFile(context: Context, source: String): Uri? {
        val platformFolder = sanitizePlatform(source)
        val timestamp = dateFormat.format(Date())
        val fileName = "${platformFolder}_video_${timestamp}.mp4"

        val store = Store(context)
        val customUriStr = store.settings().customStorageDirUri

        if (!customUriStr.isNullOrEmpty()) {
            try {
                val treeUri = Uri.parse(customUriStr)
                val rootDir = DocumentFile.fromTreeUri(context, treeUri)
                if (rootDir != null && rootDir.canWrite()) {
                    val targetDir = rootDir.findFile(platformFolder) ?: rootDir.createDirectory(platformFolder) ?: rootDir
                    val newFile = targetDir.createFile("video/mp4", fileName)
                    if (newFile != null) {
                        android.util.Log.i("CoPilot", "Arquivo de vídeo criado na pasta personalizada: ${newFile.uri}")
                        return newFile.uri
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Falha ao criar arquivo de vídeo na pasta personalizada: ${e.message}")
            }
        }

        return createDefaultVideoMediaStore(context, platformFolder, fileName)
    }

    private fun saveToDefaultMediaStore(
        context: Context,
        bitmap: Bitmap,
        platformFolder: String,
        fileName: String,
    ): Uri? {
        return try {
            val resolver = context.contentResolver

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/CoPilot/$platformFolder"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }

                val imageUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                if (imageUri != null) {
                    resolver.openOutputStream(imageUri)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    }
                    contentValues.clear()
                    contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(imageUri, contentValues, null, null)
                    android.util.Log.i("CoPilot", "Screenshot salvo no MediaStore padrão: Pictures/CoPilot/$platformFolder/$fileName")
                    imageUri
                } else null
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "CoPilot/$platformFolder"
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                val contentValues = ContentValues().apply {
                    put(MediaStore.Images.Media.DATA, file.absolutePath)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                }
                resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
            }
        } catch (e: Exception) {
            android.util.Log.e("CoPilot", "Erro no MediaStore padrão para $platformFolder: ${e.message}", e)
            null
        }
    }

    private fun createDefaultVideoMediaStore(
        context: Context,
        platformFolder: String,
        fileName: String,
    ): Uri? {
        return try {
            val resolver = context.contentResolver
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MOVIES}/CoPilot/$platformFolder"
                    )
                }
                resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, contentValues)
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "CoPilot/$platformFolder"
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                val contentValues = ContentValues().apply {
                    put(MediaStore.Video.Media.DATA, file.absolutePath)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                }
                resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, contentValues)
            }
        } catch (e: Exception) {
            android.util.Log.e("CoPilot", "Erro ao criar vídeo padrão para $platformFolder: ${e.message}", e)
            null
        }
    }

    /**
     * Copia uma imagem vinda de URI da galeria para o diretório organizado da plataforma.
     */
    fun copyFromUri(context: Context, uri: Uri, source: String, offer: Offer? = null): Uri? {
        return try {
            val resolver = context.contentResolver
            resolver.openInputStream(uri)?.use { input ->
                val bitmap = BitmapFactory.decodeStream(input)
                if (bitmap != null) {
                    saveBitmap(context, bitmap, source, offer)
                } else null
            }
        } catch (e: Exception) {
            android.util.Log.e("CoPilot", "Erro ao copiar print selecionado: ${e.message}", e)
            null
        }
    }

    fun sanitizePlatform(source: String): String {
        return when (source.lowercase().trim()) {
            "uber" -> "Uber"
            "99" -> "99"
            "indrive" -> "inDrive"
            else -> "Outros"
        }
    }
}
