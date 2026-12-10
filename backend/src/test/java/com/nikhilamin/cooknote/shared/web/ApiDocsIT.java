package com.nikhilamin.cooknote.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class ApiDocsIT {

    @LocalServerPort
    private int port;

    @Test
    void openApiDocumentDescribesStatusEndpoint() throws Exception {
        HttpResponse<String> response;
        try (HttpClient client = HttpClient.newHttpClient()) {
            response = client.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs"))
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        }

        assertThat(response.statusCode()).isEqualTo(200);

        JsonNode doc = JsonMapper.builder().build().readTree(response.body());
        assertThat(doc.path("info").path("title").asString()).isEqualTo("CookNote API");
        assertThat(doc.path("info").path("version").asString()).isEqualTo("v1");

        JsonNode responses =
                doc.path("paths").path("/api/v1/status").path("get").path("responses");
        assertThat(responses.has("200")).as("documents 200").isTrue();
        assertThat(responses.has("503")).as("documents 503").isTrue();
    }
}
