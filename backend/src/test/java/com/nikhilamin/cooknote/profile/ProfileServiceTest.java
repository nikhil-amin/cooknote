package com.nikhilamin.cooknote.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nikhilamin.cooknote.account.UsernamePolicy;
import com.nikhilamin.cooknote.profile.ProfileErrors.ProfileNotFoundException;
import com.nikhilamin.cooknote.profile.ProfileQueryRepository.ProfileRecipeRow;
import com.nikhilamin.cooknote.profile.ProfileQueryRepository.ProfileRow;
import com.nikhilamin.cooknote.profile.dto.ProfileRecipesPage;
import com.nikhilamin.cooknote.profile.dto.ProfileSummary;
import com.nikhilamin.cooknote.recipe.dto.PublicRecipeSummary;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The address check comes before any query (research R3), and the next cursor (research R7). */
class ProfileServiceTest {

    private final ProfileQueryRepository queries = mock(ProfileQueryRepository.class);
    private final ProfileService service = new ProfileService(queries, new UsernamePolicy());

    private static ProfileRecipeRow row(int minute) {
        return new ProfileRecipeRow(
                new PublicRecipeSummary(UUID.randomUUID(), "Dal " + minute, "VEG", 30, "asha", null),
                Instant.parse("2026-12-01T10:00:00Z").plusSeconds(minute * 60L));
    }

    private void knownUser() {
        when(queries.find("asha"))
                .thenReturn(Optional.of(new ProfileRow(UUID.randomUUID(), new ProfileSummary("asha", 3))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "abcdefghijklmnopqrstuvwxyz12345", "a-b", ""})
    void refusesAMalformedAddressWithoutAQuery(String username) {
        assertThatThrownBy(() -> service.summary(username)).isInstanceOf(ProfileNotFoundException.class);
        assertThatThrownBy(() -> service.recipes(username, null, null)).isInstanceOf(ProfileNotFoundException.class);

        verifyNoInteractions(queries);
    }

    @Test
    void reportsAnUnknownUsernameAsNotFoundEvenWithBadPaging() {
        when(queries.find("nobody")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.summary("nobody")).isInstanceOf(ProfileNotFoundException.class);
        assertThatThrownBy(() -> service.recipes("nobody", "bad", 0)).isInstanceOf(ProfileNotFoundException.class);
    }

    @Test
    void buildsTheNextCursorFromTheLastRowOfAFullPage() {
        knownUser();
        ProfileRecipeRow newest = row(3);
        ProfileRecipeRow middle = row(2);
        when(queries.recipesPage(any(), any())).thenReturn(List.of(newest, middle, row(1)));

        ProfileRecipesPage page = service.recipes("asha", null, 2);

        assertThat(page.items()).containsExactly(newest.card(), middle.card());
        assertThat(page.nextCursor())
                .isEqualTo(new KeysetCursor(middle.publishedAt(), middle.card().id()).encode());
    }

    @Test
    void hasNoNextCursorWithoutAnExtraRow() {
        knownUser();
        when(queries.recipesPage(any(), any())).thenReturn(List.of(row(2), row(1)));

        assertThat(service.recipes("asha", null, 2).nextCursor()).isNull();
    }
}
