package no.novari.flyt.isygraving.gateway.instance

import no.novari.flyt.gateway.instance.HistoryClient
import no.novari.flyt.isygraving.gateway.dispatch.ArchiveCaseClient
import no.novari.flyt.isygraving.gateway.instance.model.CaseStatus
import no.novari.flyt.security.SourceApplication
import org.springframework.stereotype.Service

@Service
class CaseStatusService(
    private val historyClient: HistoryClient,
    private val archiveCaseClient: ArchiveCaseClient,
) {
    fun getCaseStatus(sourceApplicationInstanceId: String): CaseStatus? =
        historyClient
            .getArchiveInstanceId(SourceApplication.ISY_GRAVING.id, sourceApplicationInstanceId)
            ?.let { archiveCaseId ->
                CaseStatus(
                    archiveCaseId = archiveCaseId,
                    archiveCaseSystemId = archiveCaseClient.getArchiveCaseSystemId(archiveCaseId),
                )
            }
}
