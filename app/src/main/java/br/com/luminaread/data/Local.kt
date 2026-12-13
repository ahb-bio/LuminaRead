package br.com.luminaread.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity
data class Book(@PrimaryKey val id:String, val title:String, val author:String,
    val format:String, val bytes:Long, val thumbnail:String?, val modified:String,
    val offline:Boolean=false, val present:Boolean=true)

@Entity(primaryKeys=["uid","bookId"])
data class Progress(val uid:String, val bookId:String, val percent:Double,
    val position:String, val status:String, val seconds:Long, val accessed:Long,
    val pending:Boolean=false)

@Entity(primaryKeys=["uid","day","bookId"])
data class Daily(val uid:String,val day:Long,val bookId:String,val seconds:Long,val completed:Boolean)

val migrateHistory=object:androidx.room.migration.Migration(1,2) {
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS Daily (uid TEXT NOT NULL, day INTEGER NOT NULL, bookId TEXT NOT NULL, seconds INTEGER NOT NULL, completed INTEGER NOT NULL, PRIMARY KEY(uid, day, bookId))")
    }
}

@Dao
interface Library {
    @Query("SELECT * FROM Book WHERE present OR offline ORDER BY title COLLATE NOCASE")
    fun books():Flow<List<Book>>
    @Query("SELECT id FROM Book WHERE offline")
    suspend fun downloaded():List<String>
    @Query("UPDATE Book SET offline=:value WHERE id=:id")
    suspend fun mark(id:String,value:Boolean)
    @Query("SELECT * FROM Book")
    suspend fun snapshot():List<Book>
    @Query("DELETE FROM Book WHERE NOT present AND NOT offline")
    suspend fun prune()
    @Query("SELECT COUNT(*) FROM Book WHERE present")
    suspend fun catalogSize():Int
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun addNew(rows:List<Book>)
    @Upsert suspend fun put(rows:List<Book>)
    @Transaction suspend fun replace(rows:List<Book>) {
        val previous=snapshot().associateByTo(HashMap()) { it.id }
        val changes=mutableListOf<Book>()
        for(row in rows.distinctBy { it.id }) {
            val old=previous.remove(row.id)
            val next=row.copy(offline=old?.offline==true)
            if(old!=next) changes+=next
        }
        for(old in previous.values) if(old.present) changes+=old.copy(present=false)
        if(changes.isNotEmpty()) put(changes)
        if(previous.values.any { !it.offline }) prune()
    }
    @Query("SELECT * FROM Progress WHERE uid=:uid")
    fun watch(uid:String):Flow<List<Progress>>
    @Query("SELECT * FROM Progress WHERE uid=:uid AND pending")
    suspend fun queue(uid:String):List<Progress>
    @Query("SELECT * FROM Progress WHERE uid=:uid AND bookId=:id")
    suspend fun get(uid:String,id:String):Progress?
    @Query("SELECT * FROM Daily WHERE uid=:uid")
    fun history(uid:String):Flow<List<Daily>>
    @Query("SELECT * FROM Daily WHERE uid=:uid AND day=:day AND bookId=:bookId")
    suspend fun daily(uid:String,day:Long,bookId:String):Daily?
    @Upsert suspend fun log(row:Daily)
    @Transaction suspend fun reading(p:Progress) {
        val old=get(p.uid,p.bookId)
        if(old!=null && old.accessed>p.accessed) return
        val day=java.time.Instant.ofEpochMilli(p.accessed).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val prev=daily(p.uid,day,p.bookId)
        val delta=(p.seconds-(old?.seconds ?: 0)).coerceAtLeast(0)
        val done=p.status=="Concluído" && old?.status!="Concluído"
        if(delta>0 || done) log(Daily(p.uid,day,p.bookId,(prev?.seconds ?: 0)+delta,done || prev?.completed==true))
        save(p)
    }
    @Upsert suspend fun save(value:Progress)
    @Transaction suspend fun merge(value:Progress) {
        val local=get(value.uid,value.bookId)
        if(local==null || value.accessed>=local.accessed) save(value)
    }
}

@Database(entities=[Book::class, Progress::class,Daily::class], version=2)
abstract class Local: RoomDatabase() { abstract fun library():Library }
