package seekfactory.axoraa.dto.Response.comment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CommentResponse {

    private String id;
    /** The seek commented on; null for a product comment. */
    private String reelId;
    /** The product commented on; null for a seek comment. */
    private String productId;
    /** User id of the author (to block them). */
    private String authorId;
    private String authorName;
    private String authorAvatarUrl;
    private String authorCompany;
    private String authorCountry;
    private boolean isVerified;
    private String content;
    private String createdAt;
    private int likes;
    private List<CommentReplyResponse> replies;
    /** Viewer's own state; omitted for guests. */
    private Boolean likedByMe;
}