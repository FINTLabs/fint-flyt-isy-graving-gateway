package no.novari.flyt.isygraving.gateway.dispatch

import no.novari.flyt.gateway.instance.HistoryClient
import no.novari.flyt.isygraving.gateway.dispatch.DispatchContextService.Companion.INTEGRATION_CASE
import no.novari.flyt.isygraving.gateway.dispatch.DispatchContextService.Companion.INTEGRATION_JOURNALPOST
import no.novari.flyt.isygraving.gateway.dispatch.DispatchContextService.Companion.buildDispatchKey
import no.novari.flyt.isygraving.gateway.dispatch.model.DispatchContextEntity
import no.novari.flyt.isygraving.gateway.dispatch.model.DispatchReceiptEntity
import no.novari.flyt.isygraving.gateway.dispatch.repository.DispatchContextRepository
import no.novari.flyt.isygraving.gateway.dispatch.repository.DispatchReceiptRepository
import no.novari.flyt.kafka.instanceflow.headers.InstanceFlowHeaders
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import tools.jackson.databind.json.JsonMapper
import java.net.SocketTimeoutException
import java.util.Optional
import java.util.UUID

class CaseDispatchServiceTest {
    private val archiveBuilder = RestClient.builder().baseUrl("http://archive-gateway")
    private val archiveServer = MockRestServiceServer.bindTo(archiveBuilder).build()
    private val callbackBuilder = RestClient.builder()
    private val callbackServer = MockRestServiceServer.bindTo(callbackBuilder).build()
    private val contextRepository = mock(DispatchContextRepository::class.java)
    private val receiptRepository = mock(DispatchReceiptRepository::class.java)
    private val jsonMapper = JsonMapper()
    private val service =
        CaseDispatchService(
            restClient = callbackBuilder.build(),
            dispatchContextRepository = contextRepository,
            dispatchReceiptRepository = receiptRepository,
            historyClient = mock(HistoryClient::class.java),
            archiveCaseClient = ArchiveCaseClient(archiveBuilder.build()),
            jsonMapper = jsonMapper,
        )

    @ParameterizedTest
    @ValueSource(strings = [INTEGRATION_CASE, INTEGRATION_JOURNALPOST])
    fun `sends the archive case system id in the callback`(integrationId: String) {
        archiveServer
            .expect(requestTo(ARCHIVE_LOOKUP_URL))
            .andRespond(withSuccess("""{"systemId":{"identifikatorverdi":"1100135266"}}""", MediaType.APPLICATION_JSON))

        dispatch(integrationId, "1100135266")
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus::class, names = ["UNAUTHORIZED", "FORBIDDEN", "SERVICE_UNAVAILABLE"])
    fun `sends the callback with a null identifier when the archive lookup returns an error`(status: HttpStatus) {
        archiveServer.expect(requestTo(ARCHIVE_LOOKUP_URL)).andRespond(withStatus(status))

        dispatch(INTEGRATION_JOURNALPOST, null)
    }

    @Test
    fun `sends the callback with a null identifier when the archive lookup times out`() {
        archiveServer.expect(requestTo(ARCHIVE_LOOKUP_URL)).andRespond(withException(SocketTimeoutException()))

        dispatch(INTEGRATION_JOURNALPOST, null)
    }

    @Test
    fun `sends a queued numeric system id as text on retry`() {
        val receipt =
            DispatchReceiptEntity(
                callbackUrl = CALLBACK_URL,
                payload = """{"archiveCaseId":"$ARCHIVE_INSTANCE_ID","archiveCaseSystemId":1100135266}""",
            )
        `when`(receiptRepository.findAll()).thenReturn(listOf(receipt))
        expectCallback("1100135266")

        service.retryFailedDispatches()

        callbackServer.verify()
    }

    @Test
    fun `keeps the receipt for a later retry when the callback times out`() {
        val receipt = DispatchReceiptEntity(callbackUrl = CALLBACK_URL, payload = """{"archiveCaseId":"2024/123"}""")
        `when`(receiptRepository.findAll()).thenReturn(listOf(receipt))
        callbackServer
            .expect(requestTo(CALLBACK_URL))
            .andRespond(withException(SocketTimeoutException("Read timed out")))

        service.retryFailedDispatches()

        callbackServer.verify()
        verify(receiptRepository, never()).delete(receipt)
    }

    private fun dispatch(
        integrationId: String,
        expectedIdentifier: String?,
    ) {
        val dispatchKey = buildDispatchKey(integrationId, CASE_ID)
        val context = DispatchContextEntity(id = dispatchKey, caseId = CASE_ID, callbackUrl = CALLBACK_URL)
        `when`(contextRepository.findById(dispatchKey)).thenReturn(Optional.of(context))
        expectCallback(expectedIdentifier)

        service.handleInstanceDispatched(
            InstanceFlowHeaders(
                sourceApplicationId = 1L,
                correlationId = UUID.randomUUID(),
                sourceApplicationIntegrationId = integrationId,
                sourceApplicationInstanceId = CASE_ID,
                archiveInstanceId = ARCHIVE_INSTANCE_ID,
            ),
        )

        archiveServer.verify()
        callbackServer.verify()
    }

    private fun expectCallback(expectedIdentifier: String?) {
        val systemId = jsonMapper.writeValueAsString(expectedIdentifier)
        val expectedBody = """{"archiveCaseId":"$ARCHIVE_INSTANCE_ID","archiveCaseSystemId":$systemId}"""
        callbackServer
            .expect(requestTo(CALLBACK_URL))
            .andExpect(method(HttpMethod.PUT))
            .andExpect(content().json(expectedBody))
            .andRespond(withNoContent())
    }

    companion object {
        private const val CASE_ID = "case-123"
        private const val ARCHIVE_INSTANCE_ID = "2024/123-[1,2]"
        private const val ARCHIVE_LOOKUP_URL =
            "http://archive-gateway/api/intern-klient/arkiv/saker?archiveInstanceId=2024%2F123-%5B1%2C2%5D"
        private const val CALLBACK_URL = "http://isy-graving/callback"
    }
}
