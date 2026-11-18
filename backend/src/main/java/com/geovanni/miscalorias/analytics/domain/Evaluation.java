package com.geovanni.miscalorias.analytics.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

import com.geovanni.miscalorias.auth.domain.AppUser;
import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * Fortnightly review of a versioned nutrition plan. The evaluation never
 * rewrites the plan: an accepted proposal creates a new plan version instead.
 */
@Entity
@Table(name = "evaluations")
public class Evaluation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private NutritionPlan plan;

    @Column(name = "evaluated_on", nullable = false)
    private LocalDate evaluatedOn;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Enumerated(EnumType.STRING)
    @Column(name = "evaluation_status", nullable = false, length = 30)
    private EvaluationStatus evaluationStatus;

    @Column(name = "weight_start_avg", precision = 5, scale = 2)
    private BigDecimal weightStartAvg;

    @Column(name = "weight_end_avg", precision = 5, scale = 2)
    private BigDecimal weightEndAvg;

    @Column(name = "weight_change_pct", precision = 6, scale = 3)
    private BigDecimal weightChangePct;

    @Column(name = "adherence_pct", precision = 5, scale = 2)
    private BigDecimal adherencePct;

    @Column(name = "recommendation", columnDefinition = "text")
    private String recommendation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EvaluationDecision decision;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "note", columnDefinition = "text")
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Evaluation() {
    }

    public Evaluation(AppUser user, NutritionPlan plan, LocalDate evaluatedOn, LocalDate periodStart,
            LocalDate periodEnd, EvaluationStatus evaluationStatus, BigDecimal weightStartAvg,
            BigDecimal weightEndAvg, BigDecimal weightChangePct, BigDecimal adherencePct,
            String recommendation, EvaluationDecision decision, String note) {
        this.user = Objects.requireNonNull(user, "user must not be null");
        this.plan = Objects.requireNonNull(plan, "plan must not be null");
        this.evaluatedOn = Objects.requireNonNull(evaluatedOn, "evaluatedOn must not be null");
        this.periodStart = Objects.requireNonNull(periodStart, "periodStart must not be null");
        this.periodEnd = Objects.requireNonNull(periodEnd, "periodEnd must not be null");
        this.evaluationStatus = Objects.requireNonNull(evaluationStatus, "evaluationStatus must not be null");
        this.decision = Objects.requireNonNull(decision, "decision must not be null");
        this.weightStartAvg = weightStartAvg;
        this.weightEndAvg = weightEndAvg;
        this.weightChangePct = weightChangePct;
        this.adherencePct = adherencePct;
        this.recommendation = recommendation;
        this.note = note;
    }

    /** Records the user's decision. The service owns the PENDING precondition. */
    public void decide(EvaluationDecision decision, Instant decidedAt, String note) {
        this.decision = decision;
        this.decidedAt = decidedAt;
        this.note = note;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public AppUser getUser() {
        return user;
    }

    public NutritionPlan getPlan() {
        return plan;
    }

    public LocalDate getEvaluatedOn() {
        return evaluatedOn;
    }

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public LocalDate getPeriodEnd() {
        return periodEnd;
    }

    public EvaluationStatus getEvaluationStatus() {
        return evaluationStatus;
    }

    public BigDecimal getWeightStartAvg() {
        return weightStartAvg;
    }

    public BigDecimal getWeightEndAvg() {
        return weightEndAvg;
    }

    public BigDecimal getWeightChangePct() {
        return weightChangePct;
    }

    public BigDecimal getAdherencePct() {
        return adherencePct;
    }

    public String getRecommendation() {
        return recommendation;
    }

    public EvaluationDecision getDecision() {
        return decision;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getNote() {
        return note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
