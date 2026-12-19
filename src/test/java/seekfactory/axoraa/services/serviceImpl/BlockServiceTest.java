package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import seekfactory.axoraa.dto.Request.moderation.BlockRequest;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.entity.User;
import seekfactory.axoraa.entity.UserBlock;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.repository.ManufacturerRepository;
import seekfactory.axoraa.repository.UserBlockRepository;
import seekfactory.axoraa.repository.UserRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BlockServiceTest {
    @Mock UserBlockRepository blockRepository;
    @Mock UserRepository userRepository;
    @Mock ManufacturerRepository manufacturerRepository;
    @InjectMocks BlockService service;

    private User me;
    private User owner;
    private Manufacturer factory;

    @BeforeEach
    void setup() {
        me = User.builder().name("Me").build();
        me.setId("u-me");
        owner = User.builder().name("Owner").build();
        owner.setId("u-owner");
        factory = Manufacturer.builder().name("Acme").user(owner).build();
        factory.setId("mfr-1");
        lenient().when(userRepository.findForUpdate("u-me")).thenReturn(Optional.of(me));
        lenient().when(userRepository.findById("u-owner")).thenReturn(Optional.of(owner));
    }

    @Test void blockingAFactoryBlocksItsOwnerOnce() {
        when(manufacturerRepository.findById("mfr-1")).thenReturn(Optional.of(factory));
        service.block("u-me", new BlockRequest(null, "mfr-1"));

        ArgumentCaptor<UserBlock> saved = ArgumentCaptor.forClass(UserBlock.class);
        verify(blockRepository).save(saved.capture());
        assertThat(saved.getValue().getBlocker()).isSameAs(me);
        assertThat(saved.getValue().getBlocked()).isSameAs(owner);

        when(blockRepository.existsByBlockerIdAndBlockedId("u-me", "u-owner")).thenReturn(true);
        service.block("u-me", new BlockRequest("u-owner", null)); // idempotent
        verify(blockRepository, times(1)).save(any());
    }

    @Test void blockingYourselfOrGivingNoTargetIsRefused() {
        assertThatThrownBy(() -> service.block("u-me", new BlockRequest("u-me", null)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.block("u-me", new BlockRequest(null, null)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.block("u-me", new BlockRequest("u-owner", "mfr-1")))
                .isInstanceOf(BadRequestException.class);
        verify(blockRepository, never()).save(any());
    }

    @Test void listCarriesTheFactorySoTheAppCanHideItsCatalogue() {
        UserBlock block = UserBlock.builder().blocker(me).blocked(owner).build();
        block.setCreatedAt(Instant.parse("2026-12-01T00:00:00Z"));
        when(blockRepository.findByBlockerIdOrderByCreatedAtDesc("u-me")).thenReturn(List.of(block));
        when(manufacturerRepository.findByUserId("u-owner")).thenReturn(Optional.of(factory));

        var list = service.list("u-me");

        assertThat(list).singleElement().satisfies(b -> {
            assertThat(b.userId()).isEqualTo("u-owner");
            assertThat(b.manufacturerId()).isEqualTo("mfr-1");
            assertThat(b.manufacturerName()).isEqualTo("Acme");
            assertThat(b.blockedAt()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
        });
    }

    @Test void unblockIsIdempotent() {
        service.unblock("u-me", "u-owner");
        service.unblock("u-me", "u-owner");
        verify(blockRepository, times(2)).deletePair("u-me", "u-owner");
    }
}
