package com.nikhilamin.cooknote.profile;

import static com.nikhilamin.cooknote.profile.ProfileTestSupport.allIds;
import static com.nikhilamin.cooknote.profile.ProfileTestSupport.count;
import static com.nikhilamin.cooknote.profile.ProfileTestSupport.ids;
import static com.nikhilamin.cooknote.profile.ProfileTestSupport.recipesPath;
import static com.nikhilamin.cooknote.profile.ProfileTestSupport.rename;
import static com.nikhilamin.cooknote.profile.ProfileTestSupport.summaryPath;
import static com.nikhilamin.cooknote.profile.ProfileTestSupport.usernameOf;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.anonymous;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertPublicRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** A profile's list and count: order, paging and staying accurate (SC-003, SC-006). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class ProfileListIT {

    private static final Instant BASE = Instant.parse("2026-06-01T00:00:00Z");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private com.nikhilamin.cooknote.photo.PhotoStorageProperties photoStorage;

    private UUID publish(User owner, String name, int minute) {
        return insertPublicRecipe(jdbc, owner.id(), name, "VEG", BASE.plusSeconds(minute * 60L));
    }

    /** The expected list: the user's public recipes, newest published first, then by ID. */
    private List<UUID> publicIdsInOrder(User owner) {
        return jdbc.queryForList(
                "SELECT id FROM recipe WHERE owner_id = ? AND visibility = 'PUBLIC'"
                        + " ORDER BY published_at DESC, id DESC",
                UUID.class,
                owner.id());
    }

    private void assertMatches(ApiClient visitor, User owner) {
        String username = usernameOf(jdbc, owner.id());
        List<UUID> expected = publicIdsInOrder(owner);
        assertThat(allIds(visitor, username, 2)).containsExactlyElementsOf(expected);
        assertThat(count(visitor, username)).isEqualTo(expected.size());
    }

    private static void setVisibility(User owner, UUID recipe, String visibility) {
        assertThat(owner.client()
                        .put("/api/v1/recipes/" + recipe + "/visibility", Map.of("visibility", visibility))
                        .status())
                .isEqualTo(200);
    }

    @Test
    void listsAndCountsOnlyThisUsersPublicRecipesInPublishedOrder() {
        try (User owner = newUser(port, jdbc, "Lister");
                User other = newUser(port, jdbc, "Neighbour");
                ApiClient visitor = anonymous(port)) {
            UUID oldest = publish(owner, "Oldest", 1);
            UUID middle = publish(owner, "Middle", 2);
            UUID newest = publish(owner, "Newest", 3);
            insertRecipe(jdbc, owner.id(), "Private");
            publish(other, "Someone else's", 4);
            String username = usernameOf(jdbc, owner.id());

            assertThat(allIds(visitor, username, 50)).containsExactly(newest, middle, oldest);
            assertThat(count(visitor, username)).isEqualTo(3);
        }
    }

    /** 008 FR-011: profile cards carry the photo member; order and paging are unchanged by photos. */
    @Test
    void cardsCarryThePhotoMemberAndPagingIsUnchanged() {
        try (User owner = newUser(port, jdbc, "PhotoProfile");
                ApiClient visitor = anonymous(port)) {
            Map<UUID, UUID> photos = new java.util.HashMap<>();
            for (int n = 0; n < 5; n++) {
                UUID recipe = publish(owner, "Dish " + n, n);
                if (n % 2 == 1) {
                    photos.put(
                            recipe,
                            com.nikhilamin.cooknote.photo.PhotoTestSupport.insertPhoto(
                                    jdbc, photoStorage, owner.id(), recipe));
                }
            }

            assertMatches(visitor, owner);
            visitor.get(recipesPath(usernameOf(jdbc, owner.id())))
                    .json()
                    .path("items")
                    .forEach(item -> com.nikhilamin.cooknote.photo.PhotoTestSupport.assertPhotoMember(
                            item, photos.get(UUID.fromString(item.path("id").asString()))));
        }
    }

    @Test
    void pagesReturnEveryRecipeOnceWithTiesBrokenById() {
        try (User owner = newUser(port, jdbc, "Pager");
                ApiClient visitor = anonymous(port)) {
            for (int n = 0; n < 8; n++) {
                // Pairs share a published time.
                publish(owner, "Dish " + n, n / 2);
            }
            String username = usernameOf(jdbc, owner.id());

            assertThat(allIds(visitor, username, 3))
                    .containsExactlyElementsOf(publicIdsInOrder(owner))
                    .doesNotHaveDuplicates()
                    .hasSize(8);
        }
    }

    @Test
    void aUserWithOnlyPrivateRecipesHasAnEmptyProfile() {
        try (User owner = newUser(port, jdbc, "Quiet");
                ApiClient visitor = anonymous(port)) {
            insertRecipe(jdbc, owner.id(), "Hidden");
            String username = usernameOf(jdbc, owner.id());

            Response list = visitor.get(recipesPath(username));

            assertThat(count(visitor, username)).isZero();
            assertThat(list.json().path("items").size()).isZero();
            assertThat(list.json().path("nextCursor").isNull()).isTrue();
        }
    }

    @Test
    void publishingMakingPrivateAndDeletingShowAtOnce() {
        try (User owner = newUser(port, jdbc, "Changer");
                ApiClient visitor = anonymous(port)) {
            UUID kept = publish(owner, "Kept", 1);
            UUID added = insertRecipe(jdbc, owner.id(), "Added later");
            String username = usernameOf(jdbc, owner.id());
            assertMatches(visitor, owner);

            setVisibility(owner, added, "PUBLIC");
            assertThat(allIds(visitor, username, 50)).containsExactly(added, kept);
            assertMatches(visitor, owner);

            setVisibility(owner, added, "PRIVATE");
            assertThat(allIds(visitor, username, 50)).containsExactly(kept);
            assertMatches(visitor, owner);

            setVisibility(owner, added, "PUBLIC");
            assertThat(allIds(visitor, username, 50)).containsExactly(added, kept);

            assertThat(owner.client().delete("/api/v1/recipes/" + added).status())
                    .isEqualTo(204);
            assertThat(allIds(visitor, username, 50)).containsExactly(kept);
            assertMatches(visitor, owner);
        }
    }

    @Test
    void afterARenameTheProfileAnswersUnderTheNewNameOnly() {
        try (User owner = newUser(port, jdbc, "OldName");
                ApiClient visitor = anonymous(port)) {
            UUID first = publish(owner, "First", 1);
            UUID second = publish(owner, "Second", 2);
            String before = usernameOf(jdbc, owner.id());

            String after = rename(owner, "NewName");

            for (String path : List.of(summaryPath(before), recipesPath(before))) {
                Response gone = visitor.get(path);
                assertThat(gone.status()).isEqualTo(404);
                assertThat(gone.code()).isEqualTo("PROFILE_NOT_FOUND");
            }
            assertThat(visitor.get(summaryPath(after)).json().path("username").asString())
                    .isEqualTo(after);
            Response list = visitor.get(recipesPath(after));
            assertThat(ids(list.json())).containsExactly(second, first);
            list.json()
                    .path("items")
                    .forEach(item ->
                            assertThat(item.path("creatorUsername").asString()).isEqualTo(after));
            assertThat(visitor.get("/api/v1/public/recipes/" + first).status()).isEqualTo(200);
        }
    }

    @Test
    void makingARecipePrivateBetweenPagesNeitherRepeatsNorSkips() {
        try (User owner = newUser(port, jdbc, "Midway");
                ApiClient visitor = anonymous(port)) {
            UUID fourth = publish(owner, "Fourth", 1);
            UUID third = publish(owner, "Third", 2);
            UUID second = publish(owner, "Second", 3);
            UUID first = publish(owner, "First", 4);
            String username = usernameOf(jdbc, owner.id());
            Response page = visitor.get(recipesPath(username) + "?size=2");
            assertThat(ids(page.json())).containsExactly(first, second);

            // One already shown, one still to come.
            setVisibility(owner, second, "PRIVATE");
            setVisibility(owner, third, "PRIVATE");

            Response next = visitor.get(recipesPath(username) + "?size=2&cursor="
                    + page.json().path("nextCursor").asString());
            assertThat(ids(next.json())).containsExactly(fourth);
        }
    }
}
