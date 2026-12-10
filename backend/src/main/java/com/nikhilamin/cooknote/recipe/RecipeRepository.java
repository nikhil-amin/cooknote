package com.nikhilamin.cooknote.recipe;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecipeRepository extends JpaRepository<Recipe, UUID> {

    Optional<Recipe> findBySourceSubmissionId(UUID sourceSubmissionId);
}
