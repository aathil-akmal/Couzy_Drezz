package com.couzydrezz.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** One execution summary in {@code job_runs} (Sections 4.10, 6.8 and 9.5). */
@Entity
@Table(name = "job_runs")
public class JobRunEntity {

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_SUCCEEDED = "SUCCEEDED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_SKIPPED = "SKIPPED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_name", nullable = false, length = 60)
    private String jobName;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "duration_ms")
    private Integer durationMs;

    @Column(name = "items_processed", nullable = false)
    private int itemsProcessed;

    @Column(name = "trigger_source", nullable = false, length = 20)
    private String trigger;

    @Column(name = "error_summary", length = 500)
    private String errorSummary;

    protected JobRunEntity() {}

    public JobRunEntity(String jobName, String status, Instant startedAt, String trigger) {
        this.jobName = jobName;
        this.status = status;
        this.startedAt = startedAt;
        this.trigger = trigger == null || trigger.isBlank() ? "SCHEDULED" : trigger.trim();
        this.itemsProcessed = 0;
    }

    public Long getId() {
        return id;
    }

    public String getJobName() {
        return jobName;
    }

    public String getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public Integer getDurationMs() {
        return durationMs;
    }

    public int getItemsProcessed() {
        return itemsProcessed;
    }

    public String getTrigger() {
        return trigger;
    }

    public String getErrorSummary() {
        return errorSummary;
    }

    public void finish(String status, Instant finishedAt, int itemsProcessed, String errorSummary) {
        this.status = status;
        this.finishedAt = finishedAt;
        this.durationMs = (int) Math.max(0, finishedAt.toEpochMilli() - startedAt.toEpochMilli());
        this.itemsProcessed = itemsProcessed;
        this.errorSummary = truncate(errorSummary, 500);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
