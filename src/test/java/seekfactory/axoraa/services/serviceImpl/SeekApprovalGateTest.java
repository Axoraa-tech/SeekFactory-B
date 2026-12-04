package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import seekfactory.axoraa.dto.Request.reel.ReelCreateRequest;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.entity.Reels.Reel;
import seekfactory.axoraa.enums.FeedTab;
import seekfactory.axoraa.enums.VerificationStatus;
import seekfactory.axoraa.exceptions.ForbiddenException;
import seekfactory.axoraa.repository.ManufacturerRepository;
import seekfactory.axoraa.repository.Reels.ReelRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Only approved factories post or relist video seeks; pending and rejected ones get told why. */
@ExtendWith(MockitoExtension.class)
class SeekApprovalGateTest {

    private static final String USER_ID = "usr-supp";

    @Mock private ManufacturerRepository manufacturerRepository;
    @Mock private ReelRepository reelRepository;
    @Mock private seekfactory.axoraa.repository.Reels.ReelLikeRepository reelLikeRepository;
    @Mock private seekfactory.axoraa.repository.Reels.ReelSaveRepository reelSaveRepository;
    @Mock private seekfactory.axoraa.repository.Comments.CommentRepository commentRepository;
    @Mock private seekfactory.axoraa.repository.ViewEventRepository viewEventRepository;
    @InjectMocks private FactoryServiceImpl service;

    private Manufacturer manufacturer;

    @BeforeEach
    void setUp() {
        manufacturer = Manufacturer.builder().name("New Factory").verificationStatus(VerificationStatus.PENDING).build();
        manufacturer.setId("mfr-1");
        lenient().when(manufacturerRepository.findByUserId(USER_ID)).thenReturn(Optional.of(manufacturer));
        Reel reel = Reel.builder().manufacturer(manufacturer).title("Tour").posterUrl("/p.png").feedTab(FeedTab.FOR_YOU).build();
        reel.setId("r-1");
        lenient().when(reelRepository.findById("r-1")).thenReturn(Optional.of(reel));
        lenient().when(reelRepository.save(any(Reel.class))).thenAnswer(i -> i.getArgument(0));
    }

    private ReelCreateRequest seek() {
        ReelCreateRequest request = new ReelCreateRequest();
        request.setTitle("Factory tour");
        request.setPosterUrl("/api/v1/media/0b5e7d1c-2f4a-4c1e-9a3b-7d6e5f4a3b2c.png");
        request.setVideoUrl("/api/v1/media/0b5e7d1c-2f4a-4c1e-9a3b-7d6e5f4a3b2c.mp4");
        return request;
    }

    @Test
    void pendingFactoryCannotPostASeek() {
        assertThatThrownBy(() -> service.addSeek(USER_ID, seek()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("awaiting approval");
        verify(reelRepository, never()).save(any());
    }

    @Test
    void rejectedFactoryCannotPostASeekAndSeesTheReason() {
        manufacturer.setVerificationStatus(VerificationStatus.REJECTED);
        manufacturer.setRejectionReason("Business licence unreadable");
        assertThatThrownBy(() -> service.addSeek(USER_ID, seek()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("not approved")
                .hasMessageContaining("Business licence unreadable");
        verify(reelRepository, never()).save(any());
    }

    @Test
    void unapprovedFactoryCannotRelistButCanPause() {
        assertThatThrownBy(() -> service.setSeekListed(USER_ID, "r-1", true)).isInstanceOf(ForbiddenException.class);
        assertThatCode(() -> service.setSeekListed(USER_ID, "r-1", false)).doesNotThrowAnyException();
    }

    @Test
    void approvedAndLegacyVerifiedFactoriesPass() {
        manufacturer.setVerificationStatus(VerificationStatus.APPROVED);
        assertThatCode(() -> FactoryServiceImpl.requireApprovedForSeeks(manufacturer)).doesNotThrowAnyException();
        manufacturer.setVerificationStatus(VerificationStatus.PENDING);
        manufacturer.setVerified(true);
        assertThatCode(() -> FactoryServiceImpl.requireApprovedForSeeks(manufacturer)).doesNotThrowAnyException();
    }

    @Test
    void reApprovalLiftsTheBlock() {
        manufacturer.setVerificationStatus(VerificationStatus.REJECTED);
        assertThatThrownBy(() -> FactoryServiceImpl.requireApprovedForSeeks(manufacturer)).isInstanceOf(ForbiddenException.class);
        manufacturer.setVerificationStatus(VerificationStatus.APPROVED);
        assertThatCode(() -> FactoryServiceImpl.requireApprovedForSeeks(manufacturer)).doesNotThrowAnyException();
    }
}
