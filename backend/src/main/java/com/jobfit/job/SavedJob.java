package com.jobfit.job;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;

@Entity
@Table(name = "saved_jobs")
@IdClass(SavedJob.SavedJobId.class)
@Getter
@Setter
public class SavedJob {

    @Id
    @Column(name = "seeker_id", nullable = false)
    private Long seekerId;

    @Id
    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(name = "saved_at", nullable = false)
    private LocalDateTime savedAt = LocalDateTime.now();

    @Column(name = "note", length = 255)
    private String note;

    @Getter
    @Setter
    public static class SavedJobId implements Serializable {
        private Long seekerId;
        private Long jobId;

        public SavedJobId() {}

        public SavedJobId(Long seekerId, Long jobId) {
            this.seekerId = seekerId;
            this.jobId = jobId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SavedJobId that)) return false;
            return Objects.equals(seekerId, that.seekerId) && Objects.equals(jobId, that.jobId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(seekerId, jobId);
        }
    }
}
