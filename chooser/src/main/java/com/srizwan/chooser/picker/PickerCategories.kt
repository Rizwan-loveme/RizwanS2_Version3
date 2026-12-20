package com.srizwan.chooser.picker

import android.content.ContentResolver
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.srizwan.chooser.R
import com.srizwan.chooser.data.MimeTypes
import java.io.File

/** The virtual places of the picker's drawer: files of one kind from anywhere on the device, newest first. */
enum class PickerCategory(@StringRes val label: Int, @DrawableRes val icon: Int) {
    RECENT(R.string.ch_picker_recent, R.drawable.ch_ic_history),
    IMAGE(R.string.ch_picker_images, R.drawable.ch_ic_image),
    VIDEO(R.string.ch_picker_videos, R.drawable.ch_ic_video),
    DOCUMENTS(R.string.ch_picker_documents, R.drawable.ch_ic_file)
}

/**
 * Lists a [PickerCategory] from the media index (MediaStore), so it does not walk the folders. Blocking: call it off the main thread.
 * Nothing here throws: when the index cannot be read the list is empty. The newest [LIMIT] files are returned, newest first.
 */
object PickerCategories {

    private const val LIMIT = 800

    /** What counts as a "document". */
    private val DOC_EXT = listOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "odt", "ods", "odp", "csv", "epub", "md")

    fun query(
        context: Context,
        category: PickerCategory,
        filters: List<String>,
        applyFilters: Boolean,
        showHidden: Boolean
    ): List<PickerEntry> {
        val out = ArrayList<PickerEntry>()
        try {
            val name = MediaStore.Files.FileColumns.DISPLAY_NAME
            val type = MediaStore.Files.FileColumns.MEDIA_TYPE
            val docs = DOC_EXT.joinToString(" OR ") { "$name LIKE ?" }
            val docArgs = DOC_EXT.map { "%.$it" }
            val image = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
            val audio = MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO
            val video = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO

            val (kind, args) = when (category) {
                PickerCategory.IMAGE -> "$type = $image" to emptyList()
                PickerCategory.VIDEO -> "$type = $video" to emptyList()
                PickerCategory.DOCUMENTS -> "($docs)" to docArgs
                PickerCategory.RECENT -> "($type IN ($image, $audio, $video) OR ($docs))" to docArgs
            }
            var selection = "$kind AND ${MediaStore.Files.FileColumns.SIZE} > 0"
            if (Build.VERSION.SDK_INT >= 30) selection += " AND is_pending = 0 AND is_trashed = 0"

            val query = Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args.toTypedArray())
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC")
                putInt(ContentResolver.QUERY_ARG_LIMIT, LIMIT)
            }
            val projection = arrayOf(
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED
            )
            context.contentResolver.query(MediaStore.Files.getContentUri("external"), projection, query, null)?.use { c ->
                val iData = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA)
                val iDate = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                while (c.moveToNext()) {
                    val path = c.getString(iData) ?: continue
                    val f = File(path)
                    val n = f.name
                    if (!showHidden && n.startsWith(".")) continue
                    if (applyFilters && !PickerLister.matches(n, filters)) continue
                    if (!f.isFile) continue // the index can still hold a file that was deleted
                    out.add(
                        PickerEntry(f, n, PickerEntry.Kind.FILE, f.length(), c.getLong(iDate) * 1000L, MimeTypes.forName(n), f.parentFile?.name)
                    )
                }
            }
        } catch (e: Exception) {
            // an unreadable index gives an empty list
        }
        return out
    }
}
