package com.dos4all

import android.os.Build
import java.io.File
import org.json.JSONObject

/** Bounded, device-local diagnostic history for eXoDOS launch failures. */
internal object ExoDosFailureLog {
    const val FILE_NAME = "exodos-compatibility-failures.jsonl"
    private const val MAX_RECORDS = 500
    private const val MAX_DETAIL_CHARS = 8_000
    private val lock = Any()

    /** Only explicit eXoDOS parser/translator unsupported errors are compatibility failures. */
    fun isUnsupportedConfiguration(error: Throwable): Boolean {
        val messages = generateSequence(error) { it.cause }
            .mapNotNull { it.message?.lowercase() }
            .toList()
        return messages.any { message ->
            message.contains("unsupported exodos configuration") ||
                message.contains("unsupported exodos batch") ||
                message.contains("unsupported exodos image mount") ||
                message.contains("this game has missing or multiple dosbox configurations") ||
                message.contains("game configuration is missing or ambiguous")
        }
    }

    fun record(
        directory: File,
        gameId: String,
        title: String,
        stage: String,
        error: Throwable,
        autoMarkedNotWorking: Boolean,
        classification: String
    ) = record(
        directory, gameId, title, stage, error.javaClass.name,
        error.message ?: error.toString(), error.stackTraceToString(),
        autoMarkedNotWorking, classification
    )

    fun record(
        directory: File,
        gameId: String,
        title: String,
        stage: String,
        exceptionType: String,
        message: String,
        details: String,
        autoMarkedNotWorking: Boolean,
        classification: String
    ) {
        require(gameId.startsWith("exodos:")) { "Only eXoDOS failures can be recorded." }
        val record = JSONObject()
            .put("timestampEpochMs", System.currentTimeMillis())
            .put("appVersion", BuildConfig.VERSION_NAME)
            .put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("androidSdk", Build.VERSION.SDK_INT)
            .put("gameId", gameId)
            .put("title", title)
            .put("stage", stage)
            .put("classification", classification)
            .put("autoMarkedNotWorking", autoMarkedNotWorking)
            .put("exceptionType", exceptionType.take(512))
            .put("message", message.take(MAX_DETAIL_CHARS))
            .put("details", details.take(MAX_DETAIL_CHARS))
        synchronized(lock) {
            if (!directory.exists() && !directory.mkdirs()) {
                throw IllegalStateException("Could not create the eXoDOS diagnostics directory.")
            }
            val file = File(directory, FILE_NAME)
            file.appendText(record.toString() + "\n", Charsets.UTF_8)
            val lines = file.readLines(Charsets.UTF_8)
            if (lines.size > MAX_RECORDS) {
                file.writeText(lines.takeLast(MAX_RECORDS).joinToString("\n", postfix = "\n"), Charsets.UTF_8)
            }
        }
    }

    fun count(directory: File): Int {
        val file = File(directory, FILE_NAME)
        if (!file.isFile) return 0
        return synchronized(lock) { file.useLines { lines -> lines.count { it.isNotBlank() } } }
    }
}
