package seekfactory.axoraa.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * One-way block: {@code blocker} no longer sees comments written by {@code blocked}, and neither
 * can message the other (see BlockService).
 */
@Entity
@Table(name = "user_blocks", uniqueConstraints = {
        @UniqueConstraint(name = "uq_user_blocks_pair", columnNames = {"blocker_id", "blocked_id"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserBlock extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocker_id", nullable = false)
    private User blocker;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocked_id", nullable = false)
    private User blocked;
}
