package darkmode.demo.service;

import darkmode.demo.dto.RecipeSearchRequest;
import darkmode.demo.dto.RecipeSummaryDto;
import darkmode.demo.entity.Recipe;
import darkmode.demo.mealplan.MealSlots.MealSlot;
import darkmode.demo.repository.RecipeRepository;
import darkmode.demo.repository.RecipeRepository.IngredientName;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reseptien haku ja ateriaehdotukset profiilin tavoitteiden pohjalta.
 * Ajatus: kalorit rajaavat hakua, makrot (proteiini, rasva, hiilihydraatit) vain
 * järjestävät tulokset, erikoisruokavaliot karsivat sopimattomat ja lopuksi
 * parhaiden joukosta arvotaan, jotta ehdotukset vaihtelevat.
 */
@Service
public class RecipeSearchService {

    /**
     * Profiilisivun ruokavaliovalinta -> Fineli specdiet-koodi.
     * "high-protein" ja "low-carb" puuttuvat tästä tarkoituksella: ne eivät ole ainesosakohtaisia
     * luokituksia vaan reseptin makrosuhteita, ja ne tarkistetaan SQL-kyselyssä.
     * Vegaanille käytetään Finelin vegaaniluokitusta, joten Finelin tunnistamat maitotuotteet ja
     * kananmuna karsiutuvat. Tunnistamattomista niistä näytetään korvausvinkki (ks. DietIngredientRules.isVeganSwap).
     */
    private static final Map<String, String> DIET_TO_SPECDIET_CODE = Map.of(
            "vegetarian", "LACOVEGE",
            "vegan", "VEGAN",
            "gluten-free", "GLUTFREE",
            "dairy-free", "MILKFREE"
    );

    /**
     * Kuinka monesta parhaasta osumasta arvotaan lopulliset ehdotukset. Iso joukko antaa
     * vaihtelua viikosta toiseen. Kaikki joukon reseptit ovat silti kaloriväliin sopivia,
     * ja makroiltaan ne ovat tavoitetta lähimpiä.
     */
    private static final int TOP_POOL_SIZE = 100;

    // Aterioiden energiaosuudet ovat MealSlots-taulukossa (paketti mealplan).

    private final RecipeRepository recipeRepository;

    /**
     * Ruokavalioon sopivien reseptien id:t muistissa ruokavalion mukaan (esim. "vegan" -> id:t).
     * ConcurrentHashMap, koska usea käyttäjä voi hakea yhtä aikaa. Tyhjenee, kun backend käynnistetään uudelleen.
     */
    private final Map<String, Set<Integer>> dietIdCache = new ConcurrentHashMap<>();

    public RecipeSearchService(RecipeRepository recipeRepository) {
        this.recipeRepository = recipeRepository;
    }

    /** Yksittainen haku: palauttaa size kpl arvottuja ehdotuksia parhaiden osumien joukosta. */
    public List<RecipeSummaryDto> search(RecipeSearchRequest request, int size) {
        return findSuggestions(request, null, size, resolveDietCompatibleIds(request.diets()));
    }

    /**
     * Viikkosuunnitelma: hakee yhdelle aterialle (esim. Lunch, 30 % päivän energiasta)
     * count kpl ERI reseptiä, yksi jokaiselle täytettävälle päivälle.
     *
     * @param daily             käyttäjän PÄIVÄtavoitteet profiilista
     * @param slot              ateria MealSlots-taulukosta (nimi, osuus, reseptikategoria)
     * @param count             montako reseptiä tarvitaan (= montako päivää täytetään)
     * @param dietCompatibleIds resolveDietCompatibleIds-metodin tulos (null = ei rajausta)
     * @param excludeRecipeIds  reseptit, joita EI ehdoteta (esim. viikolla jo käytetyt), jotta
     *                          samaa lounasta ei tule joka päivä
     * @return enintään count reseptiä. Vähemmän, jos sopivia ei ole tarpeeksi (esim. tiukka ruokavalio).
     */
    public List<Recipe> findRecipesForMeal(RecipeSearchRequest daily, MealSlot slot, int count,
                                           Set<Integer> dietCompatibleIds, Set<Integer> excludeRecipeIds) {
        return findMatchingRecipes(scaleToMeal(daily, slot.share()), slot.recipeCategory(), count,
                dietCompatibleIds, excludeRecipeIds);
    }

    /**
     * Onko käyttäjällä ruokavalio, joka tarkistetaan ainesosista (vegetarian, vegan, gluten-free, dairy-free)?
     * Silloin tuntemattomista ainesosista varoitetaan. high-protein ja low-carb tarkistetaan makroista,
     * joten niistä ei tule varoitusta. Nopea: ei tietokantakyselyä.
     */
    public static boolean hasIngredientBasedDiet(Set<String> diets) {
        return diets.stream().anyMatch(DIET_TO_SPECDIET_CODE::containsKey);
    }

    /** Skaalaa päivätavoitteet yhden aterian osuuteen (esim. 2000 kcal * 0.30 = 600 kcal). */
    private static RecipeSearchRequest scaleToMeal(RecipeSearchRequest daily, double share) {
        return new RecipeSearchRequest(
                scale(daily.calories(), share), scale(daily.protein(), share),
                scale(daily.fat(), share), scale(daily.carbs(), share),
                1, daily.tolerance(), daily.diets());
    }

    private static Double scale(Double value, double share) {
        return value == null ? null : value * share;
    }

    /** /api/recipes/search -haku: varsinainen haku tehdään findMatchingRecipes-metodissa. */
    private List<RecipeSummaryDto> findSuggestions(RecipeSearchRequest request, String category, int count,
                                                    Set<Integer> dietCompatibleIds) {
        return findMatchingRecipes(request, category, count, dietCompatibleIds, Set.of()).stream()
                .map(r -> toSummary(r, request.diets()))
                .toList();
    }

    /**
     * Haun vaiheet:
     * 1. Kalorit rajaavat (tietokannassa), makrot eivat rajaa.
     * 2. Erikoisruokavaliot karsivat reseptit, jotka eivat sovi (tuntemattomat
     *    ainesosat sallitaan, mutta niista tulee varoitus tulokseen).
     * 2b. Reseptit excludeRecipeIds-joukosta jätetään pois (viikolla jo käytetyt).
     * 3. Jarjestetaan makrojen mukaan: lahinna tavoitesuhdetta ensin.
     * 4. Parhaiden joukosta arvotaan count kpl, jotta ehdotukset vaihtelevat.
     *    Arvonta palauttaa aina ERI reseptit, joten 7 lounasta = 7 eri reseptiä.
     */
    private List<Recipe> findMatchingRecipes(RecipeSearchRequest request, String category, int count,
                                             Set<Integer> dietCompatibleIds, Set<Integer> excludeRecipeIds) {
        // 1. Kaloriväli per ateria: päivätavoite / aterioiden määrä, plusmiinus toleranssi.
        //    null tarkoittaa "ei rajoitusta" (jos tavoitetta ei annettu).
        Double minCalories = null;
        Double maxCalories = null;
        if (request.calories() != null) {
            double perMeal = request.calories() / request.mealsPerDay();
            minCalories = perMeal * (1 - request.tolerance());
            maxCalories = perMeal * (1 + request.tolerance());
        }

        // Haku tietokannasta: kalorit, ateriatyyppi sekä high-protein/low-carb -ehdot.
        List<Recipe> recipes = recipeRepository.searchByCalories(
                minCalories, maxCalories, category,
                request.diets().contains("high-protein"),
                request.diets().contains("low-carb")
        );

        // 2. Erikoisruokavaliot: pidetään vain reseptit, joiden id on sopivien joukossa.
        //    null = yhtään ruokavaliorajausta ei pyydetty, jolloin kaikki reseptit kelpaavat.
        //    (dietCompatibleIds lasketaan kutsujan toimesta kertaalleen, ks. search() ja WeekPlanService)
        if (dietCompatibleIds != null) {
            recipes = recipes.stream()
                    .filter(r -> dietCompatibleIds.contains(r.getRecipeId()))
                    .toList();
        }

        // 2b. Pois jo käytetyt reseptit, jotta sama resepti ei toistu viikolla.
        if (!excludeRecipeIds.isEmpty()) {
            recipes = recipes.stream()
                    .filter(r -> !excludeRecipeIds.contains(r.getRecipeId()))
                    .toList();
        }

        // 3. Järjestys makrojen mukaan (pienin etäisyys tavoitteeseen ensin) ja otetaan parhaat.
        //    Math.max varmistaa, että poolissa on vähintään count reseptiä.
        //    new ArrayList<>(...): toList() palauttaa muuttumattoman listan, mutta shuffle vaatii muutettavan.
        List<Recipe> topPool = new ArrayList<>(recipes.stream()
                .sorted(Comparator.comparingDouble(r -> macroDistance(r, request)))
                .limit(Math.max(TOP_POOL_SIZE, count))
                .toList());
        // 4. Arvonta: sama haku antaa joka kerta hieman eri ehdotuksia.
        Collections.shuffle(topPool);

        return topPool.stream().limit(count).toList();
    }

    /**
     * Kuinka kaukana reseptin makrojakauma on tavoitteesta (pienempi = parempi).
     * Verrataan osuuksia energiasta, ei grammoja: esim. "24 % energiasta
     * proteiinista". Energiakertoimet: proteiini 4, hiilihydraatti 4, rasva 9 kcal/g.
     * Ilman kalorien tavoitetta osuuksia ei voi laskea, jolloin kaikki reseptit ovat tasavertaisia.
     */
    private static double macroDistance(Recipe r, RecipeSearchRequest target) {
        if (target.calories() == null) {
            return 0;
        }
        double kcal = r.getKcalPerServing();
        double distance = 0;
        if (target.protein() != null) {
            distance += Math.abs(r.getProteinPerServing() * 4 / kcal - target.protein() * 4 / target.calories());
        }
        if (target.fat() != null) {
            distance += Math.abs(r.getFatPerServing() * 9 / kcal - target.fat() * 9 / target.calories());
        }
        if (target.carbs() != null) {
            distance += Math.abs(r.getCarbsPerServing() * 4 / kcal - target.carbs() * 4 / target.calories());
        }
        return distance;
    }

    /**
     * Palauttaa reseptien id-joukon, jotka sopivat KAIKKIIN pyydettyihin
     * specdiet-pohjaisiin ruokavalioihin (vegaani, gluteeniton, ...) leikkaamalla
     * joukot. Palauttaa null jos yhtaan specdiet-pohjaista ruokavaliota ei
     * pyydetty (= ei rajoitusta).
     *
     * public: viikkosuunnitelma laskee tämän KERRAN koko viikolle, koska
     * kysely on hidas (n. 1,5 s / ruokavalio). Lisäksi tulos pidetään muistissa (dietIdCache),
     * joten kysely ajetaan vain kerran per ruokavalio backendin käynnistyksen jälkeen.
     */
    public Set<Integer> resolveDietCompatibleIds(Set<String> diets) {
        Set<Integer> result = null;
        for (String dietId : diets) {
            String code = DIET_TO_SPECDIET_CODE.get(dietId);
            if (code == null) {
                continue;
            }
            // Kysely kestää n. 1,5 s, joten tulos pidetään muistissa: reseptit eivät muutu backendin
            // ajon aikana. computeIfAbsent ajaa kyselyn vain, jos ruokavaliota ei ole vielä muistissa.
            Set<Integer> idsForDiet = dietIdCache.computeIfAbsent(dietId, d -> Set.copyOf(
                    recipeRepository.findRecipeIdsCompatibleWithDiet(
                            code, DietIngredientRules.blockedPattern(d), DietIngredientRules.allowedPattern())));
            if (result == null) {
                result = new HashSet<>(idsForDiet); // kopio, koska retainAll muuttaa joukkoa
            } else {
                result.retainAll(idsForDiet);
            }
        }
        return result;
    }

    /**
     * Resepti -> JSON-vastauksen resepti. Mukana epävarmat ainesosat (⚠-varoitus) ja vegaanille
     * korvattavat ainesosat (🌱-vinkki). diets = käyttäjän ruokavaliot profiilista.
     * Public, jotta viikkonäkymä ja suosikit näyttävät saman varoituksen kuin reseptihaku.
     */
    public RecipeSummaryDto toSummary(Recipe r, Set<String> diets) {
        // Yksi lisäkysely per palautettava resepti (enintään size kpl), joten nopeus riittää.
        List<IngredientName> ingredients = recipeRepository.findIngredientNames(r.getRecipeId());
        List<String> veganSwaps = diets.contains("vegan") ? veganSwapIngredients(ingredients) : List.of();
        List<String> uncertain = uncertainIngredients(ingredients, veganSwaps);
        return new RecipeSummaryDto(
                r.getRecipeId(),
                r.getName(),
                r.getUrl(),
                r.getPrepTimeMin(),
                r.getCookTimeMin(),
                // Ravintoarvot ovat valmiiksi per annos (haku on jo karsinut reseptit ilman niitä).
                round(r.getKcalPerServing()),
                round(r.getProteinPerServing()),
                round(r.getFatPerServing()),
                round(r.getCarbsPerServing()),
                r.getNutritionSource(),
                uncertain,
                hasIngredientBasedDiet(diets) && !uncertain.isEmpty(),
                veganSwaps
        );
    }

    /**
     * Epävarmat ainesosat: tunnistamattomat, joista ei tiedetä, sopivatko ne ruokavalioon.
     * Mausteet ym. aina kasviperäiset jätetään pois, samoin vegaanin korvausvinkissä jo mainitut.
     */
    private static List<String> uncertainIngredients(List<IngredientName> ingredients, List<String> veganSwaps) {
        return ingredients.stream()
                .filter(i -> !i.getRecognized())
                .map(IngredientName::getIngredient)
                .filter(name -> !DietIngredientRules.isSafeForAllDiets(name) && !veganSwaps.contains(name))
                .toList();
    }

    /** Vegaanille korvattavat ainesosat (maitotuotteet, kananmuna, hunaja, liivate), kukin kerran. */
    private static List<String> veganSwapIngredients(List<IngredientName> ingredients) {
        return ingredients.stream()
                .map(IngredientName::getIngredient)
                .filter(DietIngredientRules::isVeganSwap)
                .distinct()
                .toList();
    }

    /** Pyöristää yhteen desimaaliin (esim. 723,84 -> 723,8). */
    private static Double round(Double value) {
        if (value == null) return null;
        return Math.round(value * 10) / 10.0;
    }
}
