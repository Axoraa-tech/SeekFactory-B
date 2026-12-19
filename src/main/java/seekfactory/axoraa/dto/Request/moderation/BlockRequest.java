package seekfactory.axoraa.dto.Request.moderation;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Block a user, or a factory (resolved to its owner user). Exactly one of the two is given. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BlockRequest {

    @Size(max = 64, message = "userId is too long")
    private String userId;

    @Size(max = 64, message = "manufacturerId is too long")
    private String manufacturerId;
}