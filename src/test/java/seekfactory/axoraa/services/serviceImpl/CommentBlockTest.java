package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import seekfactory.axoraa.dto.Response.comment.CommentResponse;
import seekfactory.axoraa.entity.Comments.Comment;
import seekfactory.axoraa.entity.Reels.Reel;
import seekfactory.axoraa.entity.User;
import seekfactory.axoraa.repository.Comments.CommentLikeRepository;
import seekfactory.axoraa.repository.Comments.CommentRepository;
import seekfactory.axoraa.repository.ProductRepository;
import seekfactory.axoraa.repository.Reels.ReelRepository;
import seekfactory.axoraa.repository.UserBlockRepository;
import seekfactory.axoraa.repository.UserRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Blocked authors disappear from the blocker's comment lists; moderation removes comments. */
class CommentBlockTest {

    private final CommentRepository comments = mock(CommentRepository.class);
    private final ReelRepository reels = mock(ReelRepository.class);
    private final UserBlockRepository blocks = mock(UserBlockRepository.class);
    private final CommentServiceImpl service = new CommentServiceImpl(comments, reels, mock(UserRepository.class),
            mock(CommentLikeRepository.class), mock(ProductRepository.class), blocks);

    private Reel reel;
    private Comment friendly;
    private Comment troll;

    @BeforeEach
    void setUp() {
        reel = Reel.builder().title("Seek").commentsCount(2).build();
        reel.setId("reel-1");
        User friend = user("u-friend");
        User blocked = user("u-troll");
        friendly = comment("c-1", friend, null);
        troll = comment("c-2", blocked, null);
        friendly.getReplies().add(comment("r-1", blocked, friendly));
        friendly.getReplies().add(comment("r-2", friend, friendly));
        when(comments.findByReelIdAndParentIsNullOrderByCreatedAtDesc("reel-1")).thenReturn(List.of(friendly, troll));
        when(blocks.findBlockedUserIds("u-viewer")).thenReturn(List.of("u-troll"));
    }

    private static User user(String id) {
        User u = User.builder().name(id).build();
        u.setId(id);
        return u;
    }

    private Comment comment(String id, User author, Comment parent) {
        Comment c = Comment.builder().reel(reel).user(author).parent(parent).authorName(author.getName())
                .content("text " + id).build();
        c.setId(id);
        c.setCreatedAt(Instant.parse("2026-12-08T10:00:00Z"));
        return c;
    }

    @Test
    void blockedAuthorsCommentsAndRepliesAreLeftOutForTheBlockerOnly() {
        List<CommentResponse> mine = service.listByReelId("reel-1", "u-viewer");
        assertThat(mine).extracting(CommentResponse::getId).containsExactly("c-1");
        assertThat(mine.getFirst().getReplies()).extracting(r -> r.getId()).containsExactly("r-2");
        assertThat(mine.getFirst().getAuthorId()).isEqualTo("u-friend");

        // Guests and other users still see everything
        assertThat(service.listByReelId("reel-1", null)).extracting(CommentResponse::getId).containsExactly("c-1", "c-2");
        List<CommentResponse> others = service.listByReelId("reel-1", "u-other");
        assertThat(others).hasSize(2);
        assertThat(others.getFirst().getReplies()).extracting(r -> r.getAuthorId()).containsExactly("u-troll", "u-friend");
    }

    @Test
    void moderationDeletesATopLevelCommentAndFixesTheSeekCount() {
        when(comments.findForUpdate("c-2")).thenReturn(Optional.of(troll));
        when(reels.findForUpdate("reel-1")).thenReturn(Optional.of(reel));

        assertThat(service.removeForModeration("c-2")).isTrue();
        verify(comments).delete(troll);
        assertThat(reel.getCommentsCount()).isEqualTo(1);
    }

    @Test
    void moderationRemovesAReplyFromItsThreadWithoutTouchingTheCount() {
        Comment reply = friendly.getReplies().getFirst();
        when(comments.findForUpdate("r-1")).thenReturn(Optional.of(reply));

        assertThat(service.removeForModeration("r-1")).isTrue();
        assertThat(friendly.getReplies()).extracting(Comment::getId).containsExactly("r-2");
        verify(comments).save(friendly);
        assertThat(reel.getCommentsCount()).isEqualTo(2);
        assertThat(service.removeForModeration("gone")).isFalse();
    }
}
