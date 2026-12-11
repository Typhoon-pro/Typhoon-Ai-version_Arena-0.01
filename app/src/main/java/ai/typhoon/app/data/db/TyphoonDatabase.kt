package ai.typhoon.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SupportFactory

/**
 * The single Room database, encrypted at rest with SQLCipher.
 *
 * The passphrase is a 256-bit random value generated on first launch and stored
 * in the hardware-backed Android Keystore via [ai.typhoon.app.security.SecureKeyStore].
 * Consequences:
 *  - pulling `/data/data/.../typhoon.db` off a device yields ciphertext,
 *  - backups are excluded anyway (see manifest),
 *  - a factory reset deletes the Keystore entry, making the file unrecoverable.
 */
@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        MemoryEntity::class,
        NoteEntity::class,
        ReminderEntity::class,
        AuditEventEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class TyphoonDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao
    abstract fun noteDao(): NoteDao
    abstract fun reminderDao(): ReminderDao
    abstract fun auditDao(): AuditDao

    companion object {
        const val NAME = "typhoon.db"

        fun build(context: Context, passphrase: ByteArray): TyphoonDatabase {
            SQLiteDatabase.loadLibs(context)
            val factory = SupportFactory(passphrase)
            return Room.databaseBuilder(context, TyphoonDatabase::class.java, NAME)
                .openHelperFactory(factory)
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
        }
    }
}
