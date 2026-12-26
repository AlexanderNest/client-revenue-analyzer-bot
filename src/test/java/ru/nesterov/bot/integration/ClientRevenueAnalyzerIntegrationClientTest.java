package ru.nesterov.bot.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;
import ru.nesterov.bot.config.BotProperties;
import ru.nesterov.bot.config.RevenueAnalyzerProperties;
import ru.nesterov.bot.dto.CreateClientRequest;
import ru.nesterov.bot.dto.CreateClientResponse;
import ru.nesterov.bot.dto.GetClientStatisticResponse;
import ru.nesterov.bot.dto.GetUserRequest;
import ru.nesterov.bot.dto.GetUserResponse;
import ru.nesterov.bot.dto.MakeEventsBackupResponse;
import ru.nesterov.bot.exception.InternalException;
import ru.nesterov.bot.exception.UserFriendlyException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClientRevenueAnalyzerIntegrationClientTest {
    private final RestTemplate restTemplate = mock(RestTemplate.class);
    private final RevenueAnalyzerProperties properties = new RevenueAnalyzerProperties();
    private final BotProperties botProperties = new BotProperties();
    private ClientRevenueAnalyzerIntegrationClient client;

    @BeforeEach
    void setUp() {
        properties.setUrl("http://backend:8080");
        properties.setClientCreateUrl("/clients/create");
        properties.setGetClientStatisticUrl("/clients/stat");
        properties.setGetUserByUsernameUrl("/users/find");
        properties.setEventsBackupUrl("/backup");
        properties.setGetClientPdfReportUrl("/clients/pdf");
        properties.setGetActiveClientsUrl("/clients/active");
        properties.setGetIncomeAnalysisForMonthUrl("/income");
        properties.setGetYearBusynessStatisticsUrl("/year");
        properties.setGetScheduleUrl("/schedule");
        properties.setClientUpdateUrl("/clients/update");
        properties.setGetUnpaidEventsUrl("/unpaid");
        properties.setClientUrl("/client");
        botProperties.setSecretToken("top-secret");
        client = new ClientRevenueAnalyzerIntegrationClient(restTemplate, properties, botProperties, new ObjectMapper());
    }

    @Test
    void createClientSuccessDeserializesBody() {
        stubCreateClient(new ResponseEntity<>("{\"name\":\"ООО Ромашка\",\"responseCode\":200}", HttpStatus.OK));

        CreateClientResponse actual = client.createClient("12345", new CreateClientRequest());

        assertEquals("ООО Ромашка", actual.getName());
        assertEquals(200, actual.getResponseCode());
    }

    @Test
    void createClientSendsSecretTokenAndUsernameHeaders() {
        stubCreateClient(new ResponseEntity<>("{\"name\":\"A\"}", HttpStatus.OK));

        client.createClient("12345", new CreateClientRequest());

        ArgumentCaptor<HttpEntity> entityCaptor = ArgumentCaptor.forClass(HttpEntity.class);
        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(restTemplate).exchange(urlCaptor.capture(), eq(HttpMethod.POST), entityCaptor.capture(), eq(String.class));
        assertEquals("http://backend:8080/clients/create", urlCaptor.getValue());
        assertEquals("top-secret", entityCaptor.getValue().getHeaders().getFirst("X-secret-token"));
        assertEquals("12345", entityCaptor.getValue().getHeaders().getFirst("X-username"));
    }

    @Test
    void createClientConflictHttpStatusReturnsServerMessage() {
        stubCreateClient(new ResponseEntity<>("{\"message\":\"Клиент уже существует в базе\"}", HttpStatus.CONFLICT));

        CreateClientResponse result = client.createClient("1", new CreateClientRequest());

        assertEquals(409, result.getResponseCode());
        assertEquals("Клиент уже существует в базе", result.getErrorMessage());
    }

    @Test
    void createClientConflictExceptionWithNonJsonBodyUsesDefaultMessage() {
        HttpClientErrorException conflict = HttpClientErrorException.create(
                HttpStatus.CONFLICT, "Conflict", HttpHeaders.EMPTY, "не json".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        stubCreateClientThrows(conflict);

        CreateClientResponse result = client.createClient("1", new CreateClientRequest());

        assertEquals(409, result.getResponseCode());
        assertEquals("Клиент уже существует", result.getErrorMessage());
    }

    @Test
    void createClientThrowsUserFriendlyExceptionOnUnexpectedStatus() {
        stubCreateClient(new ResponseEntity<>("{}", HttpStatus.BAD_REQUEST));

        UserFriendlyException ex = assertThrows(UserFriendlyException.class,
                () -> client.createClient("1", new CreateClientRequest()));

        assertTrue(ex.getMessage().contains("400"));
    }

    @Test
    void createClientThrowsInternalExceptionOnMalformedJsonResponse() {
        stubCreateClient(new ResponseEntity<>("{broken", HttpStatus.OK));

        assertThrows(InternalException.class, () -> client.createClient("1", new CreateClientRequest()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void getClientStatisticEncodesQueryParameterInUri() {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(GetClientStatisticResponse.class)))
                .thenReturn(new ResponseEntity<>(new GetClientStatisticResponse(), HttpStatus.OK));

        client.getClientStatistic(77L, "Имя с пробелом");

        ArgumentCaptor<URI> uriCaptor = ArgumentCaptor.forClass(URI.class);
        verify(restTemplate).exchange(uriCaptor.capture(), eq(HttpMethod.GET), any(HttpEntity.class), eq(GetClientStatisticResponse.class));
        String uri = uriCaptor.getValue().toString();
        assertTrue(uri.startsWith("http://backend:8080/clients/stat?clientName="), uri);
        assertTrue(uri.contains("%20") || uri.contains("+%D") || uri.contains("%D0"), uri);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getClientStatisticReturnsNullBodyOnNotFoundException() {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(GetClientStatisticResponse.class)))
                .thenThrow(HttpClientErrorException.create(HttpStatus.NOT_FOUND, "NF", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));

        assertNull(client.getClientStatistic(77L, "Имя"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void getClientStatisticThrowsUserFriendlyWithServerMessageOnInternalServerError() {
        HttpServerErrorException serverError = HttpServerErrorException.create(
                HttpStatus.INTERNAL_SERVER_ERROR, "ISE", HttpHeaders.EMPTY,
                "{\"message\":\"База недоступна\"}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(GetClientStatisticResponse.class)))
                .thenThrow(serverError);

        UserFriendlyException ex = assertThrows(UserFriendlyException.class, () -> client.getClientStatistic(77L, "Иван"));

        assertEquals("База недоступна", ex.getMessage());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getClientStatisticThrowsInternalOnNonJsonServerErrorBody() {
        HttpServerErrorException serverError = HttpServerErrorException.create(
                HttpStatus.INTERNAL_SERVER_ERROR, "ISE", HttpHeaders.EMPTY, "<html>".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(GetClientStatisticResponse.class)))
                .thenThrow(serverError);

        assertThrows(InternalException.class, () -> client.getClientStatistic(77L, "Иван"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void getUserByUsernameReturnsResponseBodyOnSuccess() {
        GetUserResponse user = new GetUserResponse();
        user.setUserId(42L);
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(GetUserResponse.class)))
                .thenReturn(new ResponseEntity<>(user, HttpStatus.OK));
        GetUserRequest request = new GetUserRequest();
        request.setUsername("ivan");

        assertEquals(42L, client.getUserByUsername(request).getUserId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getUserByUsernameReturnsNullOn404Status() {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(GetUserResponse.class)))
                .thenReturn(new ResponseEntity<>(null, HttpStatus.NOT_FOUND));
        GetUserRequest request = new GetUserRequest();
        request.setUsername("ivan");

        assertNull(client.getUserByUsername(request));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pdfReportThrowsUserFriendlyWhenResourceBodyIsNull() {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(Resource.class)))
                .thenReturn(new ResponseEntity<>(null, HttpStatus.OK));

        assertThrows(UserFriendlyException.class, () -> client.getClientPdfReportInputStream(1L, "client",
                LocalDateTime.now(), LocalDateTime.now().plusDays(1)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pdfReportReturnsInputStreamOfResource() throws Exception {
        byte[] pdf = "PDFDATA".getBytes(StandardCharsets.UTF_8);
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(Resource.class)))
                .thenReturn(new ResponseEntity<>(new ByteArrayResource(pdf), HttpStatus.OK));

        InputStream stream = client.getClientPdfReportInputStream(1L, "client", LocalDateTime.now(), LocalDateTime.now().plusDays(1));

        assertEquals("PDFDATA", new String(stream.readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pdfReportWrapsIOExceptionInInternalException() throws Exception {
        Resource brokenResource = mock(Resource.class);
        when(brokenResource.getInputStream()).thenThrow(new IOException("disk error"));
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(Resource.class)))
                .thenReturn(new ResponseEntity<>(brokenResource, HttpStatus.OK));

        assertThrows(InternalException.class, () -> client.getClientPdfReportInputStream(1L, "client",
                LocalDateTime.now(), LocalDateTime.now().plusDays(1)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void getActiveClientsReturnsListBody() {
        List<ru.nesterov.bot.dto.GetActiveClientResponse> list = List.of(new ru.nesterov.bot.dto.GetActiveClientResponse());
        when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), any(ParameterizedTypeReference.class)))
                .thenReturn(new ResponseEntity<>(list, HttpStatus.OK));

        assertEquals(1, client.getActiveClients(10L).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void remainingPostEndpointsReturnResponseBodies() {
        properties.setGetIncomeAnalysisForMonthUrl("/income");
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(ru.nesterov.bot.dto.GetIncomeAnalysisForMonthResponse.class)))
                .thenReturn(new ResponseEntity<>(new ru.nesterov.bot.dto.GetIncomeAnalysisForMonthResponse(), HttpStatus.OK));

        assertNotNull(client.getIncomeAnalysisForMonth(7L, "JANUARY"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void getYearBusynessStatisticsReturnsResponseBody() {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(ru.nesterov.bot.dto.GetYearBusynessStatisticsResponse.class)))
                .thenReturn(new ResponseEntity<>(new ru.nesterov.bot.dto.GetYearBusynessStatisticsResponse(), HttpStatus.OK));

        assertNotNull(client.getYearBusynessStatistics(7L, 2026));
    }

    @Test
    @SuppressWarnings("unchecked")
    void getClientScheduleReturnsResponseBody() {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(ru.nesterov.bot.dto.ClientAllScheduleResponse.class)))
                .thenReturn(new ResponseEntity<>(new ru.nesterov.bot.dto.ClientAllScheduleResponse(), HttpStatus.OK));

        assertNotNull(client.getClientSchedule(7L, "Клиент", LocalDateTime.now(), LocalDateTime.now()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateClientReturnsResponseBody() {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientResponse.class)))
                .thenReturn(new ResponseEntity<>(new ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientResponse(), HttpStatus.OK));

        assertNotNull(client.updateClient(7L, new ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientRequest()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void makeEventsBackupReturnsResponseBody() {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(MakeEventsBackupResponse.class)))
                .thenReturn(new ResponseEntity<>(mock(MakeEventsBackupResponse.class), HttpStatus.OK));

        assertNotNull(client.makeEventsBackup(7L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteClientCallsDeleteMethodAndReturnsStatus() {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.DELETE), any(HttpEntity.class), eq(Void.class)))
                .thenReturn(new ResponseEntity<>(HttpStatus.OK));

        assertEquals(HttpStatus.OK, client.deleteClient(7L, "Клиент А").getStatusCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getUnpaidEventsReturnsListBody() {
        when(restTemplate.exchange(any(String.class), eq(HttpMethod.GET), any(HttpEntity.class), any(ParameterizedTypeReference.class)))
                .thenReturn(new ResponseEntity<>(List.of(new ru.nesterov.bot.dto.GetUnpaidEventsResponse()), HttpStatus.OK));

        assertEquals(1, client.getUnpaidEvents(7L).size());
    }

    private void stubCreateClient(ResponseEntity<String> response) {
        when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(response);
    }

    private void stubCreateClientThrows(RuntimeException exception) {
        when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenThrow(exception);
    }
}
