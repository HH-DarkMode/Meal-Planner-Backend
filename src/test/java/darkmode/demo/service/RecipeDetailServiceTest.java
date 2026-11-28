package darkmode.demo.service;

import darkmode.demo.entity.Recipe;
import darkmode.demo.entity.RecipeIngredient;
import darkmode.demo.repository.RecipeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RecipeDetailServiceTest {

    private RecipeRepository recipeRepository;
    private RecipeDetailService service;

    @BeforeEach
    void setUp() {
        recipeRepository = mock(RecipeRepository.class);
        service = new RecipeDetailService(recipeRepository);
    }

    @Test
    void returnsRecipeDetailsWithFormattedIngredientsAndInstructions() {
        Recipe recipe = new Recipe();
        recipe.setRecipeId(7);
        recipe.setName("Soup");
        recipe.setUrl("/recipes/7");
        recipe.setServings(BigDecimal.valueOf(2));
        recipe.setInstructions("  Chop vegetables  |  Simmer  |  ");

        RecipeIngredient ingredient = new RecipeIngredient();
        ingredient.setQuantity(" 2 ");
        ingredient.setUnitOrig(" cups ");
        ingredient.setRawText(" carrot ");
        ingredient.setMisc(" diced ");
        RecipeIngredient ingredientWithoutQuantity = new RecipeIngredient();
        ingredientWithoutQuantity.setRawText("salt");
        recipe.setIngredients(List.of(ingredient, ingredientWithoutQuantity));
        when(recipeRepository.findById(7)).thenReturn(Optional.of(recipe));

        var result = service.find(7);

        assertThat(result.servings()).isEqualTo(2.0);
        assertThat(result.ingredients()).containsExactly("2 cups carrot, diced", "salt");
        assertThat(result.instructions()).containsExactly("Chop vegetables", "Simmer");
    }

    @Test
    void returnsNotFoundWhenRecipeDoesNotExist() {
        when(recipeRepository.findById(99)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.find(99))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void returnsEmptyInstructionsWhenRecipeHasNoInstructions() {
        Recipe recipe = new Recipe();
        recipe.setRecipeId(7);
        recipe.setInstructions("  ");
        when(recipeRepository.findById(7)).thenReturn(Optional.of(recipe));

        assertThat(service.find(7).instructions()).isEmpty();
    }
}
