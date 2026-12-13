package com.nikhilamin.cooknote.photo;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Helpers for photo integration tests (reusing {@code RecipeTestSupport} and {@link ApiClient}):
 * photos inserted directly, image requests returning raw bytes, multipart requests with the CSRF
 * header, and the files under one owner's folder. Tests only ever look at their own owners' folders.
 */
public final class PhotoTestSupport {

    /** Display size of photos inserted by {@link #insertPhoto}. */
    public static final int WIDTH = 160;

    public static final int HEIGHT = 120;

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private PhotoTestSupport() {}

    // --- Photos inserted directly ------------------------------------------------------------------

    /** A stored photo: a row and both files, for tests that do not exercise upload. */
    public static UUID insertPhoto(JdbcTemplate jdbc, PhotoStorageProperties storage, UUID owner, UUID recipe) {
        UUID photoId = UUID.randomUUID();
        Path folder = storage.root().resolve(owner.toString()).resolve(recipe.toString());
        try {
            Files.createDirectories(folder);
            Files.write(folder.resolve(photoId + "-display.webp"), TestImages.webp(WIDTH, HEIGHT));
            Files.write(folder.resolve(photoId + "-thumbnail.webp"), TestImages.webp(WIDTH / 4, HEIGHT / 4));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        jdbc.update(
                "INSERT INTO recipe_photo (recipe_id, id, width, height, created_at) VALUES (?, ?, ?, ?, ?)",
                recipe,
                photoId,
                WIDTH,
                HEIGHT,
                Timestamp.from(Instant.now()));
        return photoId;
    }

    /** The recipe's photo ID, if it has one. */
    public static Optional<UUID> photoIdOf(JdbcTemplate jdbc, UUID recipe) {
        return jdbc.queryForList("SELECT id FROM recipe_photo WHERE recipe_id = ?", UUID.class, recipe).stream()
                .findFirst();
    }

    public static int photoRows(JdbcTemplate jdbc, UUID recipe) {
        return jdbc.queryForObject("SELECT count(*) FROM recipe_photo WHERE recipe_id = ?", Integer.class, recipe);
    }

    // --- Files -------------------------------------------------------------------------------------------

    /** Every file under the owner's folder, as {@code recipe/name}, sorted. */
    public static List<String> files(PhotoStorageProperties storage, UUID owner) {
        Path folder = storage.root().resolve(owner.toString());
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(folder)) {
            return walk.filter(Files::isRegularFile)
                    .map(path -> folder.relativize(path).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static Path ownerFolder(PhotoStorageProperties storage, UUID owner) {
        return storage.root().resolve(owner.toString());
    }

    // --- Image requests ----------------------------------------------------------------------------------

    /** A response with the body as bytes. */
    public record Fetched(int status, HttpHeaders headers, byte[] body) {

        public Optional<String> header(String name) {
            return headers.firstValue(name);
        }

        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }

    /** GET of a photo address, signed in as {@code client}'s session or anonymously when null. */
    public static Fetched fetch(int port, String path, @Nullable ApiClient client) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", "image/avif,image/webp,*/*")
                .GET();
        if (client != null && client.sessionCookie().isPresent()) {
            request.header(
                    "Cookie",
                    ApiClient.SESSION_COOKIE + "=" + client.sessionCookie().get());
        }
        try {
            HttpResponse<byte[]> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
            return new Fetched(response.statusCode(), response.headers(), response.body());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    public static String displayPath(UUID photoId) {
        return "/api/v1/photos/" + photoId + "/display";
    }

    public static String thumbnailPath(UUID photoId) {
        return "/api/v1/photos/" + photoId + "/thumbnail";
    }

    // --- Multipart requests ------------------------------------------------------------------------------

    /** One part of a multipart body. */
    public record Part(String name, @Nullable String fileName, String contentType, byte[] bytes) {

        public static Part photo(byte[] bytes, String contentType) {
            return new Part("photo", "dish-photo.jpg", contentType, bytes);
        }

        public static Part photo(byte[] bytes, String contentType, String fileName) {
            return new Part("photo", fileName, contentType, bytes);
        }

        public static Part json(String name, String json) {
            return new Part(name, null, "application/json", json.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** A multipart request with the client's cookies and its CSRF token in X-XSRF-TOKEN. */
    public static Response multipart(ApiClient client, String method, String path, Part... parts) {
        return multipart(client, method, path, true, parts);
    }

    public static Response multipart(ApiClient client, String method, String path, boolean csrf, Part... parts) {
        if (client.csrfToken().isEmpty()) {
            client.get("/api/v1/session");
        }
        String boundary = "----cooknote-test-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (Part part : parts) {
            StringBuilder head = new StringBuilder("--")
                    .append(boundary)
                    .append("\r\nContent-Disposition: form-data; name=\"")
                    .append(part.name())
                    .append('"');
            if (part.fileName() != null) {
                head.append("; filename=\"").append(part.fileName()).append('"');
            }
            head.append("\r\nContent-Type: ").append(part.contentType()).append("\r\n\r\n");
            body.writeBytes(head.toString().getBytes(StandardCharsets.UTF_8));
            body.writeBytes(part.bytes());
            body.writeBytes("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        body.writeBytes(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        List<String> cookies = new ArrayList<>();
        client.sessionCookie().ifPresent(value -> cookies.add(ApiClient.SESSION_COOKIE + "=" + value));
        client.csrfToken().ifPresent(value -> cookies.add(ApiClient.CSRF_COOKIE + "=" + value));
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(client.baseUrl() + path))
                .header("Accept", "application/json, application/problem+json")
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .method(method, HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        if (!cookies.isEmpty()) {
            request.header("Cookie", String.join("; ", cookies));
        }
        if (csrf) {
            request.header(ApiClient.CSRF_HEADER, client.csrfToken().orElseThrow());
        }
        try {
            HttpResponse<String> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
            return new Response(response.statusCode(), response.headers(), response.body());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    /** {@code PUT /api/v1/recipes/{id}/photo} with one photo part. */
    public static Response putPhoto(ApiClient client, Object recipeId, byte[] bytes, String contentType) {
        Response response =
                multipart(client, "PUT", "/api/v1/recipes/" + recipeId + "/photo", Part.photo(bytes, contentType));
        return response;
    }

    /**
     * Asserts a response item's {@code photo} member (data-model.md "RecipePhoto"): null without a
     * photo, otherwise the two addresses and the display size of a photo from {@link #insertPhoto}.
     */
    public static void assertPhotoMember(tools.jackson.databind.JsonNode item, @Nullable UUID photoId) {
        assertThat(item.has("photo")).as("photo member in %s", item).isTrue();
        tools.jackson.databind.JsonNode photo = item.path("photo");
        if (photoId == null) {
            assertThat(photo.isNull()).as("photo of %s", item).isTrue();
            return;
        }
        assertThat(photo.propertyNames()).containsExactlyInAnyOrder("thumbnailUrl", "displayUrl", "width", "height");
        assertThat(photo.path("thumbnailUrl").asString()).isEqualTo(thumbnailPath(photoId));
        assertThat(photo.path("displayUrl").asString()).isEqualTo(displayPath(photoId));
        assertThat(photo.path("width").asInt()).isEqualTo(WIDTH);
        assertThat(photo.path("height").asInt()).isEqualTo(HEIGHT);
    }

    /** Asserts a successful image response and returns its bytes. */
    public static byte[] servedImage(Fetched fetched) {
        assertThat(fetched.status()).as(fetched.text()).isEqualTo(200);
        assertThat(fetched.header("Content-Type")).hasValue("image/webp");
        return fetched.body();
    }
}
