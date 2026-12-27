import org.gradle.build.event.BuildEventsListenerRegistry
import org.sourceforgery.timings.TaskTimings
import javax.inject.Inject

abstract class TaskTimingServices {
    @get:Inject
    abstract val events: BuildEventsListenerRegistry
}

val enabled = providers.gradleProperty("taskTimings").orElse(providers.environmentVariable("GITHUB_ACTIONS"))

if (enabled.orNull.toBoolean()) {
    val timings =
        gradle.sharedServices.registerIfAbsent(
            "org.sourceforgery.task-timings",
            TaskTimings::class.java,
        ) {}
    objects.newInstance(TaskTimingServices::class.java).events.onTaskCompletion(timings)
}\n