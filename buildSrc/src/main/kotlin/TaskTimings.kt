package org.sourceforgery.timings

import org.gradle.api.logging.Logging
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.tooling.events.FinishEvent
import org.gradle.tooling.events.OperationCompletionListener
import org.gradle.tooling.events.task.TaskFailureResult
import org.gradle.tooling.events.task.TaskFinishEvent
import org.gradle.tooling.events.task.TaskSkippedResult
import org.gradle.tooling.events.task.TaskSuccessResult
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

abstract class TaskTimings :
    BuildService<BuildServiceParameters.None>,
    OperationCompletionListener {
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss.SSSX").withZone(ZoneOffset.UTC)
    private val log = Logging.getLogger(TaskTimings::class.java)

    override fun onFinish(event: FinishEvent) {
        if (event !is TaskFinishEvent) return
        val result = event.result
        val outcome =
            when (result) {
                is TaskFailureResult -> "FAILED"
                is TaskSkippedResult -> result.skipMessage ?: "SKIPPED"
                is TaskSuccessResult ->
                    when {
                        result.isFromCache -> "FROM-CACHE"
                        result.isUpToDate -> "UP-TO-DATE"
                        else -> "SUCCESS"
                    }
                else -> "UNKNOWN"
            }
        // Completion events can arrive later than the task's actual finish.
        val start = clock.format(Instant.ofEpochMilli(result.startTime))
        val end = clock.format(Instant.ofEpochMilli(result.endTime))
        val duration = result.endTime - result.startTime
        log.lifecycle("$end task=${event.descriptor.taskPath} start=$start duration=${duration}ms outcome=$outcome")
    }
}\n