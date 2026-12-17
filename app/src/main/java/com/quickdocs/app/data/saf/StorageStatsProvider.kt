package com.quickdocs.app.data.saf

import android.content.Context
import java.io.File

class StorageStatsProvider(context: Context) {

    private val appContext = context.applicationContext

    fun getPrivateIndexStorageBytes(): Long {
        val dbDir = appContext.getDatabasePath("quick_docs.db").parentFile
        return directorySize(dbDir) + directorySize(appContext.filesDir)
    }

    private fun directorySize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    stack.addLast(child)
                } else {
                    total += child.length()
                }
            }
        }
        return total
    }
}
