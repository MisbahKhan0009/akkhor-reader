// Stand-in for scripts/scanner_test.sh only; the app never compiles this.
package androidx.room
import kotlin.reflect.KClass
annotation class ColumnInfo(val name:String)
annotation class PrimaryKey(val autoGenerate:Boolean=false)
annotation class Index(val value:Array<String>, val unique:Boolean=false)
annotation class ForeignKey(val entity:KClass<*>, val parentColumns:Array<String>, val childColumns:Array<String>, val onDelete:Int){ companion object{ const val CASCADE=5 } }
annotation class Entity(val tableName:String="", val indices:Array<Index> =[], val primaryKeys:Array<String> =[], val foreignKeys:Array<ForeignKey> =[])
