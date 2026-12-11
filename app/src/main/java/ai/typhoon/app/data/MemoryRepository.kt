package ai.typhoon.app.data

import ai.typhoon.app.core.model.MemoryCategory
import ai.typhoon.app.core.model.MemoryFact
import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.core.util.TimeProvider
import ai.typhoon.app.data.db.MemoryDao
import ai.typhoon.app.data.db.MemoryEntity
import ai.typhoon.app.security.ConsentManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/**
 * User-controlled long-term memory.
 *
 * Rules encoded here rather than in prompts, so they cannot be argued away:
 *  1. Nothing is written unless the MEMORY consent is granted.
 *  2. Duplicates are collapsed (same normalised content → keep newest).
 *  3. Retrieval is keyword-scored, capped, and touches `lastUsedAt` so the
 *     memory dashboard can show what actually influences answers.
 */
@Singleton
class MemoryRepository @Inject constructor(
    private val dao: MemoryDao,
    private val consent: ConsentManager,
    private val time: TimeProvider,
) {
    fun observeAll(): Flow<List<MemoryFact>> = combine(
        dao.observeAll(),
        consent.granted,
    ) { rows, granted ->
        if (granted.contains(ConsentManager.Capability.MEMORY.key)) rows.map { it.toModel() } else emptyList()
    }

    suspend fun remember(
        content: String,
        category: MemoryCategory = MemoryCategory.GENERAL,
        source: String = "user",
        confidence: Float = 1f,
    ): MemoryFact? {
        val trimmed = content.trim()
        if (trimmed.length < 3) return null
        if (!consent.isGranted(ConsentManager.Capability.MEMORY)) return null

        dao.findExact(trimmed)?.let { existing ->
            return existing.copy(lastUsedAt = time.nowMillis()).toModel()
        }

        val entity = MemoryEntity(
            content = trimmed.take(500),
            category = category.name.lowercase(),
            source = source,
            confidence = confidence.coerceIn(0f, 1f),
            createdAt = time.nowMillis(),
            lastUsedAt = 0L,
        )
        val id = dao.insert(entity)
        return entity.copy(id = id).toModel()
    }

    /**
     * Keyword retrieval. Weighted by overlap between query tokens and stored
     * content, with a recency tiebreak. Returns at most [limit] facts.
     */
    suspend fun retrieve(query: String, limit: Int = 6): List<MemoryFact> {
        if (!consent.isGranted(ConsentManager.Capability.MEMORY)) return emptyList()
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()

        val all = dao.all()
        val scored = all.map { entity ->
            val contentTokens = tokenize(entity.content)
            val overlap = tokens.count { contentTokens.contains(it) }
            val bonus = if (entity.category == MemoryCategory.PROFILE.name.lowercase()) 0.5 else 0.0
            entity to (overlap + bonus)
        }.filter { it.second > 0.0 }
            .sortedWith(compareByDescending<Pair<MemoryEntity, Double>> { it.second }
                .thenByDescending { it.first.createdAt })
            .take(limit)

        if (scored.isNotEmpty()) {
            dao.markUsed(scored.map { it.first.id }, time.nowMillis())
        }
        return scored.map { it.first.toModel() }
    }

    suspend fun forget(id: Long) = dao.delete(id)

    suspend fun eraseAll() = dao.deleteAll()

    private fun tokenize(text: String): List<String> {
        val stop = setOf("the", "and", "for", "you", "your", "with", "that", "this", "what", "when",
            "where", "how", "are", "was", "were", "can", "could", "would", "should", "about", "from")
        return TextUtils.normalize(text)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length > 2 && it !in stop }
    }

    private fun MemoryEntity.toModel() = MemoryFact(
        id = id,
        content = content,
        category = runCatching { MemoryCategory.valueOf(category.uppercase()) }.getOrDefault(MemoryCategory.GENERAL),
        source = source,
        confidence = confidence,
        createdAt = createdAt,
        lastUsedAt = lastUsedAt,
    )
}
