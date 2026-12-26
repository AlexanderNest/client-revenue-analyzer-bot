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
        botProperties.setSecretToken("top-secret");
        client = new ClientRevenueAnalyzerIntegrationClient(restTemplate, properties, botProperties, new ObjectMapper());
    }

    @Test
    void createClientSuccessDeserializesBodyAndSendsSecretHeaders() {
        CreateClientResponse expected = CreateClientResponse.builder().name("ООО Ромашка").responseCode(200).build();
        when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(new ResponseEntity<>("{\"name\":\"ООО Ромашка\",\"responseCode\":200}", HttpStatus.OK));

        CreateClientResponse actual = client.createClient("12345", new CreateClientRequest());
        assertEquals(expected.getName(), actual.getName());
        assertEquals("http://backend:8080/clients/create", capturedUrlString());
        HttpEntity<?> entity = capturedEntity();
        assertEquals("top-secret", entity.getHeaders().getFirst("X-secret-token"));
        assertEquals("12345", entity.getHeaders().getFirst("X-username"));
    }

    @Test
    void createClientConflictResponseExtractsServerMessageOrUsesFallback() {
        when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(new ResponseEntity<>("{\"message\":\"Клиент уже существует в базе\"}", HttpStatus.CONFLICT));
        CreateClientResponse result = client.createClient("1", new CreateClientRequest());
        assertEquals(409, result.getResponseCode());
        assertEquals("Клиент уже существует в базе", result.getErrorMessage());

        HttpClientErrorException conflict = HttpClientErrorException.create(
                HttpStatus.CONFLICT, "Conflict", HttpHeaders.EMPTY, "не json".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenThrow(conflict);
        CreateClientResponse fallback = client.createClient("1", new CreateClientRequest());
        assertEquals(409, fallback.getResponseCode());
        assertEquals("Клиент уже существует", fallback.getErrorMessage());
    }

    @Test
    void createClientHandlesUnexpectedStatusAndBrokenJson() {
        when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(new ResponseEntity<>("{}", HttpStatus.BAD_REQUEST));
        UserFriendlyException ex = assertThrows(UserFriendlyException.class,
                () -> client.createClient("1", new CreateClientRequest()));
        assertTrue(ex.getMessage().contains("400"));

        when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(new ResponseEntity<>("{broken", HttpStatus.OK));
        assertThrows(InternalException.class, () -> client.createClient("1", new CreateClientRequest()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void getClientStatisticEncodesParamsAndHandlesNotFoundAndServerErrors() {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(GetClientStatisticResponse.class)))
                .thenThrow(HttpClientErrorException.create(HttpStatus.NOT_FOUND, "NF", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8))
                .thenReturn(new ResponseEntity<>(new GetClientStatisticResponse(), HttpStatus.OK));
        assertNull(client.getClientStatistic(77L, "Имя с пробелом"));

        ArgumentCaptor<URI> uriCaptor = ArgumentCaptor.forClass(URI.class);
        verify(restTemplate).exchange(uriCaptor.capture(), eq(HttpMethod.GET), any(HttpEntity.class), eq(GetClientStatisticResponse.class));
        String uri = uriCaptor.getValue().toString();
        assertTrue(uri.startsWith("http://backend:8080/clients/stat?clientName="));
        assertTrue(uri.contains("%20") || uri.contains("+%D") || uri.contains("%D0"), uri);

        HttpServerErrorException serverError = HttpServerErrorException.create(
                HttpStatus.INTERNAL_SERVER_ERROR, "ISE", HttpHeaders.EMPTY,
                "{\"message\":\"База недоступна\"}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(GetClientStatisticResponse.class)))
                .thenThrow(serverError);
        UserFriendlyException ex = assertThrows(UserFriendlyException.class, () -> client.getClientStatistic(77L, "Иван"));
        assertEquals("База недоступна", ex.getMessage());

        HttpServerErrorException brokenServerError = HttpServerErrorException.create(
                HttpStatus.INTERNAL_SERVER_ERROR, "ISE", HttpHeaders.EMPTY, "<html>".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(GetClientStatisticResponse.class)))
                .thenThrow(brokenServerError);
        assertThrows(InternalException.class, () -> client.getClientStatistic(77L, "Иван"));
    }

    @Test
    void getUserByUsernameReturnsBodyOrNullOnNotFound() {
        GetUserResponse user = new GetUserResponse();
        user.setUserId(42L);
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(GetUserResponse.class)))
                .thenReturn(new ResponseEntity<>(user, HttpStatus.OK))
                .thenReturn(new ResponseEntity<>(null, HttpStatus.NOT_FOUND));
        GetUserRequest request = new GetUserRequest();
        request.setUsername("ivan");
        assertEquals(42L, client.getUserByUsername(request).getUserId());
        assertNull(client.getUserByUsername(request));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pdfReportHandlesMissingResourceAndReturnsStream() throws Exception {
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(Resource.class)))
                .thenReturn(new ResponseEntity<>(null, HttpStatus.OK));
        assertThrows(UserFriendlyException.class, () -> client.getClientPdfReportInputStream(
                1L, "client", java.time.LocalDateTime.now(), java.time.LocalDateTime.now().plusDays(1)));

        byte[] pdf = "PDFDATA".getBytes(StandardCharsets.UTF_8);
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(Resource.class)))
                .thenReturn(new ResponseEntity<>(new ByteArrayResource(pdf), HttpStatus.OK));
        InputStream stream = client.getClientPdfReportInputStream(1L, "client",
                java.time.LocalDateTime.now(), java.time.LocalDateTime.now().plusDays(1));
        assertEquals("PDFDATA", new String(stream.readAllBytes(), StandardCharsets.UTF_8));

        Resource brokenResource = mock(Resource.class);
        when(brokenResource.getInputStream()).thenThrow(new IOException("disk error"));
        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(Resource.class)))
                .thenReturn(new ResponseEntity<>(brokenResource, HttpStatus.OK));
        assertThrows(InternalException.class, () -> client.getClientPdfReportInputStream(1L, "client",
                java.time.LocalDateTime.now(), java.time.LocalDateTime.now().plusDays(1)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listEndpointsReturnListBody() {
        List<ru.nesterov.bot.dto.GetActiveClientResponse> list = List.of(new ru.nesterov.bot.dto.GetActiveClientResponse());
        when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), any(ParameterizedTypeReference.class)))
                .thenReturn(new ResponseEntity<>(list, HttpStatus.OK));
        assertEquals(1, client.getActiveClients(10L).size());
    }

    private String capturedUrlString() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(restTemplate).exchange(captor.capture(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class));
        return captor.getValue();
    }

    private HttpEntity<?> capturedEntity() {
        ArgumentCaptor<HttpEntity> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).exchange(any(String.class), eq(HttpMethod.POST), captor.capture(), eq(String.class));
        return captor.getValue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void remainingPublicEndpointsDelegateWithExpectedUrlsAndMethods() {
        properties.setGetIncomeAnalysisForMonthUrl("/income");
        properties.setGetYearBusynessStatisticsUrl("/year");
        properties.setGetScheduleUrl("/schedule");
        properties.setClientUpdateUrl("/clients/update");
        properties.setGetUnpaidEventsUrl("/unpaid");
        properties.setClientUrl("/client");

        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(ru.nesterov.bot.dto.GetIncomeAnalysisForMonthResponse.class)))
                .thenReturn(new ResponseEntity<>(new ru.nesterov.bot.dto.GetIncomeAnalysisForMonthResponse(), HttpStatus.OK));
        assertNotNull(client.getIncomeAnalysisForMonth(7L, "JANUARY"));

        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(ru.nesterov.bot.dto.GetYearBusynessStatisticsResponse.class)))
                .thenReturn(new ResponseEntity<>(new ru.nesterov.bot.dto.GetYearBusynessStatisticsResponse(), HttpStatus.OK));
        assertNotNull(client.getYearBusynessStatistics(7L, 2026));

        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(ru.nesterov.bot.dto.ClientAllScheduleResponse.class)))
                .thenReturn(new ResponseEntity<>(new ru.nesterov.bot.dto.ClientAllScheduleResponse(), HttpStatus.OK));
        assertNotNull(client.getClientSchedule(7L, "Клиент", java.time.LocalDateTime.now(), java.time.LocalDateTime.now()));

        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientResponse.class)))
                .thenReturn(new ResponseEntity<>(new ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientResponse(), HttpStatus.OK));
        assertNotNull(client.updateClient(7L, new ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientRequest()));

        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(MakeEventsBackupResponse.class)))
                .thenReturn(new ResponseEntity<>(mock(MakeEventsBackupResponse.class), HttpStatus.OK));
        assertNotNull(client.makeEventsBackup(7L));

        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.DELETE), any(HttpEntity.class), eq(Void.class)))
                .thenReturn(new ResponseEntity<>(HttpStatus.OK));
        assertEquals(HttpStatus.OK, client.deleteClient(7L, "Клиент А").getStatusCode());

        when(restTemplate.exchange(any(String.class), eq(HttpMethod.GET), any(HttpEntity.class), any(ParameterizedTypeReference.class)))
                .thenReturn(new ResponseEntity<>(List.of(new ru.nesterov.bot.dto.GetUnpaidEventsResponse()), HttpStatus.OK));
        assertEquals(1, client.getUnpaidEvents(7L).size());
    }
}
