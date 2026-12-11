package ai.typhoon.app.ai.skills

import ai.typhoon.app.core.model.ToolOutcome

/**
 * The side effects a local skill is allowed to have.
 *
 * The router is a pure function of the user's words: it matches a pattern and
 * returns a [MatchedSkill]. Everything that touches the database, the alarm
 * manager, or a device API goes through this interface instead, which is what
 * lets `SkillRouter` run in a plain JVM test with [NoOp].
 *
 * The production binding is
 * [ai.typhoon.app.ai.skills.AppSkillContext], wired in `AppModule.SkillsModule`.
 */
interface SkillContext {

    /** Persist a note; false when storage is unavailable. */
    suspend fun saveNote(body: String): Boolean

    /** Schedule a reminder; the new row id, or null when unavailable. */
    suspend fun scheduleReminder(title: String, triggerAt: Long): Long?

    /** Execute a registered [ai.typhoon.app.plugin.TyphoonTool] by name. */
    suspend fun runTool(name: String, argsJson: String): ToolOutcome

    /**
     * Does nothing and says so.
     *
     * Tests use this to assert the degradation path — a note that cannot be
     * saved must still tell the user what it would have saved.
     */
    object NoOp : SkillContext {
        override suspend fun saveNote(body: String) = false
        override suspend fun scheduleReminder(title: String, triggerAt: Long) = null
        override suspend fun runTool(name: String, argsJson: String): ToolOutcome =
            ToolOutcome(ok = false, speech = "That needs the full assistant.")
    }
}
