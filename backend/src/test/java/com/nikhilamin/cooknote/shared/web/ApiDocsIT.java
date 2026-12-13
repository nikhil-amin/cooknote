package com.nikhilamin.cooknote.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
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
    void openApiDocumentListsTheAccountSubmissionRecipeExploreAndBookmarkEndpoints() throws Exception {
        JsonNode paths =
                JsonMapper.builder().build().readTree(fetchDocs().body()).path("paths");

        Map<String, List<String>> expected = Map.ofEntries(
                Map.entry("/api/v1/session", List.of("get", "post", "delete")),
                Map.entry("/api/v1/accounts", List.of("post")),
                Map.entry("/api/v1/account", List.of("get")),
                Map.entry("/api/v1/account/username-availability", List.of("get")),
                Map.entry("/api/v1/account/username", List.of("put")),
                Map.entry("/api/v1/account/password", List.of("put")),
                Map.entry("/api/v1/account/deletion", List.of("post")),
                Map.entry("/api/v1/submissions", List.of("post", "get")),
                Map.entry("/api/v1/submissions/{id}", List.of("get", "put", "delete")),
                Map.entry("/api/v1/submissions/{id}/retry", List.of("post")),
                Map.entry("/api/v1/recipes", List.of("get")),
                Map.entry("/api/v1/recipes/{id}", List.of("get", "put", "delete")),
                Map.entry("/api/v1/recipes/{id}/visibility", List.of("put")),
                Map.entry("/api/v1/public/recipes", List.of("get")),
                Map.entry("/api/v1/public/recipes/{id}", List.of("get")),
                Map.entry("/api/v1/bookmarks", List.of("get")),
                Map.entry("/api/v1/public/profiles/{username}", List.of("get")),
                Map.entry("/api/v1/public/profiles/{username}/recipes", List.of("get")),
                Map.entry("/api/v1/recipes/{id}/photo", List.of("put", "delete")),
                Map.entry("/api/v1/photos/{photoId}/{variant}", List.of("get")),
                Map.entry("/api/v1/bookmarks/{recipeId}", List.of("get", "put", "delete")),
                Map.entry("/api/v1/admin/dashboard", List.of("get")),
                Map.entry("/api/v1/admin/submissions", List.of("get")),
                Map.entry("/api/v1/admin/submissions/{id}", List.of("get")),
                Map.entry("/api/v1/admin/submissions/{id}/status", List.of("get")),
                Map.entry("/api/v1/admin/submissions/{id}/retry", List.of("post")));
        int count = 0;
        for (Map.Entry<String, List<String>> entry : expected.entrySet()) {
            for (String method : entry.getValue()) {
                JsonNode operation = paths.path(entry.getKey()).path(method);
                assertThat(operation.isMissingNode())
                        .as("%s %s documented", method, entry.getKey())
                        .isFalse();
                assertThat(operation.path("summary").asString())
                        .as("%s %s summary", method, entry.getKey())
                        .isNotBlank();
                count++;
            }
        }
        assertThat(count).isEqualTo(36);
        for (String path : expected.keySet().stream()
                .filter(key -> key.startsWith("/api/v1/admin/"))
                .toList()) {
            JsonNode operation = paths.path(path).path(expected.get(path).getFirst());
            assertThat(operation.path("tags").get(0).asString()).as(path).isEqualTo("Admin");
        }
        for (String path :
                List.of("/api/v1/public/profiles/{username}", "/api/v1/public/profiles/{username}/recipes")) {
            assertThat(paths.path(path).path("get").path("tags").get(0).asString())
                    .isEqualTo("Profiles");
        }
        for (String method : List.of("get", "put", "delete")) {
            assertThat(paths.path("/api/v1/bookmarks/{recipeId}")
                            .path(method)
                            .path("tags")
                            .get(0)
                            .asString())
                    .isEqualTo("Saved recipes");
        }
        assertThat(paths.path("/api/v1/recipes").path("get").path("tags").get(0).asString())
                .isEqualTo("Recipes");
        for (String method : List.of("get", "put", "delete")) {
            assertThat(paths.path("/api/v1/recipes/{id}")
                            .path(method)
                            .path("tags")
                            .get(0)
                            .asString())
                    .isEqualTo("Recipes");
        }
        assertThat(paths.path("/api/v1/recipes/{id}/visibility")
                        .path("put")
                        .path("tags")
                        .get(0)
                        .asString())
                .isEqualTo("Recipes");
        for (String path : List.of("/api/v1/public/recipes", "/api/v1/public/recipes/{id}")) {
            assertThat(paths.path(path).path("get").path("tags").get(0).asString())
                    .isEqualTo("Explore");
        }
    }

    /** 008: the multipart bodies and the photo member are documented. */
    @Test
    void openApiDocumentDescribesRecipePhotos() throws Exception {
        JsonNode doc = JsonMapper.builder().build().readTree(fetchDocs().body());
        JsonNode paths = doc.path("paths");

        assertThat(paths.has("/api/v1/submissions/{id}/recipe")).isFalse();
        JsonNode addBody = paths.path("/api/v1/submissions")
                .path("post")
                .path("requestBody")
                .path("content");
        assertThat(addBody.has("application/json")).as("JSON add body").isTrue();
        JsonNode addParts = addBody.path("multipart/form-data").path("schema").path("properties");
        assertThat(addParts.has("entry")).as("entry part").isTrue();
        assertThat(addParts.has("photo")).as("photo part").isTrue();
        JsonNode editParts = paths.path("/api/v1/submissions/{id}")
                .path("put")
                .path("requestBody")
                .path("content")
                .path("multipart/form-data")
                .path("schema")
                .path("properties");
        assertThat(editParts.has("entry")).as("entry part of edit").isTrue();
        assertThat(editParts.has("photo")).as("photo part of edit").isTrue();
        JsonNode putParts = paths.path("/api/v1/recipes/{id}/photo")
                .path("put")
                .path("requestBody")
                .path("content")
                .path("multipart/form-data")
                .path("schema")
                .path("properties");
        assertThat(putParts.has("photo")).as("photo part of PUT").isTrue();
        assertThat(paths.path("/api/v1/photos/{photoId}/{variant}")
                        .path("get")
                        .path("tags")
                        .get(0)
                        .asString())
                .isEqualTo("Photos");

        JsonNode schemas = doc.path("components").path("schemas");
        for (String schema :
                List.of("RecipeResponse", "RecipeSummary", "PublicRecipeResponse", "PublicRecipeSummary")) {
            assertThat(schemas.path(schema).path("properties").has("photo"))
                    .as("%s.photo", schema)
                    .isTrue();
        }
        assertThat(schemas.path("RecipePhoto").path("properties").propertyNames())
                .containsExactlyInAnyOrder("thumbnailUrl", "displayUrl", "width", "height");
    }

    /** 009: the role is part of the account, so clients can send an administrator to their area. */
    @Test
    void openApiDocumentDescribesTheAccountRole() throws Exception {
        JsonNode schemas = JsonMapper.builder()
                .build()
                .readTree(fetchDocs().body())
                .path("components")
                .path("schemas");

        assertThat(schemas.path("AccountResponse").path("properties").has("role"))
                .isTrue();
    }

    private HttpResponse<String> fetchDocs() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs"))
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }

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
