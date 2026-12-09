package com.jobfit.job;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;
import lombok.Getter;
import lombok.Setter;

/**
 * JPA entity mapped to the {@code saved_jobs} bookmark junction table.
 */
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
    private LocalDateTime savedAt = LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"));

    @Column(name = "note", length = 500)
    private String note;

    @Getter
    @Setter
    public static class SavedJobId implements Serializable {
        private Long seekerId;
        private Long jobId;

        public SavedJobId() {
        }

        public SavedJobId(Long seekerId, Long jobId) {
            this.seekerId = seekerId;
            this.jobId = jobId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof SavedJobId that)) {
                return false;
            }
            return Objects.equals(seekerId, that.seekerId) && Objects.equals(jobId, that.jobId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(seekerId, jobId);
        }
    }
}
