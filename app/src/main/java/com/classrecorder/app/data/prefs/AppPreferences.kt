package com.classrecorder.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "class_recorder_prefs")

enum class AudioQualityPreset(
    val label: String,
    val description: String,
    val sampleRate: Int,
    val bitRate: Int
) {
    COMPACT("省空間語音", "16 kHz / 32 kbps AAC（約 14 MB/時）", 16000, 32000),
    STANDARD("標準清晰（推薦）", "32 kHz / 48 kbps AAC（約 21 MB/時）", 32000, 48000),
    HIGH("高音質課堂", "44.1 kHz / 96 kbps AAC（約 43 MB/時）", 44100, 96000);

    companion object {
        fun fromName(name: String?): AudioQualityPreset =
            entries.firstOrNull { it.name == name } ?: STANDARD
    }
}

enum class AiLlmProvider(
    val label: String,
    val description: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val keyHintUrl: String
) {
    GROQ_CHUNKED(
        label = "Groq（同組 Key 自動分段）",
        description = "免第二組 Key；長稿自動切塊避開 8K TPM",
        defaultModel = "openai/gpt-oss-120b",
        suggestedModels = listOf("openai/gpt-oss-120b", "qwen/qwen3.8-27b", "openai/gpt-oss-20b"),
        keyHintUrl = "console.groq.com"
    ),
    GEMINI(
        label = "Google Gemini API",
        description = "長上下文一次處理；繁中表現穩定",
        defaultModel = "gemini-3.8-flash",
        suggestedModels = listOf("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-2.5-flash-lite"),
        keyHintUrl = "aistudio.google.com"
    ),
    NVIDIA_NIM(
        label = "NVIDIA NIM",
        description = "開發者免費 ~40 RPM；無日總量鎖",
        defaultModel = "nvidia/nemotron-3-super-120b-a12b",
        suggestedModels = listOf(
            "nvidia/nemotron-3-super-120b-a12b",
            "qwen/qwen2.5-72b-instruct",
            "deepseek-ai/deepseek-v4.1-flash"
        ),
        keyHintUrl = "build.nvidia.com"
    ),
    OPENROUTER_FREE(
        label = "OpenRouter Free",
        description = "免費路由模型；每日 50～1000 次",
        defaultModel = "openrouter/free",
        suggestedModels = listOf("openrouter/free"),
        keyHintUrl = "openrouter.ai"
    );

    companion object {
        fun fromName(name: String?): AiLlmProvider =
            entries.firstOrNull { it.name == name } ?: GROQ_CHUNKED
    }
}

data class UserSettings(
    val scheduleEnabled: Boolean = true,
    val keepArmedOvernight: Boolean = false,
    val keepMicWarmBetweenClasses: Boolean = true,
    val showWeekends: Boolean = false,
    val audioQuality: AudioQualityPreset = AudioQualityPreset.STANDARD,
    val startBufferSeconds: Int = 0,
    val endBufferSeconds: Int = 0,
    val aiPromptTemplate: String = DEFAULT_AI_PROMPT_TEMPLATE,
    val groqApiKey: String = "",
    val whisperModel: String = DEFAULT_WHISPER_MODEL,
    val aiLlmProvider: AiLlmProvider = AiLlmProvider.GROQ_CHUNKED,
    val llmApiKey: String = "",
    val llmModel: String = "",
    val autoSummarizeAfterClass: Boolean = false
) {
    val effectiveLlmModel: String
        get() = llmModel.trim().ifEmpty { aiLlmProvider.defaultModel }

    val effectiveLlmApiKey: String
        get() = if (aiLlmProvider == AiLlmProvider.GROQ_CHUNKED) {
            llmApiKey.trim().ifEmpty { groqApiKey.trim() }
        } else {
            llmApiKey.trim()
        }

    val isWhisperConfigured: Boolean
        get() = groqApiKey.trim().isNotEmpty()

    val isSummaryAiConfigured: Boolean
        get() = groqApiKey.trim().isNotEmpty() && effectiveLlmApiKey.isNotEmpty()

    companion object {
        const val DEFAULT_WHISPER_MODEL = "whisper-large-v3-turbo"
        const val DEFAULT_AI_PROMPT_TEMPLATE = """請根據我今天附上的各節課堂錄音檔與上課筆記，用繁體中文幫我整理一份「今日課堂與生活總結」：

1. 【今日時間軸總覽】依節次與時間順序列出今天上了什麼課、發生了什麼事。
2. 【各節課重點整理】逐一整理每段錄音的核心概念、老師強調的重點與補充內容。
3. 【作業、考試與待辦清單】提取所有老師交代的作業期限、小考範圍或重要提醒（條列式）。
4. 【一句話今日回顧】幫我用簡短幾句話總結今天。"""
    }
}

class AppPreferences(private val context: Context) {

    private object Keys {
        val SCHEDULE_ENABLED = booleanPreferencesKey("schedule_enabled")
        val KEEP_ARMED_OVERNIGHT = booleanPreferencesKey("keep_armed_overnight")
        val KEEP_MIC_WARM_BETWEEN_CLASSES = booleanPreferencesKey("keep_mic_warm_between_classes")
        val SHOW_WEEKENDS = booleanPreferencesKey("show_weekends")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val START_BUFFER_SEC = intPreferencesKey("start_buffer_sec")
        val END_BUFFER_SEC = intPreferencesKey("end_buffer_sec")
        val AI_PROMPT_TEMPLATE = stringPreferencesKey("ai_prompt_template")
        val MIGRATED_DEFAULT_PERIODS_V2 = booleanPreferencesKey("migrated_default_periods_v2")
        val GROQ_API_KEY = stringPreferencesKey("groq_api_key")
        val WHISPER_MODEL = stringPreferencesKey("whisper_model")
        val AI_LLM_PROVIDER = stringPreferencesKey("ai_llm_provider")
        val LLM_API_KEY = stringPreferencesKey("llm_api_key")
        val LLM_MODEL = stringPreferencesKey("llm_model")
        val AUTO_SUMMARIZE_AFTER_CLASS = booleanPreferencesKey("auto_summarize_after_class")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            scheduleEnabled = prefs[Keys.SCHEDULE_ENABLED] ?: true,
            keepArmedOvernight = prefs[Keys.KEEP_ARMED_OVERNIGHT] ?: false,
            keepMicWarmBetweenClasses = prefs[Keys.KEEP_MIC_WARM_BETWEEN_CLASSES] ?: true,
            showWeekends = prefs[Keys.SHOW_WEEKENDS] ?: false,
            audioQuality = AudioQualityPreset.fromName(prefs[Keys.AUDIO_QUALITY]),
            startBufferSeconds = prefs[Keys.START_BUFFER_SEC] ?: 0,
            endBufferSeconds = prefs[Keys.END_BUFFER_SEC] ?: 0,
            aiPromptTemplate = prefs[Keys.AI_PROMPT_TEMPLATE] ?: UserSettings.DEFAULT_AI_PROMPT_TEMPLATE,
            groqApiKey = prefs[Keys.GROQ_API_KEY] ?: "",
            whisperModel = prefs[Keys.WHISPER_MODEL]?.takeIf { it.isNotBlank() } ?: UserSettings.DEFAULT_WHISPER_MODEL,
            aiLlmProvider = AiLlmProvider.fromName(prefs[Keys.AI_LLM_PROVIDER]),
            llmApiKey = prefs[Keys.LLM_API_KEY] ?: "",
            llmModel = prefs[Keys.LLM_MODEL] ?: "",
            autoSummarizeAfterClass = prefs[Keys.AUTO_SUMMARIZE_AFTER_CLASS] ?: false
        )
    }

    suspend fun getSettings(): UserSettings = settingsFlow.first()

    suspend fun isDefaultPeriodsV2Migrated(): Boolean {
        return context.dataStore.data.first()[Keys.MIGRATED_DEFAULT_PERIODS_V2] ?: false
    }

    suspend fun setDefaultPeriodsV2Migrated(migrated: Boolean) {
        context.dataStore.edit { it[Keys.MIGRATED_DEFAULT_PERIODS_V2] = migrated }
    }

    suspend fun setScheduleEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SCHEDULE_ENABLED] = enabled }
    }

    suspend fun setKeepArmedOvernight(keep: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_ARMED_OVERNIGHT] = keep }
    }

    suspend fun setKeepMicWarmBetweenClasses(keep: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_MIC_WARM_BETWEEN_CLASSES] = keep }
    }

    suspend fun setShowWeekends(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_WEEKENDS] = show }
    }

    suspend fun setAudioQuality(preset: AudioQualityPreset) {
        context.dataStore.edit { it[Keys.AUDIO_QUALITY] = preset.name }
    }

    suspend fun setBuffers(startSeconds: Int, endSeconds: Int) {
        context.dataStore.edit {
            it[Keys.START_BUFFER_SEC] = startSeconds.coerceIn(0, 180)
            it[Keys.END_BUFFER_SEC] = endSeconds.coerceIn(0, 300)
        }
    }

    suspend fun setAiPromptTemplate(template: String) {
        context.dataStore.edit {
            it[Keys.AI_PROMPT_TEMPLATE] = template.ifBlank { UserSettings.DEFAULT_AI_PROMPT_TEMPLATE }
        }
    }

    suspend fun setAiProviderConfig(
        groqApiKey: String,
        whisperModel: String,
        provider: AiLlmProvider,
        llmApiKey: String,
        llmModel: String
    ) {
        context.dataStore.edit {
            it[Keys.GROQ_API_KEY] = groqApiKey.trim()
            it[Keys.WHISPER_MODEL] = whisperModel.trim().ifBlank { UserSettings.DEFAULT_WHISPER_MODEL }
            it[Keys.AI_LLM_PROVIDER] = provider.name
            it[Keys.LLM_API_KEY] = llmApiKey.trim()
            it[Keys.LLM_MODEL] = llmModel.trim()
        }
    }

    suspend fun setAiLlmProvider(provider: AiLlmProvider) {
        context.dataStore.edit { it[Keys.AI_LLM_PROVIDER] = provider.name }
    }

    suspend fun setAutoSummarizeAfterClass(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SUMMARIZE_AFTER_CLASS] = enabled }
    }
}
