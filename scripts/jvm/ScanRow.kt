// Stand-in for scripts/scanner_test.sh only; the app never compiles this.
package dev.akkhor.reader.data.db
data class ScanRow(val id: Long,val path: String,val treeUri: String?,val name: String,val size: Long,val mtime: Long,val fingerprint: String?,val openedAt: Long?,val status: String,val shelved: Boolean,val missing: Boolean,val removed: Boolean)
