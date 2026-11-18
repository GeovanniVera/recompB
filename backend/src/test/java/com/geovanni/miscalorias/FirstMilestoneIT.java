package com.geovanni.miscalorias;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.geovanni.miscalorias.auth.domain.AppUser;
import com.geovanni.miscalorias.auth.repository.AppUserRepository;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.daily.repository.DailyLogRepository;
import com.geovanni.miscalorias.daily.service.DailyLogService;
import com.geovanni.miscalorias.daily.web.dto.DailySummaryResponse;
import com.geovanni.miscalorias.daily.web.dto.OffPlanEntryRequest;
import com.geovanni.miscalorias.nutritionplan.domain.PlanStatus;
import com.geovanni.miscalorias.nutritionplan.service.NutritionPlanService;
import com.geovanni.miscalorias.nutritionplan.web.dto.CreatePlanProposalRequest;
import com.geovanni.miscalorias.nutritionplan.web.dto.NutritionPlanResponse;
import com.geovanni.miscalorias.profile.domain.Sex;
import com.geovanni.miscalorias.profile.domain.UserProfile;
import com.geovanni.miscalorias.profile.repository.UserProfileRepository;

/**
 * First verifiable milestone (DOC-05, section 10), end to end against MySQL 8.4:
 *
 * <ol>
 *   <li>Confirm plan v1 and log day 1, linked to v1.</li>
 *   <li>Confirm plan v2 and read day 1 again: it keeps v1 goals.</li>
 *   <li>Create day 2: it uses v2 goals.</li>
 *   <li>Plan history keeps v1 and v2 intact.</li>
 *   <li>GET of a non-existent day inserts no rows.</li>
 * </ol>
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.notifications.enabled=false"
})
class FirstMilestoneIT {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    @Autowired
    private Flyway flyway;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private NutritionPlanService planService;
    @Autowired
    private DailyLogService dailyLogService;
    @Autowired
    private AppUserRepository userRepository;
    @Autowired
    private UserProfileRepository profileRepository;
    @Autowired
    private DailyLogRepository dailyLogRepository;
    @Autowired
    private AppTimeProperties timeProperties;

    @Test
    void firstMilestoneKeepsHistoricalTargetsImmutable() {
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("13");

        LocalDate today = LocalDate.now(timeProperties.zoneId());
        Long userId = seedUser();

        // 1. Confirm plan v1 and record consumption on day 1.
        NutritionPlanResponse v1 = confirm(userId, planService.createProposal(userId, emptyRequest()));
        assertThat(v1.status()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(v1.version()).isEqualTo(1);
        int v1Target = v1.targetKcal();

        DailySummaryResponse day1 = dailyLogService.addOffPlanEntry(userId, today,
                new OffPlanEntryRequest("Día 1", 500, "12:00"));
        assertThat(day1.planVersion()).isEqualTo(1);
        assertThat(day1.targets().targetKcal()).isEqualTo(v1Target);
        assertThat(day1.consumed().kcal()).isEqualTo(500L);

        // 2. Confirm plan v2; day 1 must keep the v1 snapshot.
        NutritionPlanResponse v2 = confirm(userId, planService.createProposal(userId, emptyRequest()));
        assertThat(v2.status()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(v2.version()).isEqualTo(2);
        int v2Target = v2.targetKcal();

        DailySummaryResponse day1Reloaded = dailyLogService.getDay(userId, today);
        assertThat(day1Reloaded.planVersion()).isEqualTo(1);
        assertThat(day1Reloaded.targets().targetKcal()).isEqualTo(v1Target);
        assertThat(day1Reloaded.consumed().kcal()).isEqualTo(500L);

        // 3. A new day uses the current plan.
        LocalDate day2Date = today.plusDays(1);
        DailySummaryResponse day2 = dailyLogService.addOffPlanEntry(userId, day2Date,
                new OffPlanEntryRequest("Día 2", 300, "09:00"));
        assertThat(day2.planVersion()).isEqualTo(2);
        assertThat(day2.targets().targetKcal()).isEqualTo(v2Target);

        // 4. History keeps both versions intact and ordered.
        List<NutritionPlanResponse> history = planService.getPlanHistory(userId);
        assertThat(history).extracting(NutritionPlanResponse::version).containsExactly(2, 1);
        NutritionPlanResponse historyV1 = history.get(1);
        assertThat(historyV1.status()).isEqualTo(PlanStatus.SUPERSEDED);
        assertThat(historyV1.validTo()).isNotNull();
        assertThat(historyV1.targetKcal()).isEqualTo(v1Target);
        assertThat(historyV1.proteinG()).isEqualTo(v1.proteinG());
        assertThat(historyV1.fatG()).isEqualTo(v1.fatG());
        assertThat(historyV1.carbsG()).isEqualTo(v1.carbsG());
        assertThat(history.get(0).status()).isEqualTo(PlanStatus.ACTIVE);

        // 5. Reading a non-existent past day never inserts.
        Long rowsBefore = jdbc.queryForObject("select count(*) from daily_logs", Long.class);
        DailySummaryResponse missing = dailyLogService.getDay(userId, today.minusDays(30));
        Long rowsAfter = jdbc.queryForObject("select count(*) from daily_logs", Long.class);

        assertThat(missing.hasPlan()).isFalse();
        assertThat(missing.targets()).isNull();
        assertThat(rowsAfter).isEqualTo(rowsBefore);
        assertThat(dailyLogRepository.findByUserIdAndLogDate(userId, today.minusDays(30))).isEmpty();
    }

    private Long seedUser() {
        AppUser user = userRepository.saveAndFlush(
                new AppUser("milestone-" + UUID.randomUUID() + "@test.local", "Milestone", null));
        AppUser managed = userRepository.findById(user.getId()).orElseThrow();
        profileRepository.saveAndFlush(new UserProfile(managed, Sex.MALE, 25,
                new BigDecimal("170.00"), new BigDecimal("70.00"), 4,
                new BigDecimal("1.48"), new BigDecimal("0.12"),
                new BigDecimal("2.00"), new BigDecimal("0.80")));
        return user.getId();
    }

    private NutritionPlanResponse confirm(Long userId, NutritionPlanResponse proposal) {
        return planService.confirmProposal(userId, proposal.id(), "milestone");
    }

    private CreatePlanProposalRequest emptyRequest() {
        return new CreatePlanProposalRequest(null, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }
}
