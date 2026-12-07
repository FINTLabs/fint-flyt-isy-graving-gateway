package no.novari.flyt.isygraving.gateway.instance

import no.novari.flyt.gateway.instance.HistoryClient
import no.novari.flyt.isygraving.gateway.dispatch.ArchiveCaseClient
import no.novari.flyt.isygraving.gateway.instance.model.CaseStatus
import no.novari.flyt.security.SourceApplication
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class CaseStatusServiceTest {
    private val historyClient: HistoryClient = mock()
    private val archiveCaseClient: ArchiveCaseClient = mock()
    private val service = CaseStatusService(historyClient, archiveCaseClient)

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["00123"])
    fun `returns case status when archive case id exists`(archiveCaseSystemId: String?) {
        whenever(
            historyClient.getArchiveInstanceId(SourceApplication.ISY_GRAVING.id, "instance-1"),
        ).thenReturn("archive-1")
        whenever(archiveCaseClient.getArchiveCaseSystemId("archive-1")).thenReturn(archiveCaseSystemId)

        assertThat(service.getCaseStatus("instance-1")).isEqualTo(CaseStatus("archive-1", archiveCaseSystemId))
    }

    @Test
    fun `returns null when archive case id is missing`() {
        whenever(historyClient.getArchiveInstanceId(SourceApplication.ISY_GRAVING.id, "instance-1")).thenReturn(null)

        assertThat(service.getCaseStatus("instance-1")).isNull()
        verifyNoInteractions(archiveCaseClient)
    }
}
