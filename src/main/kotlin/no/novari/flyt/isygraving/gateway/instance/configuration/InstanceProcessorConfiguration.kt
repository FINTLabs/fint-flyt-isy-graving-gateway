package no.novari.flyt.isygraving.gateway.instance.configuration

import no.novari.flyt.gateway.instance.InstanceMapper
import no.novari.flyt.gateway.instance.InstanceProcessor
import no.novari.flyt.gateway.instance.InstanceProcessorFactoryService
import no.novari.flyt.gateway.instance.model.File
import no.novari.flyt.gateway.instance.model.instance.InstanceObject
import no.novari.flyt.isygraving.gateway.dispatch.DispatchContextService
import no.novari.flyt.isygraving.gateway.instance.mapping.CaseInstanceMappingService
import no.novari.flyt.isygraving.gateway.instance.mapping.JournalPostInstanceMappingService
import no.novari.flyt.isygraving.gateway.instance.model.CaseInstance
import no.novari.flyt.isygraving.gateway.instance.model.JournalPostInstance
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.util.UUID

@Configuration
class InstanceProcessorConfiguration {
    @Bean
    fun caseInstanceProcessor(
        instanceProcessorFactoryService: InstanceProcessorFactoryService,
        caseInstanceMappingService: CaseInstanceMappingService,
        dispatchContextService: DispatchContextService,
    ): InstanceProcessor<CaseInstance> =
        instanceProcessorFactoryService.createInstanceProcessor(
            { _ -> "case" },
            { case -> case.caseId },
            caseInstanceMappingService.thenSave(dispatchContextService::save),
        )

    @Bean
    fun journalPostInstanceProcessor(
        instanceProcessorFactoryService: InstanceProcessorFactoryService,
        journalPostMappingService: JournalPostInstanceMappingService,
        dispatchContextService: DispatchContextService,
    ): InstanceProcessor<JournalPostInstance> =
        instanceProcessorFactoryService.createInstanceProcessor(
            { _ -> "journalpost" },
            { journalPost -> journalPost.caseId },
            journalPostMappingService.thenSave(dispatchContextService::save),
        )

    /**
     * Saves the dispatch context after mapping, the last step before the instance is published. Earlier, a rejected
     * instance would replace the callback of an accepted one. Later, a failed save would give 500 for an accepted one.
     */
    private fun <T : Any> InstanceMapper<T>.thenSave(saveContext: (T) -> Unit): InstanceMapper<T> {
        val mapper = this
        return object : InstanceMapper<T> {
            override fun map(
                sourceApplicationId: Long,
                incomingInstance: T,
                persistFile: (File) -> UUID,
            ): InstanceObject =
                mapper
                    .map(sourceApplicationId, incomingInstance, persistFile)
                    .also { saveContext(incomingInstance) }
        }
    }
}
