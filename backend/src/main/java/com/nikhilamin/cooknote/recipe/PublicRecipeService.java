package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.recipe.RecipeErrors.RecipeNotFoundException;
import com.nikhilamin.cooknote.recipe.RecipeQueryRepository.ExploreRow;
import com.nikhilamin.cooknote.recipe.dto.ExplorePage;
import com.nikhilamin.cooknote.recipe.dto.PublicRecipeResponse;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What anyone may read: public recipes only. Kept apart from {@link RecipeService}, whose lookups
 * are by owner, so the two paths cannot be mixed up (005 research R1).
 */
@Service
public class PublicRecipeService {

    private final RecipeQueryRepository queries;

    public PublicRecipeService(RecipeQueryRepository queries) {
        this.queries = queries;
    }

    /** One page of Explore (005 FR-012, FR-013, FR-017). */
    @Transactional(readOnly = true)
    public ExplorePage explore(ExploreQuery query) {
        List<ExploreRow> rows = queries.explorePage(query);
        boolean hasMore = rows.size() > query.size();
        List<ExploreRow> page = hasMore ? rows.subList(0, query.size()) : rows;
        String nextCursor = null;
        if (hasMore) {
            ExploreRow last = page.getLast();
            nextCursor = new KeysetCursor(last.publishedAt(), last.card().id()).encode();
        }
        return new ExplorePage(page.stream().map(ExploreRow::card).toList(), nextCursor);
    }

    /** One snapshot, so an edit or delete in progress cannot give a half-changed recipe. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublicRecipeResponse get(UUID id) {
        return queries.publicRecipe(id).orElseThrow(RecipeNotFoundException::new);
    }
}
