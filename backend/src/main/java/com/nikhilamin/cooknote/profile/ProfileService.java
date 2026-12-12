package com.nikhilamin.cooknote.profile;

import com.nikhilamin.cooknote.account.UsernamePolicy;
import com.nikhilamin.cooknote.profile.ProfileErrors.ProfileNotFoundException;
import com.nikhilamin.cooknote.profile.ProfileQueryRepository.ProfileRecipeRow;
import com.nikhilamin.cooknote.profile.ProfileQueryRepository.ProfileRow;
import com.nikhilamin.cooknote.profile.dto.ProfileRecipesPage;
import com.nikhilamin.cooknote.profile.dto.ProfileSummary;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What anyone may read about a user (FR-001 to FR-007). */
@Service
public class ProfileService {

    private final ProfileQueryRepository queries;
    private final UsernamePolicy usernames;

    ProfileService(ProfileQueryRepository queries, UsernamePolicy usernames) {
        this.queries = queries;
        this.usernames = usernames;
    }

    @Transactional(readOnly = true)
    public ProfileSummary summary(String username) {
        return find(username).summary();
    }

    /** One page of the user's published recipes. A missing profile is reported before bad paging. */
    @Transactional(readOnly = true)
    public ProfileRecipesPage recipes(String username, @Nullable String cursor, @Nullable Integer size) {
        ProfileRow profile = find(username);
        ProfileRecipesQuery query = ProfileRecipesQuery.of(cursor, size);
        List<ProfileRecipeRow> rows = queries.recipesPage(profile.id(), query);
        boolean hasMore = rows.size() > query.size();
        List<ProfileRecipeRow> page = hasMore ? rows.subList(0, query.size()) : rows;
        String nextCursor = null;
        if (hasMore) {
            ProfileRecipeRow last = page.getLast();
            nextCursor = new KeysetCursor(last.publishedAt(), last.card().id()).encode();
        }
        return new ProfileRecipesPage(page.stream().map(ProfileRecipeRow::card).toList(), nextCursor);
    }

    /** A value no username could be is not looked up (research R3). */
    private ProfileRow find(String username) {
        if (!usernames.isValid(username)) {
            throw new ProfileNotFoundException();
        }
        return queries.find(username).orElseThrow(ProfileNotFoundException::new);
    }
}
