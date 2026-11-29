package darkmode.demo.mealplan;

import darkmode.demo.dto.StreakSummaryDto;
import darkmode.demo.dto.WeekPlanDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MealPlanControllerTest {

    private MealPlanService mealPlanService;
    private WeekPlanService weekPlanService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mealPlanService = mock(MealPlanService.class);
        weekPlanService = mock(WeekPlanService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(
                new MealPlanController(mealPlanService, weekPlanService)).build();
    }

    @Test
    void getWeekPassesStartAndBrowserDateToService() throws Exception {
        LocalDate start = LocalDate.of(2026, 11, 23);
        LocalDate today = LocalDate.of(2026, 11, 25);
        when(weekPlanService.getWeek(start, today, null))
                .thenReturn(new WeekPlanDto(start, List.of("Breakfast"), List.of()));

        mockMvc.perform(get("/api/meal-plan/week")
                        .param("start", start.toString())
                        .param("today", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.start").value(start.toString()))
                .andExpect(jsonPath("$.mealTypes[0]").value("Breakfast"));

        verify(weekPlanService).getWeek(start, today, null);
    }

    @Test
    void getWeekRetriesAfterConcurrentSuggestionInsert() throws Exception {
        LocalDate start = LocalDate.of(2026, 11, 23);
        LocalDate today = LocalDate.of(2026, 11, 25);
        when(weekPlanService.getWeek(start, today, null))
                .thenThrow(new DataIntegrityViolationException("duplicate suggestion"))
                .thenReturn(new WeekPlanDto(start, List.of(), List.of()));

        mockMvc.perform(get("/api/meal-plan/week")
                        .param("start", start.toString())
                        .param("today", today.toString()))
                .andExpect(status().isOk());

        verify(weekPlanService, times(2)).getWeek(start, today, null);
    }

    @Test
    void getStreaksPassesOptionalBrowserDate() throws Exception {
        LocalDate today = LocalDate.of(2026, 11, 29);
        when(mealPlanService.getStreaks(null, today)).thenReturn(new StreakSummaryDto(3, 5));
        when(mealPlanService.getStreaks(null, null)).thenReturn(new StreakSummaryDto(0, 5));

        mockMvc.perform(get("/api/meal-plan/streaks").param("today", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current").value(3))
                .andExpect(jsonPath("$.longest").value(5));
        mockMvc.perform(get("/api/meal-plan/streaks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current").value(0));

        verify(mealPlanService).getStreaks(null, today);
        verify(mealPlanService).getStreaks(null, null);
    }

    @Test
    void getSelectionsRequiresAndPassesDateRange() throws Exception {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);
        when(mealPlanService.getSelections(from, to, null)).thenReturn(List.of());

        mockMvc.perform(get("/api/meal-plan/selections")
                        .param("from", from.toString())
                        .param("to", to.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        verify(mealPlanService).getSelections(from, to, null);
    }

    @Test
    void mealActionsAreDelegatedToTheirServices() throws Exception {
        LocalDate date = LocalDate.of(2026, 11, 29);
        String json = """
                {"date":"2026-11-29","mealType":"Lunch","accepted":true}
                """;

        mockMvc.perform(patch("/api/meal-plan/selections/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/meal-plan/selections/eaten")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-29\",\"mealType\":\"Lunch\",\"eaten\":true}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/meal-plan/day/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-29\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/meal-plan/selections/reroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-29\",\"mealType\":\"Lunch\",\"today\":\"2026-11-29\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/meal-plan/selections")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-29\",\"mealType\":\"Lunch\",\"recipeId\":7}"))
                .andExpect(status().isOk());

        verify(weekPlanService).setAccepted(date, "Lunch", true, null);
        verify(mealPlanService).updateEatenStatus(date, "Lunch", true, null);
        verify(weekPlanService).acceptDay(date, null);
        verify(weekPlanService).reroll(date, "Lunch", date, null);
        verify(mealPlanService).selectMeal("Lunch", 7, date, null);
    }

    @Test
    void getMealTypesDelegatesToWeekPlanService() throws Exception {
        when(weekPlanService.mealTypes(null)).thenReturn(List.of("Breakfast", "Dinner"));

        mockMvc.perform(get("/api/meal-plan/meal-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("Breakfast"))
                .andExpect(jsonPath("$[1]").value("Dinner"));

        verify(weekPlanService).mealTypes(null);
    }
}
