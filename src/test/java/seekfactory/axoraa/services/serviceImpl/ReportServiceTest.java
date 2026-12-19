package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import seekfactory.axoraa.dto.Request.moderation.ReportCreateRequest;
import seekfactory.axoraa.dto.Request.moderation.ReportDecisionRequest;
import seekfactory.axoraa.entity.Comments.Comment;
import seekfactory.axoraa.entity.ContentReport;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.entity.Messages.Conversation;
import seekfactory.axoraa.entity.Messages.Message;
import seekfactory.axoraa.entity.Product;
import seekfactory.axoraa.entity.User;
import seekfactory.axoraa.enums.ReportAction;
import seekfactory.axoraa.enums.ReportReason;
import seekfactory.axoraa.enums.ReportStatus;
import seekfactory.axoraa.enums.ReportTargetType;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ForbiddenException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;
import seekfactory.axoraa.repository.Comments.CommentRepository;
import seekfactory.axoraa.repository.ContentReportRepository;
import seekfactory.axoraa.repository.ManufacturerRepository;
import seekfactory.axoraa.repository.Messages.MessageRepository;
import seekfactory.axoraa.repository.ProductRepository;
import seekfactory.axoraa.repository.Reels.ReelRepository;
import seekfactory.axoraa.repository.UserRepository;
import seekfactory.axoraa.services.services.CommentService;
import seekfactory.axoraa.services.services.ConversationService;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {
    @Mock ContentReportRepository reportRepository;
    @Mock UserRepository userRepository;
    @Mock ReelRepository reelRepository;
    @Mock ProductRepository productRepository;
    @Mock CommentRepository commentRepository;
    @Mock MessageRepository messageRepository;
    @Mock ManufacturerRepository manufacturerRepository;
    @Mock CommentService commentService;
    @Mock ConversationService conversationService;
    @InjectMocks ReportService service;

    private User reporter;
    private User author;
    private Comment comment;

    @BeforeEach
    void setup() {
        reporter = user("u-reporter", "Asha");
        author = user("u-author", "Troll");
        comment = Comment.builder().user(author).authorName("Troll").content("buy  cheap\nwatches").build();
        comment.setId("c-1");
        lenient().when(userRepository.findForUpdate("u-reporter")).thenReturn(Optional.of(reporter));
        lenient().when(commentRepository.findById("c-1")).thenReturn(Optional.of(comment));
        lenient().when(reportRepository.save(any(ContentReport.class))).thenAnswer(i -> {
            ContentReport r = i.getArgument(0);
            if (r.getId() == null) r.setId("r-" + System.nanoTime());
            if (r.getCreatedAt() == null) r.setCreatedAt(Instant.now());
            return r;
        });
    }

    private static User user(String id, String name) {
        User u = User.builder().name(name).email(id + "@example.com").build();
        u.setId(id);
        return u;
    }

    private static ReportCreateRequest req(String type, String id, String reason) {
        return new ReportCreateRequest(type, id, reason, "details");
    }

    @Test void filesAReportAgainstTheCommentsAuthor() {
        ReportService.Filed filed = service.create("u-reporter", req("COMMENT", "c-1", "spam"));

        assertThat(filed.created()).isTrue();
        assertThat(filed.report().status()).isEqualTo("OPEN");
        ArgumentCaptor<ContentReport> saved = ArgumentCaptor.forClass(ContentReport.class);
        verify(reportRepository).save(saved.capture());
        assertThat(saved.getValue().getReportedUser()).isSameAs(author);
        assertThat(saved.getValue().getReporter()).isSameAs(reporter);
        assertThat(saved.getValue().getReason()).isEqualTo(ReportReason.SPAM);
        assertThat(saved.getValue().getTargetPreview()).isEqualTo("buy cheap watches");
    }

    @Test void reportingTheSameTargetAgainWhileOpenReturnsTheExistingReport() {
        ContentReport open = ContentReport.builder().reporter(reporter).targetType(ReportTargetType.COMMENT)
                .targetId("c-1").reason(ReportReason.SPAM).build();
        open.setId("r-open");
        when(reportRepository.findFirstByReporterIdAndTargetTypeAndTargetIdAndStatus(
                "u-reporter", ReportTargetType.COMMENT, "c-1", ReportStatus.OPEN)).thenReturn(Optional.of(open));

        ReportService.Filed filed = service.create("u-reporter", req("COMMENT", "c-1", "OFFENSIVE"));

        assertThat(filed.created()).isFalse();
        assertThat(filed.report().id()).isEqualTo("r-open");
        verify(reportRepository, never()).save(any());
    }

    @Test void cannotReportYourOwnContent() {
        when(userRepository.findById("u-reporter")).thenReturn(Optional.of(reporter));
        assertThatThrownBy(() -> service.create("u-reporter", req("USER", "u-reporter", "SPAM")))
                .isInstanceOf(BadRequestException.class).hasMessage("You can't report your own content.");

        Manufacturer mine = Manufacturer.builder().name("Mine").user(reporter).build();
        Product product = Product.builder().name("Pump").manufacturer(mine).isActive(true).build();
        when(productRepository.findById("p-1")).thenReturn(Optional.of(product));
        assertThatThrownBy(() -> service.create("u-reporter", req("PRODUCT", "p-1", "SPAM")))
                .isInstanceOf(BadRequestException.class).hasMessage("You can't report your own content.");
        verify(reportRepository, never()).save(any());
    }

    @Test void unknownTypeOrReasonAndMissingTargetsAreRefused() {
        assertThatThrownBy(() -> service.create("u-reporter", req("POST", "c-1", "SPAM")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.create("u-reporter", req("COMMENT", "c-1", "BORING")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.create("u-reporter", req("COMMENT", "missing", "SPAM")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test void onlyParticipantsCanReportAMessage() {
        Manufacturer factory = Manufacturer.builder().name("F").user(author).build();
        User buyer = user("u-buyer", "Buyer");
        Conversation conversation = Conversation.builder().buyer(buyer).manufacturer(factory).build();
        Message message = Message.builder().conversation(conversation).sender(author).messageText("hi").build();
        when(messageRepository.findById("m-1")).thenReturn(Optional.of(message));

        assertThatThrownBy(() -> service.create("u-reporter", req("MESSAGE", "m-1", "SCAM")))
                .isInstanceOf(ForbiddenException.class);

        when(userRepository.findForUpdate("u-buyer")).thenReturn(Optional.of(buyer));
        assertThat(service.create("u-buyer", req("MESSAGE", "m-1", "SCAM")).created()).isTrue();
    }

    @Test void resolvingWithRemovalDeletesTheCommentAndResolvesOtherOpenReports() {
        ContentReport report = openReport("r-1");
        ContentReport other = openReport("r-2");
        when(reportRepository.findByIdForUpdate("r-1")).thenReturn(Optional.of(report));
        when(reportRepository.findByTargetTypeAndTargetIdAndStatus(ReportTargetType.COMMENT, "c-1", ReportStatus.OPEN))
                .thenReturn(List.of(report, other));
        when(commentService.removeForModeration("c-1")).thenReturn(true);

        var row = service.decide("r-1", new ReportDecisionRequest("RESOLVED", "Spam link", true), "admin-1");

        verify(commentService).removeForModeration("c-1");
        assertThat(row.status()).isEqualTo("RESOLVED");
        assertThat(row.action()).isEqualTo("CONTENT_REMOVED");
        assertThat(row.reviewedBy()).isEqualTo("admin-1");
        assertThat(row.adminNote()).isEqualTo("Spam link");
        assertThat(other.getStatus()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(other.getAction()).isEqualTo(ReportAction.CONTENT_REMOVED);
    }

    @Test void dismissingCannotRemoveContentAndHandledReportsAreFinal() {
        assertThatThrownBy(() -> service.decide("r-1", new ReportDecisionRequest("DISMISSED", null, true), "admin-1"))
                .isInstanceOf(BadRequestException.class);

        ContentReport report = openReport("r-1");
        when(reportRepository.findByIdForUpdate("r-1")).thenReturn(Optional.of(report));
        service.decide("r-1", new ReportDecisionRequest("DISMISSED", null, false), "admin-1");
        assertThat(report.getStatus()).isEqualTo(ReportStatus.DISMISSED);
        assertThat(report.getAction()).isEqualTo(ReportAction.NONE);
        verify(reportRepository, never()).findByTargetTypeAndTargetIdAndStatus(any(), any(), any());
        verifyNoInteractions(commentService);

        assertThatThrownBy(() -> service.decide("r-1", new ReportDecisionRequest("RESOLVED", null, false), "admin-1"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test void resolvingASeekReportUnlistsTheSeek() {
        ContentReport report = openReport("r-1");
        report.setTargetType(ReportTargetType.SEEK);
        report.setTargetId("s-1");
        var reel = seekfactory.axoraa.entity.Reels.Reel.builder().title("Seek").listed(true).build();
        reel.setId("s-1");
        when(reportRepository.findByIdForUpdate("r-1")).thenReturn(Optional.of(report));
        when(reelRepository.findById("s-1")).thenReturn(Optional.of(reel));

        var row = service.decide("r-1", new ReportDecisionRequest("RESOLVED", null, true), "admin-1");

        assertThat(reel.getListed()).isFalse();
        verify(reelRepository).save(reel);
        assertThat(row.action()).isEqualTo("CONTENT_REMOVED");
        assertThat(row.targetAvailable()).isFalse();
    }

    private ContentReport openReport(String id) {
        ContentReport r = ContentReport.builder().reporter(reporter).reportedUser(author)
                .targetType(ReportTargetType.COMMENT).targetId("c-1").reason(ReportReason.SPAM).build();
        r.setId(id);
        r.setCreatedAt(Instant.now());
        return r;
    }
}
