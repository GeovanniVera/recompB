package com.geovanni.miscalorias.daily.domain;

import java.time.Instant;
import java.time.LocalDate;

import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

/**
 * One row per user per day. Created lazily on the first write of that date.
 */
@Entity
@Table(name = "daily_logs")
public class DailyLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "log_date", nullable = false)
    private LocalDate logDate;

    /**
     * Plan that was ACTIVE when the day was created. Null for historical rows
     * created before V7 and for days created while no plan was active.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id")
    private NutritionPlan plan;

    @Column(name = "is_gym_day", nullable = false)
    private boolean gymDay = true;

    @Column(name = "water_ml", nullable = false)
    private int waterMl = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DailyLog() {
    }

    public DailyLog(Long userId, LocalDate logDate) {
        this.userId = userId;
        this.logDate = logDate;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public LocalDate getLogDate() {
        return logDate;
    }

    public NutritionPlan getPlan() {
        return plan;
    }

    public void setPlan(NutritionPlan plan) {
        this.plan = plan;
    }

    public boolean isGymDay() {
        return gymDay;
    }

    public void setGymDay(boolean gymDay) {
        this.gymDay = gymDay;
    }

    public int getWaterMl() {
        return waterMl;
    }

    public void setWaterMl(int waterMl) {
        this.waterMl = Math.max(0, waterMl);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
