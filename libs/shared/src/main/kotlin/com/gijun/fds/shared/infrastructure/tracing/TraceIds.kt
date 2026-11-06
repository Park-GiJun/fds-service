package com.gijun.fds.shared.infrastructure.tracing

import io.micrometer.observation.Observation
import io.micrometer.observation.contextpropagation.ObservationThreadLocalAccessor
import io.micrometer.tracing.Tracer
import io.micrometer.tracing.handler.TracingObservationHandler
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.reactor.ReactorContext
import org.springframework.core.PropagationContextElement
import reactor.util.context.Context

object TraceIds {
    fun of(observation: Observation?): String? =
        observation
            ?.context
            ?.get<TracingObservationHandler.TracingContext>(TracingObservationHandler.TracingContext::class.java)
            ?.span
            ?.context()
            ?.traceId()

    suspend fun current(tracer: Tracer): String? =
        of(currentCoroutineContext()[ReactorContext]?.context?.getOrDefault<Observation>(ObservationThreadLocalAccessor.KEY, null))
            ?: tracer.currentSpan()?.context()?.traceId()

    fun coroutineContextOf(observation: Observation): CoroutineContext {
        val propagation = observation.openScope().use { PropagationContextElement() }
        return propagation + ReactorContext(Context.of(ObservationThreadLocalAccessor.KEY, observation))
    }
}
