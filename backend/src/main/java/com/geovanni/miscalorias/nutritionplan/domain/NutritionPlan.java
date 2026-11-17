package com.geovanni.miscalorias.nutritionplan.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.geovanni.miscalorias.metabolic.MetabolicEquation;
import com.geovanni.miscalorias.metabolic.NutritionModality;
import com.geovanni.miscalorias.profile.domain.Sex;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * Frozen snapshot of one metabolic calculation.
 *
 * <p>Once persisted, the numbers, the inputs and the JSON parameters are
 * immutable: there are no setters for them, and the only allowed mutations are
 * the lifecycle transitions {@link #activate(int, Instant)},
 * {@link #supersede(Instant)} and {@link #cancel()}.
 */
@Entity
@Table(name = "nutrition_plans")
public class NutritionPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** Null while DRAFT; the sequential confirmed version once ACTIVE. */
    @Column(name = "version")
    private Integer version;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PlanStatus status;

    /** Database-generated; never written by the application. */
    @Column(name = "active_user_id", insertable = false, updatable = false)
    private Long activeUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private NutritionModality modality;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MetabolicEquation equation;

    @Enumerated(EnumType.STRING)
    @Column(name = "sex_used", nullable = false, length = 10)
    private Sex sexUsed;

    @Column(name = "age_at_calculation", nullable = false)
    private int ageAtCalculation;

    @Column(name = "weight_reference_kg", nullable = false, precision = 6, scale = 2)
    private BigDecimal weightReferenceKg;

    @Column(name = "height_cm", nullable = false, precision = 5, scale = 2)
    private BigDecimal heightCm;

    @Column(name = "ger_kcal", nullable = false)
    private int gerKcal;

    @Column(name = "activity_factor", nullable = false, precision = 5, scale = 4)
    private BigDecimal activityFactor;

    @Column(name = "get_kcal", nullable = false)
    private int getKcal;

    @Column(name = "energy_adjustment_pct", nullable = false, precision = 5, scale = 4)
    private BigDecimal energyAdjustmentPct;

    @Column(name = "target_kcal", nullable = false)
    private int targetKcal;

    @Column(name = "protein_g", nullable = false)
    private int proteinG;

    @Column(name = "fat_g", nullable = false)
    private int fatG;

    @Column(name = "carbs_g", nullable = false)
    private int carbsG;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "activity_snapshot", nullable = false, columnDefinition = "json")
    private Map<String, Object> activitySnapshot;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "calculation_parameters", nullable = false, columnDefinition = "json")
    private Map<String, Object> calculationParameters;

    @Column(name = "change_reason", length = 255)
    private String changeReason;

    @Column(name = "valid_from")
    private Instant validFrom;

    @Column(name = "valid_to")
    private Instant validTo;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected NutritionPlan() {
    }

    public NutritionPlan(Long userId, NutritionModality modality, MetabolicEquation equation, Sex sexUsed,
            int ageAtCalculation, BigDecimal weightReferenceKg, BigDecimal heightCm, int gerKcal,
            BigDecimal activityFactor, int getKcal, BigDecimal energyAdjustmentPct, int targetKcal,
            int proteinG, int fatG, int carbsG, Map<String, Object> activitySnapshot,
            Map<String, Object> calculationParameters, String changeReason) {
        if (userId == null) {
            throw new IllegalArgumentException("El plan debe pertenecer a un usuario");
        }
        if (modality == null || equation == null || sexUsed == null) {
            throw new IllegalArgumentException("Modalidad, ecuación y sexo son obligatorios");
        }
        this.userId = userId;
        this.status = PlanStatus.DRAFT;
        this.modality = modality;
        this.equation = equation;
        this.sexUsed = sexUsed;
        this.ageAtCalculation = ageAtCalculation;
        this.weightReferenceKg = weightReferenceKg;
        this.heightCm = heightCm;
        this.gerKcal = gerKcal;
        this.activityFactor = activityFactor;
        this.getKcal = getKcal;
        this.energyAdjustmentPct = energyAdjustmentPct;
        this.targetKcal = targetKcal;
        this.proteinG = proteinG;
        this.fatG = fatG;
        this.carbsG = carbsG;
        this.activitySnapshot = copyOf(activitySnapshot);
        this.calculationParameters = copyOf(calculationParameters);
        this.changeReason = changeReason;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    // ---------- lifecycle ----------

    /** DRAFT -> ACTIVE with the next sequential version and its validity start. */
    public void activate(int version, Instant now) {
        if (status != PlanStatus.DRAFT) {
            throw new IllegalStateException("Solo una propuesta en borrador se puede confirmar");
        }
        if (version < 1) {
            throw new IllegalArgumentException("La versión debe ser mayor o igual a 1");
        }
        if (now == null) {
            throw new IllegalArgumentException("La fecha de activación es obligatoria");
        }
        this.status = PlanStatus.ACTIVE;
        this.version = version;
        this.validFrom = now;
        this.validTo = null;
    }

    /** ACTIVE -> SUPERSEDED, closing its validity window without touching its numbers. */
    public void supersede(Instant now) {
        if (status != PlanStatus.ACTIVE) {
            throw new IllegalStateException("Solo un plan activo puede ser reemplazado");
        }
        if (now == null) {
            throw new IllegalArgumentException("La fecha de reemplazo es obligatoria");
        }
        this.status = PlanStatus.SUPERSEDED;
        this.validTo = now;
    }

    /** DRAFT -> CANCELLED. The current ACTIVE plan is never touched. */
    public void cancel() {
        if (status != PlanStatus.DRAFT) {
            throw new IllegalStateException("Solo una propuesta en borrador se puede rechazar");
        }
        this.status = PlanStatus.CANCELLED;
    }

    /** Metadata only: it never touches the frozen numbers or parameters. */
    public void setChangeReason(String changeReason) {
        this.changeReason = changeReason;
    }

    public boolean isDraft() {
        return status == PlanStatus.DRAFT;
    }

    public boolean isActive() {
        return status == PlanStatus.ACTIVE;
    }

    private static Map<String, Object> copyOf(Map<String, Object> source) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(source == null ? Map.of() : source));
    }

    // ---------- read-only accessors ----------

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Integer getVersion() {
        return version;
    }

    public PlanStatus getStatus() {
        return status;
    }

    public Long getActiveUserId() {
        return activeUserId;
    }

    public NutritionModality getModality() {
        return modality;
    }

    public MetabolicEquation getEquation() {
        return equation;
    }

    public Sex getSexUsed() {
        return sexUsed;
    }

    public int getAgeAtCalculation() {
        return ageAtCalculation;
    }

    public BigDecimal getWeightReferenceKg() {
        return weightReferenceKg;
    }

    public BigDecimal getHeightCm() {
        return heightCm;
    }

    public int getGerKcal() {
        return gerKcal;
    }

    public BigDecimal getActivityFactor() {
        return activityFactor;
    }

    public int getGetKcal() {
        return getKcal;
    }

    public BigDecimal getEnergyAdjustmentPct() {
        return energyAdjustmentPct;
    }

    public int getTargetKcal() {
        return targetKcal;
    }

    public int getProteinG() {
        return proteinG;
    }

    public int getFatG() {
        return fatG;
    }

    public int getCarbsG() {
        return carbsG;
    }

    public Map<String, Object> getActivitySnapshot() {
        return activitySnapshot;
    }

    public Map<String, Object> getCalculationParameters() {
        return calculationParameters;
    }

    public String getChangeReason() {
        return changeReason;
    }

    public Instant getValidFrom() {
        return validFrom;
    }

    public Instant getValidTo() {
        return validTo;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
