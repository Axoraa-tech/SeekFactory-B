package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import seekfactory.axoraa.dto.Request.comment.CommentCreateRequest;
import seekfactory.axoraa.dto.Request.comment.ReplyCreateRequest;
import seekfactory.axoraa.entity.Comments.Comment;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.entity.Product;
import seekfactory.axoraa.entity.User;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;
import seekfactory.axoraa.repository.Comments.CommentLikeRepository;
import seekfactory.axoraa.repository.Comments.CommentRepository;
import seekfactory.axoraa.repository.ProductRepository;
import seekfactory.axoraa.repository.Reels.ReelRepository;
import seekfactory.axoraa.repository.UserRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Comments on products (the photo cards), stored next to seek comments. */
class ProductCommentsTest {

    private final CommentRepository comments = mock(CommentRepository.class);
    private final ReelRepository reels = mock(ReelRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final CommentLikeRepository likes = mock(CommentLikeRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final CommentServiceImpl service = new CommentServiceImpl(comments, reels, users, likes, products,
            mock(seekfactory.axoraa.repository.UserBlockRepository.class));

    private Product product;

    @BeforeEach
    void setUp() {
        Manufacturer factory = Manufacturer.builder().name("Factory").verified(true).build();
        factory.setId("factory-1");
        product = Product.builder().name("Pump").manufacturer(factory).isActive(true).listed(true).build();
        product.setId("product-1");
        when(products.findById("product-1")).thenReturn(Optional.of(product));

        User buyer = User.builder().name("Asha").companyName("Asha Imports").country("India").build();
        buyer.setId("buyer-1");
        when(users.findById("buyer-1")).thenReturn(Optional.of(buyer));

        // What the database fills in on save
        when(comments.save(any(Comment.class))).thenAnswer(inv -> {
            Comment c = inv.getArgument(0);
            if (c.getId() == null) c.setId("c-" + System.nanoTime());
            c.setCreatedAt(Instant.parse("2026-12-08T10:00:00Z"));
            return c;
        });
    }

    private static CommentCreateRequest body(String text) {
        CommentCreateRequest request = new CommentCreateRequest();
        request.setContent(text);
        return request;
    }

    @Test
    void aCommentIsSavedOnTheProductNotASeek() {
        var response = service.addProductComment("product-1", "buyer-1", body("What is the lead time?"));

        ArgumentCaptor<Comment> saved = ArgumentCaptor.forClass(Comment.class);
        verify(comments).save(saved.capture());
        assertThat(saved.getValue().getProduct()).isSameAs(product);
        assertThat(saved.getValue().getReel()).isNull();
        assertThat(saved.getValue().getAuthorCompany()).isEqualTo("Asha Imports");
        assertThat(response.getProductId()).isEqualTo("product-1");
        assertThat(response.getReelId()).isNull();
        assertThat(response.getContent()).isEqualTo("What is the lead time?");
        verifyNoInteractions(reels);
    }

    @Test
    void hiddenProductsTakeNoNewComments() {
        product.setListed(false);
        assertThatThrownBy(() -> service.addProductComment("product-1", "buyer-1", body("Hi")))
                .isInstanceOf(ResourceNotFoundException.class);
        product.setListed(true);
        product.getManufacturer().setVerified(false);
        assertThatThrownBy(() -> service.addProductComment("product-1", "buyer-1", body("Hi")))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.addProductComment("missing", "buyer-1", body("Hi")))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(comments, never()).save(any());
    }

    @Test
    void aReplyStaysOnTheSameProduct() {
        Comment parent = Comment.builder().product(product).content("Lead time?").build();
        parent.setId("top");
        when(comments.findById("top")).thenReturn(Optional.of(parent));
        ReplyCreateRequest reply = new ReplyCreateRequest();
        reply.setContent("About 3 weeks");

        service.addReply("top", "buyer-1", reply);

        ArgumentCaptor<Comment> saved = ArgumentCaptor.forClass(Comment.class);
        verify(comments).save(saved.capture());
        assertThat(saved.getValue().getProduct()).isSameAs(product);
        assertThat(saved.getValue().getReel()).isNull();
        assertThat(saved.getValue().getParent()).isSameAs(parent);
    }

    @Test
    void listsTheProductsCommentsWithTheViewersLikes() {
        Comment first = Comment.builder().product(product).content("Lead time?").likesCount(2).build();
        first.setId("top");
        first.setCreatedAt(Instant.parse("2026-12-08T09:00:00Z"));
        Comment answer = Comment.builder().product(product).parent(first).content("3 weeks").likesCount(0).build();
        answer.setId("reply");
        answer.setCreatedAt(Instant.parse("2026-12-08T09:30:00Z"));
        first.getReplies().add(answer);
        when(comments.findByProductIdAndParentIsNullOrderByCreatedAtDesc("product-1")).thenReturn(List.of(first));
        when(likes.findLikedCommentIdsOnProduct("buyer-1", "product-1")).thenReturn(List.of("reply"));

        var mine = service.listByProductId("product-1", "buyer-1");
        assertThat(mine).hasSize(1);
        assertThat(mine.getFirst().getProductId()).isEqualTo("product-1");
        assertThat(mine.getFirst().getLikedByMe()).isFalse();
        assertThat(mine.getFirst().getReplies().getFirst().getLikedByMe()).isTrue();

        var guest = service.listByProductId("product-1", null);
        assertThat(guest.getFirst().getLikedByMe()).isNull();
        verify(likes, times(1)).findLikedCommentIdsOnProduct(any(), any());
    }
}
