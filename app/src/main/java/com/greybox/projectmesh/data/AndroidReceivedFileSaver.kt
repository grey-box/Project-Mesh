package com.greybox.projectmesh.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.greybox.projectmesh.server.AppServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File

class AndroidReceivedFileSaver(private val context: Context) : ReceivedFileSaver {
    override suspend fun save(
        transfer: AppServer.IncomingTransferInfo,
        destination: String,
    ): FileSaveResult = withContext(Dispatchers.IO) {
        try {
            if (destination.startsWith("content://")) {
                saveFileToContentUri(transfer, destination)
            } else {
                saveFileToDefaultPath(transfer, destination)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Class name only: file and storage exception messages carry the path and file name.
            Timber.w("Saving a received file failed: %s", e.javaClass.simpleName)
            FileSaveResult.SAVE_FAILED
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveFileToMediaStore(transfer: AppServer.IncomingTransferInfo): FileSaveResult {
        val sourceFile = transfer.file
        if (sourceFile == null || !sourceFile.exists()) {
            return FileSaveResult.FILE_UNAVAILABLE
        }

        val resolver = context.contentResolver
        val subDirectory = "Project Mesh"
        val fullPath = "${Environment.DIRECTORY_DOWNLOADS}/$subDirectory"
        val contentValues = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, transfer.name)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, fullPath)
        }

        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
            ?: return FileSaveResult.SAVE_FAILED
        val outputStream = resolver.openOutputStream(uri) ?: return FileSaveResult.SAVE_FAILED
        outputStream.use { output ->
            sourceFile.inputStream().use { inputStream ->
                inputStream.copyTo(output)
            }
        }
        return FileSaveResult.SUCCESS
    }

    private fun saveFileToDefaultPath(
        transfer: AppServer.IncomingTransferInfo,
        folderPath: String,
    ): FileSaveResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return saveFileToMediaStore(transfer)
        }

        val directoryFile = File(folderPath)
        if (!directoryFile.exists() && !directoryFile.mkdirs()) {
            return FileSaveResult.FOLDER_CREATE_FAILED
        }

        val sourceFile = transfer.file
        if (sourceFile == null || !sourceFile.exists()) {
            return FileSaveResult.FILE_UNAVAILABLE
        }

        val targetFile = File(directoryFile, transfer.name)
        sourceFile.copyTo(targetFile, overwrite = true)
        return FileSaveResult.SUCCESS
    }

    private fun saveFileToContentUri(
        transfer: AppServer.IncomingTransferInfo,
        uriString: String,
    ): FileSaveResult {
        val treeUri = Uri.parse(uriString)
        val resolver = context.contentResolver
        val documentId = DocumentsContract.getTreeDocumentId(treeUri)
        val directoryUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)

        val sourceFile = transfer.file
        if (sourceFile == null || !sourceFile.exists()) {
            return FileSaveResult.FILE_UNAVAILABLE
        }

        val targetUri = DocumentsContract.createDocument(
            resolver,
            directoryUri,
            "application/octet-stream",
            transfer.name,
        ) ?: return FileSaveResult.SELECTED_FOLDER_FAILED

        val outputStream = resolver.openOutputStream(targetUri) ?: return FileSaveResult.SAVE_FAILED
        outputStream.use { output ->
            sourceFile.inputStream().use { inputStream ->
                inputStream.copyTo(output)
            }
        }
        return FileSaveResult.SUCCESS
    }
}