package com.example.castplayer

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log

object FileUtils {
    
    /**
     * Get a file path from a Uri. This will get the the path for Storage Access
     * Framework Documents, as well as the _data field for the MediaStore and
     * other file-based ContentProviders.
     */
    fun getPath(context: Context, uri: Uri): String? {
        return try {
            when {
                // DocumentProvider
                DocumentsContract.isDocumentUri(context, uri) -> {
                    when {
                        // ExternalStorageProvider
                        isExternalStorageDocument(uri) -> {
                            val docId = DocumentsContract.getDocumentId(uri)
                            val split = docId.split(":")
                            val type = split[0]
                            
                            if ("primary".equals(type, ignoreCase = true)) {
                                "${context.getExternalFilesDir(null)}/${split[1]}"
                            } else {
                                // Handle non-primary volumes
                                null
                            }
                        }
                        
                        // MediaProvider
                        isMediaDocument(uri) -> {
                            val docId = DocumentsContract.getDocumentId(uri)
                            val split = docId.split(":")
                            val type = split[0]
                            
                            val contentUri = when (type) {
                                "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                else -> null
                            }
                            
                            val selection = "_id=?"
                            val selectionArgs = arrayOf(split[1])
                            
                            contentUri?.let { 
                                getDataColumn(context, it, selection, selectionArgs) 
                            }
                        }
                        
                        else -> null
                    }
                }
                
                // MediaStore (and general)
                "content".equals(uri.scheme, ignoreCase = true) -> {
                    getDataColumn(context, uri, null, null)
                }
                
                // File
                "file".equals(uri.scheme, ignoreCase = true) -> {
                    uri.path
                }
                
                else -> null
            }
        } catch (e: Exception) {
            Log.e("FileUtils", "Error getting path from URI", e)
            null
        }
    }
    
    /**
     * Get the value of the data column for this Uri. This is useful for
     * MediaStore Uris, and other file-based ContentProviders.
     */
    private fun getDataColumn(context: Context, uri: Uri, selection: String?, selectionArgs: Array<String>?): String? {
        var cursor: Cursor? = null
        val column = "_data"
        val projection = arrayOf(column)
        
        try {
            cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, null)
            if (cursor != null && cursor.moveToFirst()) {
                val columnIndex = cursor.getColumnIndexOrThrow(column)
                return cursor.getString(columnIndex)
            }
        } catch (e: Exception) {
            Log.e("FileUtils", "Error getting data column", e)
        } finally {
            cursor?.close()
        }
        return null
    }
    
    /**
     * @param uri The Uri to check.
     * @return Whether the Uri authority is ExternalStorageProvider.
     */
    private fun isExternalStorageDocument(uri: Uri): Boolean {
        return "com.android.externalstorage.documents" == uri.authority
    }
    
    /**
     * @param uri The Uri to check.
     * @return Whether the Uri authority is MediaProvider.
     */
    private fun isMediaDocument(uri: Uri): Boolean {
        return "com.android.providers.media.documents" == uri.authority
    }
}
