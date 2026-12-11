package ai.typhoon.app.di

import ai.typhoon.app.BuildConfig
import ai.typhoon.app.ai.AiBackendClient
import ai.typhoon.app.ai.Backend
import ai.typhoon.app.ai.GeminiClient
import ai.typhoon.app.ai.OfflineBackend
import ai.typhoon.app.data.SettingsStore
import ai.typhoon.app.data.db.AuditDao
import ai.typhoon.app.data.db.ConversationDao
import ai.typhoon.app.data.db.MemoryDao
import ai.typhoon.app.data.db.MessageDao
import ai.typhoon.app.data.db.NoteDao
import ai.typhoon.app.data.db.ReminderDao
import ai.typhoon.app.data.db.TyphoonDatabase
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.multibindings.IntoSet
import dagger.hilt.components.SingletonComponent
import java.security.SecureRandom
import javax.inject.Qualifier
import javax.inject.Singleton

/** Names the app-wide DataStore so contributors do not invent their own. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SettingsDataStore

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideContext(@ApplicationContext context: Context): Context = context

    @Provides
    @Singleton
    @SettingsDataStore
    fun provideSettingsDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        SettingsStore.dataStore(context)

    @Provides
    @Singleton
    fun providePreferences(
        @SettingsDataStore store: DataStore<Preferences>,
    ): DataStore<Preferences> = store

    /**
     * Builds the encrypted database. The passphrase is generated once and kept
     * in the Keystore-backed secure store; losing it (factory reset, Keystore
     * invalidation) makes the ciphertext unrecoverable, which is the intent.
     */
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        secureKeyStore: ai.typhoon.app.security.SecureKeyStore,
    ): TyphoonDatabase {
        val existing = secureKeyStore.get(DB_PASSPHRASE_ALIAS)
        val passphrase = existing?.toByteArray(Charsets.UTF_8) ?: run {
            val generated = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val encoded = android.util.Base64.encodeToString(generated, android.util.Base64.NO_WRAP)
            secureKeyStore.put(DB_PASSPHRASE_ALIAS, encoded)
            encoded.toByteArray(Charsets.UTF_8)
        }
        return TyphoonDatabase.build(context, passphrase)
    }

    @Provides fun conversationDao(db: TyphoonDatabase): ConversationDao = db.conversationDao()
    @Provides fun messageDao(db: TyphoonDatabase): MessageDao = db.messageDao()
    @Provides fun memoryDao(db: TyphoonDatabase): MemoryDao = db.memoryDao()
    @Provides fun noteDao(db: TyphoonDatabase): NoteDao = db.noteDao()
    @Provides fun reminderDao(db: TyphoonDatabase): ReminderDao = db.reminderDao()
    @Provides fun auditDao(db: TyphoonDatabase): AuditDao = db.auditDao()

    private const val DB_PASSPHRASE_ALIAS = "db_passphrase"
}

/**
 * Binds the local-skill side-effect seam. The router depends only on the
 * interface, so unit tests can inject [ai.typhoon.app.ai.skills.SkillContext.NoOp].
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SkillsModule {

    @Binds
    abstract fun skillContext(context: ai.typhoon.app.ai.skills.AppSkillContext):
        ai.typhoon.app.ai.skills.SkillContext
}

/**
 * Backends are bound as a set so the engine can pick one at runtime based on
 * settings and connectivity.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class AiModule {

    @Binds @IntoSet abstract fun gemini(client: GeminiClient): AiBackendClient
    @Binds @IntoSet abstract fun offline(client: OfflineBackend): AiBackendClient

    companion object {
        fun backendName(): String = BuildConfig.DEFAULT_BACKEND.uppercase()

        fun parse(name: String): Backend =
            runCatching { Backend.valueOf(name.uppercase()) }.getOrDefault(Backend.GEMINI)
    }
}
