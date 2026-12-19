package seekfactory.axoraa.services.serviceImpl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import seekfactory.axoraa.dto.Request.moderation.BlockRequest;
import seekfactory.axoraa.dto.Response.moderation.BlockedAccountResponse;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.entity.User;
import seekfactory.axoraa.entity.UserBlock;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;
import seekfactory.axoraa.repository.ManufacturerRepository;
import seekfactory.axoraa.repository.UserBlockRepository;
import seekfactory.axoraa.repository.UserRepository;
import seekfactory.axoraa.services.services.AccountDeletionService;

import java.util.List;

/**
 * One-way blocks between users. The effects live where the content is served: comment lists leave
 * out blocked authors (CommentServiceImpl) and messaging is refused both ways (ConversationServiceImpl).
 * Feed and catalogue filtering by blocked factory is done by the app, from {@link #list}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class BlockService {

    private final UserBlockRepository blockRepository;
    private final UserRepository userRepository;
    private final ManufacturerRepository manufacturerRepository;

    @Transactional(readOnly = true)
    public List<BlockedAccountResponse> list(String blockerId) {
        return blockRepository.findByBlockerIdOrderByCreatedAtDesc(blockerId).stream().map(b -> {
            User u = b.getBlocked();
            Manufacturer m = manufacturerRepository.findByUserId(u.getId()).orElse(null);
            String name = u.getDeletedAt() != null ? AccountDeletionService.DELETED_NAME : u.getName();
            return new BlockedAccountResponse(u.getId(), name, u.getAvatarUrl(),
                    m != null ? m.getId() : null, m != null ? m.getName() : null, b.getCreatedAt());
        }).toList();
    }

    /** Blocks a user, or a factory's owner. Idempotent. */
    public void block(String blockerId, BlockRequest request) {
        String userId = request == null ? null : blankToNull(request.getUserId());
        String manufacturerId = request == null ? null : blankToNull(request.getManufacturerId());
        if ((userId == null) == (manufacturerId == null)) {
            throw new BadRequestException("Give either userId or manufacturerId");
        }
        if (manufacturerId != null) {
            Manufacturer m = manufacturerRepository.findById(manufacturerId)
                    .orElseThrow(() -> new ResourceNotFoundException("Manufacturer", "id", manufacturerId));
            if (m.getUser() == null) throw new ResourceNotFoundException("Manufacturer", "id", manufacturerId);
            userId = m.getUser().getId();
        }
        if (userId.equals(blockerId)) throw new BadRequestException("You can't block yourself.");
        // Serializes this user's block changes so a double tap cannot insert the pair twice
        User blocker = userRepository.findForUpdate(blockerId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", blockerId));
        String targetId = userId;
        User blocked = userRepository.findById(targetId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", targetId));
        if (blockRepository.existsByBlockerIdAndBlockedId(blockerId, targetId)) return;
        blockRepository.save(UserBlock.builder().blocker(blocker).blocked(blocked).build());
        log.info("User {} blocked user {}", blockerId, targetId);
    }

    /** Idempotent. */
    public void unblock(String blockerId, String blockedUserId) {
        if (blockRepository.deletePair(blockerId, blockedUserId) > 0) {
            log.info("User {} unblocked user {}", blockerId, blockedUserId);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
