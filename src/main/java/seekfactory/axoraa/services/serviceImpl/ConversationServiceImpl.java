package seekfactory.axoraa.services.serviceImpl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import seekfactory.axoraa.dto.Request.message.MessageSendRequest;
import seekfactory.axoraa.dto.Request.message.StartConversationRequest;
import seekfactory.axoraa.dto.Response.manufacturer.ManufacturerResponse;
import seekfactory.axoraa.dto.Response.message.ConversationResponse;
import seekfactory.axoraa.dto.Response.message.MessageResponse;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.entity.Messages.Conversation;
import seekfactory.axoraa.entity.Messages.Message;
import seekfactory.axoraa.entity.User;
import seekfactory.axoraa.enums.NotificationType;
import seekfactory.axoraa.enums.SenderType;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ForbiddenException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;
import seekfactory.axoraa.repository.ManufacturerRepository;
import seekfactory.axoraa.repository.Messages.ConversationRepository;
import seekfactory.axoraa.repository.Messages.MessageRepository;
import seekfactory.axoraa.repository.UserRepository;
import seekfactory.axoraa.services.services.AccountDeletionService;
import seekfactory.axoraa.services.services.ConversationService;
import seekfactory.axoraa.services.services.NotificationService;
import seekfactory.axoraa.services.services.SseService;
import seekfactory.axoraa.services.services.PresenceService;
import seekfactory.axoraa.services.services.MediaStorageService;
import seekfactory.axoraa.services.services.OrderService;
import seekfactory.axoraa.repository.OrderRequestRepository;
import seekfactory.axoraa.repository.Rfqs.RfqRepository;
import seekfactory.axoraa.entity.Rfqs.Rfq;
import seekfactory.axoraa.entity.OrderRequest;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.dto.Response.message.AttachmentUploadResponse;
import seekfactory.axoraa.dto.Response.order.OrderResponse;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;
import java.util.Locale;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Manages B2B buyer-supplier chat conversations.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ConversationServiceImpl implements ConversationService {

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final ManufacturerRepository manufacturerRepository;
    private final UserRepository userRepository;
    private final ModelMapper modelMapper;
    private final SseService sseService;
    private final OrderRequestRepository orderRequestRepository;
    private final OrderService orderService;
    private final MediaStorageService mediaStorageService;
    private final RfqRepository rfqRepository;
    private final NotificationService notificationService;
    private final PresenceService presenceService;
    private final seekfactory.axoraa.services.ChatEventBus chatEventBus;
    private final org.springframework.transaction.PlatformTransactionManager transactionManager;
    private final seekfactory.axoraa.repository.UserBlockRepository userBlockRepository;

    static final String BLOCKED_MESSAGE = "You can't message this account.";

    /** Refuses when the buyer or the factory's owner has blocked the other. */
    private void requireNotBlocked(User buyer, Manufacturer manufacturer) {
        User owner = manufacturer.getUser();
        if (buyer == null || owner == null) return;
        if (userBlockRepository.existsBetween(buyer.getId(), owner.getId())) {
            throw new ForbiddenException(BLOCKED_MESSAGE);
        }
    }

    @org.springframework.context.event.EventListener
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public void onCommittedMessage(seekfactory.axoraa.services.ChatEventBus.Committed event) {
        var read = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        read.setReadOnly(true);
        MessageResponse response = read.execute(status -> messageRepository.findById(event.messageId())
                .filter(m -> m.getConversation().getId().equals(event.conversationId()))
                .map(this::mapToMessageResponse).orElse(null));
        // A slow SSE client must not hold a database connection while bytes are written.
        if (response != null) sseService.pushMessageToConversation(event.conversationId(), response);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ConversationResponse> listRecent(String userId, int limit) {
        Optional<Manufacturer> mfgOpt = manufacturerRepository.findByUserId(userId);

        List<Conversation> conversations;
        boolean isSupplier = mfgOpt.isPresent();
        // Limit in the query, not after loading the whole inbox
        Pageable page = limit > 0 ? PageRequest.of(0, limit) : Pageable.unpaged();

        if (isSupplier) {
            conversations = conversationRepository
                    .findByManufacturerIdOrderByLastMessageAtDesc(mfgOpt.get().getId(), page);
        } else {
            conversations = conversationRepository
                    .findByBuyerIdOrderByLastMessageAtDesc(userId, page);
        }

        return conversations.stream()
                .map(c -> mapToResponse(c, isSupplier))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public long unreadCount(String userId) {
        // Same side as listRecent: a factory account counts its factory inbox
        Optional<Manufacturer> mfgOpt = manufacturerRepository.findByUserId(userId);
        if (mfgOpt.isPresent()) {
            return conversationRepository.sumUnreadForManufacturer(mfgOpt.get().getId());
        }
        return conversationRepository.sumUnreadForBuyer(userId);
    }

    @Override
    public ConversationResponse getOrCreateConversation(String userId, StartConversationRequest request) {
        User buyer = userRepository.findForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

        Manufacturer manufacturer = manufacturerRepository.findById(request.getManufacturerId())
                .orElseThrow(() -> new ResourceNotFoundException("Manufacturer", "id", request.getManufacturerId()));
        if (manufacturer.getUser() != null && userId.equals(manufacturer.getUser().getId())) {
            throw new BadRequestException("You cannot message your own factory");
        }

        Optional<Conversation> existing = conversationRepository.findByBuyerIdAndManufacturerId(userId, manufacturer.getId());
        Conversation conversation;

        if (existing.isPresent()) {
            conversation = existing.get();
        } else {
            requireNotBlocked(buyer, manufacturer);
            conversation = Conversation.builder()
                    .buyer(buyer)
                    .manufacturer(manufacturer)
                    .unreadCountBuyer(0)
                    .unreadCountSupplier(0)
                    .build();
            conversation = conversationRepository.save(conversation);
        }

        if (request.getInitialMessage() != null && !request.getInitialMessage().isBlank()) {
            sendMessage(conversation.getId(), userId, MessageSendRequest.builder().messageText(request.getInitialMessage()).build());
        }

        return mapToResponse(conversation, false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MessageResponse> getMessages(String conversationId, String userId) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation", "id", conversationId));

        validateParticipant(conversation, userId);

        List<Message> messages = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId);
        return messages.stream()
                .map(this::mapToMessageResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public ConversationService.MessageSync syncMessages(String conversationId, String userId, long after) {
        assertParticipant(conversationId, userId);
        if (after < 0) throw new BadRequestException("Invalid message cursor");
        List<Message> changes = messageRepository
                .findByConversationIdAndChangeRevisionGreaterThanOrderByChangeRevisionAsc(
                        conversationId, after, PageRequest.of(0, 100));
        long cursor = changes.isEmpty() ? after : changes.getLast().getChangeRevision();
        return new ConversationService.MessageSync(changes.stream().map(this::mapToMessageResponse).toList(),
                cursor, changes.size() == 100);
    }

    private void stampChange(Conversation conversation, Message message) {
        conversation.setMessageRevision(conversation.getMessageRevision() + 1);
        message.setChangeRevision(conversation.getMessageRevision());
    }

    @Override
    public MessageResponse sendMessage(String conversationId, String userId, MessageSendRequest request) {
        Conversation conversation = conversationRepository.findForUpdate(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation", "id", conversationId));

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

        SenderType senderType;
        if (conversation.getBuyer().getId().equals(userId)) {
            senderType = SenderType.USER;
        } else if (conversation.getManufacturer().getUser() != null &&
                conversation.getManufacturer().getUser().getId().equals(userId)) {
            senderType = SenderType.FACTORY;
        } else {
            throw new ForbiddenException("You are not a participant of this conversation");
        }
        if (request.getClientMessageId() != null) {
            Optional<Message> previous = messageRepository.findByConversationIdAndSenderIdAndClientMessageId(
                    conversationId, userId, request.getClientMessageId());
            if (previous.isPresent()) return mapToMessageResponse(previous.get());
        }
        requireNotBlocked(conversation.getBuyer(), conversation.getManufacturer());
        // An open stream is not a delivery/read acknowledgment. The reader explicitly marks read.
        if (senderType == SenderType.USER) {
            conversation.setUnreadCountSupplier(conversation.getUnreadCountSupplier() + 1);
        } else {
            conversation.setUnreadCountBuyer(conversation.getUnreadCountBuyer() + 1);
        }

        String text = request.getMessageText() == null ? "" : request.getMessageText().trim();
        String attachmentUrl = blankToNull(request.getAttachmentUrl());
        if (text.isEmpty() && attachmentUrl == null) {
            throw new BadRequestException("Type a message or attach a file");
        }
        String attachmentContentType = null;
        if (attachmentUrl != null) {
            // Only files uploaded to *this* conversation may be referenced
            String prefix = attachmentBasePath(conversationId);
            if (!attachmentUrl.startsWith(prefix)) {
                throw new BadRequestException("Attachment does not belong to this conversation");
            }
            String key = attachmentUrl.substring(prefix.length());
            mediaStorageService.loadPrivate(conversationId, key); // exists + valid key
            attachmentContentType = mediaStorageService.contentTypeOf(key);
        }
        OrderRequest order = null;
        if (blankToNull(request.getOrderId()) != null) {
            order = orderRequestRepository.findById(request.getOrderId())
                    .orElseThrow(() -> new BadRequestException("Unknown order: " + request.getOrderId()));
            if (!order.getBuyer().getId().equals(conversation.getBuyer().getId())
                    || !order.getManufacturer().getId().equals(conversation.getManufacturer().getId())) {
                throw new BadRequestException("That order is not between the participants of this conversation");
            }
        }

        Message message = Message.builder()
                .conversation(conversation)
                .sender(user)
                .clientMessageId(request.getClientMessageId())
                .senderType(senderType)
                .messageText(text)
                .attachmentName(attachmentUrl != null ? truncate(request.getAttachmentName(), 255) : null)
                .attachmentSize(attachmentUrl != null ? truncate(request.getAttachmentSize(), 50) : null)
                .attachmentUrl(attachmentUrl)
                .attachmentContentType(attachmentContentType)
                .order(order)
                .isRead(false)
                .build();
        stampChange(conversation, message);
        message = messageRepository.save(message);
        conversation.setLastMessageText(!text.isEmpty() ? text
                : "\uD83D\uDCCE " + (message.getAttachmentName() != null ? message.getAttachmentName() : "Attachment"));
        conversation.setLastMessageAt(OffsetDateTime.now());
        conversationRepository.save(conversation);

        notifyRecipient(conversation, user, senderType, conversation.getLastMessageText());

        MessageResponse response = mapToMessageResponse(message);
        chatEventBus.publish(conversationId, response.getId());
        return response;
    }

    /** Like WhatsApp: a message can be edited for a short while after it was sent. */
    static final java.time.Duration EDIT_WINDOW = java.time.Duration.ofMinutes(15);
    static final String DELETED_PREVIEW = "\uD83D\uDEAB This message was deleted";

    @Override
    public MessageResponse editMessage(String conversationId, String messageId, String userId, String newText) {
        conversationRepository.findForUpdate(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation", "id", conversationId));
        Message message = ownMessage(conversationId, messageId, userId);
        if (message.getDeletedAt() != null) {
            throw new BadRequestException("This message was deleted");
        }
        if (message.getCreatedAt() != null
                && message.getCreatedAt().plus(EDIT_WINDOW).isBefore(java.time.Instant.now())) {
            throw new BadRequestException("Messages can only be edited within 15 minutes of sending");
        }
        String text = newText == null ? "" : newText.trim();
        if (text.isEmpty()) {
            throw new BadRequestException("Message can't be empty");
        }
        if (text.equals(message.getMessageText())) {
            return mapToMessageResponse(message);
        }
        message.setMessageText(text);
        message.setEditedAt(java.time.Instant.now());
        stampChange(message.getConversation(), message);
        message = messageRepository.save(message);
        refreshPreviewIfLatest(message.getConversation(), message, text);

        MessageResponse response = mapToMessageResponse(message);
        chatEventBus.publish(conversationId, response.getId());
        return response;
    }

    @Override
    public MessageResponse deleteMessage(String conversationId, String messageId, String userId) {
        conversationRepository.findForUpdate(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation", "id", conversationId));
        Message message = ownMessage(conversationId, messageId, userId);
        if (message.getDeletedAt() == null) {
            message = markDeleted(message);
        }
        MessageResponse response = mapToMessageResponse(message);
        chatEventBus.publish(conversationId, response.getId());
        return response;
    }

    @Override
    public boolean removeMessageForModeration(String messageId) {
        Message found = messageRepository.findById(messageId).orElse(null);
        if (found == null) return false;
        String conversationId = found.getConversation().getId();
        conversationRepository.findForUpdate(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation", "id", conversationId));
        if (found.getDeletedAt() != null) return false;
        Message message = markDeleted(found);
        chatEventBus.publish(conversationId, message.getId());
        log.info("Message {} in conversation {} removed by moderation", messageId, conversationId);
        return true;
    }

    /** Deleted for everyone: text and attachment are cleared; the message stays in the thread as "deleted". */
    private Message markDeleted(Message message) {
        stampChange(message.getConversation(), message);
        message.setDeletedAt(java.time.Instant.now());
        message.setMessageText("");
        message.setAttachmentName(null);
        message.setAttachmentSize(null);
        message.setAttachmentUrl(null);
        message.setAttachmentContentType(null);
        message.setOrder(null);
        message = messageRepository.save(message);
        refreshPreviewIfLatest(message.getConversation(), message, DELETED_PREVIEW);
        return message;
    }

    /** A message of this conversation that the user sent; anything else is forbidden. */
    private Message ownMessage(String conversationId, String messageId, String userId) {
        Message message = messageRepository.findById(messageId)
                .orElseThrow(() -> new ResourceNotFoundException("Message", "id", messageId));
        if (!message.getConversation().getId().equals(conversationId)) {
            throw new ResourceNotFoundException("Message", "id", messageId);
        }
        if (!message.getSender().getId().equals(userId)) {
            throw new ForbiddenException("You can only change messages you sent");
        }
        return message;
    }

    /** Keeps the inbox preview in step when the newest message changes. */
    private void refreshPreviewIfLatest(Conversation conversation, Message changed, String preview) {
        messageRepository.findFirstByConversationIdOrderByCreatedAtDesc(conversation.getId())
                .filter(latest -> latest.getId().equals(changed.getId()))
                .ifPresent(latest -> {
                    conversation.setLastMessageText(preview);
                    conversationRepository.save(conversation);
                });
    }

    @Override
    public void markAsRead(String conversationId, String userId) {
        Conversation conversation = conversationRepository.findForUpdate(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation", "id", conversationId));

        validateParticipant(conversation, userId);

        if (conversation.getBuyer().getId().equals(userId)) {
            conversation.setUnreadCountBuyer(0);
        } else {
            conversation.setUnreadCountSupplier(0);
        }

        conversationRepository.save(conversation);

        messageRepository.markReadFor(conversationId, userId);

        // Opening the chat also settles its "New message from ..." alert
        notificationService.markReadByReference(userId, NotificationType.MESSAGE, conversationId);
    }

    // ─── Private Helpers ──────────────────────────────────────

    @Override
    public ConversationResponse openForOrder(String supplierUserId, String orderId) {
        OrderRequest order = orderRequestRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", "id", orderId));
        Manufacturer manufacturer = order.getManufacturer();
        if (manufacturer.getUser() == null || !supplierUserId.equals(manufacturer.getUser().getId())) {
            throw new ForbiddenException("This order belongs to another factory");
        }
        return mapToResponse(findOrCreate(order.getBuyer(), manufacturer), true);
    }

    @Override
    public ConversationResponse openForRfq(String supplierUserId, String rfqId) {
        Rfq rfq = rfqRepository.findById(rfqId)
                .orElseThrow(() -> new ResourceNotFoundException("Rfq", "id", rfqId));
        Manufacturer manufacturer = manufacturerRepository.findByUserId(supplierUserId)
                .orElseThrow(() -> new ForbiddenException("Only factories can contact RFQ buyers"));
        User buyer = rfq.getUser();
        if (buyer == null) {
            throw new BadRequestException("This RFQ has no buyer account to message");
        }
        if (buyer.getId().equals(supplierUserId)) {
            throw new BadRequestException("You cannot message yourself");
        }
        return mapToResponse(findOrCreate(buyer, manufacturer), true);
    }

    /** One conversation per buyer-factory pair. */
    private Conversation findOrCreate(User buyer, Manufacturer manufacturer) {
        userRepository.findForUpdate(buyer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", buyer.getId()));
        return conversationRepository
                .findByBuyerIdAndManufacturerId(buyer.getId(), manufacturer.getId())
                .orElseGet(() -> {
                    requireNotBlocked(buyer, manufacturer);
                    return conversationRepository.save(Conversation.builder()
                            .buyer(buyer)
                            .manufacturer(manufacturer)
                            .unreadCountBuyer(0)
                            .unreadCountSupplier(0)
                            .build());
                });
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderResponse> listConversationOrders(String conversationId, String userId) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation", "id", conversationId));
        validateParticipant(conversation, userId);
        boolean supplierView = !conversation.getBuyer().getId().equals(userId);
        return orderService.listOrdersBetween(conversation.getBuyer().getId(),
                conversation.getManufacturer().getId(), supplierView);
    }

    @Override
    public AttachmentUploadResponse uploadAttachment(String conversationId, String userId, MultipartFile file) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation", "id", conversationId));
        validateParticipant(conversation, userId);
        requireNotBlocked(conversation.getBuyer(), conversation.getManufacturer());
        String key = mediaStorageService.storePrivate(conversationId, file);
        String original = file.getOriginalFilename();
        String name = original != null && !original.isBlank()
                ? truncate(original.replaceAll("[\\\\/\\r\\n]", "_"), 255) : key;
        return AttachmentUploadResponse.builder()
                .url(attachmentBasePath(conversationId) + key)
                .name(name)
                .size(humanSize(file.getSize()))
                .contentType(mediaStorageService.contentTypeOf(key))
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public Resource loadAttachment(String conversationId, String userId, String key) {
        assertParticipant(conversationId, userId);
        return mediaStorageService.loadPrivate(conversationId, key);
    }

    @Override
    @Transactional(readOnly = true)
    public void assertParticipant(String conversationId, String userId) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation", "id", conversationId));
        validateParticipant(conversation, userId);
    }

    private static String attachmentBasePath(String conversationId) {
        return "/api/v1/conversations/" + conversationId + "/attachments/";
    }

    private static MessageResponse.OrderContext toOrderContext(OrderRequest order) {
        if (order == null) return null;
        return MessageResponse.OrderContext.builder()
                .id(order.getId())
                .referenceNumber(order.getReferenceNumber())
                .productName(order.getProductName())
                .productSlug(order.getProductSlug())
                .quantity(order.getQuantity())
                .unit(order.getUnit())
                .status(order.getStatus().name())
                .build();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    /** One unread alert per conversation: further messages only bump the chat's unread count. */
    private void notifyRecipient(Conversation conversation, User sender, SenderType senderType, String preview) {
        User recipient = senderType == SenderType.USER
                ? conversation.getManufacturer().getUser()
                : conversation.getBuyer();
        String from = senderType == SenderType.USER ? sender.getName() : conversation.getManufacturer().getName();
        String body = preview.length() > 140 ? preview.substring(0, 137) + "..." : preview;
        notificationService.notifyOnce(recipient, NotificationType.MESSAGE,
                "New message from " + from, body, conversation.getId());
    }

    private void validateParticipant(Conversation conversation, String userId) {
        boolean isBuyer = conversation.getBuyer().getId().equals(userId);
        boolean isSupplier = conversation.getManufacturer().getUser() != null &&
                conversation.getManufacturer().getUser().getId().equals(userId);

        if (!isBuyer && !isSupplier) {
            throw new ForbiddenException("You are not authorized to access this conversation");
        }
    }

    private ConversationResponse mapToResponse(Conversation conversation, boolean isSupplierView) {
        Manufacturer manufacturer = conversation.getManufacturer();

        ManufacturerResponse mfgResponse = modelMapper.map(manufacturer, ManufacturerResponse.class);
        mfgResponse.setExportCountries(new ArrayList<>(manufacturer.getExportCountries()));
        mfgResponse.setCategoryIds(manufacturer.getCategories().stream()
                .map(c -> c.getId())
                .collect(Collectors.toList()));

        int unread = isSupplierView ? conversation.getUnreadCountSupplier() : conversation.getUnreadCountBuyer();
        User counterpart = isSupplierView ? conversation.getBuyer() : manufacturer.getUser();
        String counterpartId = counterpart != null ? counterpart.getId() : null;
        java.time.Instant lastSeen = presenceService.lastSeen(counterpartId);
        
        String buyerCompany = conversation.getBuyer().getCompanyName();
        if (conversation.getBuyer().getDeletedAt() != null) {
            buyerCompany = AccountDeletionService.DELETED_NAME;  // not the generic fallback below
        } else if (buyerCompany == null || buyerCompany.trim().isEmpty()) {
            buyerCompany = "Global Buyer";
        }

        return ConversationResponse.builder()
                .id(conversation.getId())
                .manufacturerId(manufacturer.getId())
                .buyerId(conversation.getBuyer().getId())
                .buyerName(conversation.getBuyer().getName())
                .buyerCompany(buyerCompany)
                .buyerAvatarUrl(conversation.getBuyer().getAvatarUrl())
                .lastMessage(conversation.getLastMessageText())
                .lastMessageAt(conversation.getLastMessageAt() != null
                        ? conversation.getLastMessageAt().toString() : null)
                .unreadCount(unread)
                .counterpartOnline(presenceService.isOnline(counterpartId))
                .counterpartLastSeenAt(lastSeen != null ? lastSeen.toString() : null)
                .manufacturer(mfgResponse)
                .build();
    }

    private MessageResponse mapToMessageResponse(Message message) {
        return MessageResponse.builder()
                .id(message.getId())
                .changeRevision(message.getChangeRevision())
                .conversationId(message.getConversation().getId())
                .senderId(message.getSender().getId())
                .senderType(message.getSenderType().name())
                .senderName(message.getSender().getName())
                .senderAvatarUrl(message.getSender().getAvatarUrl())
                .messageText(message.getMessageText())
                .attachmentName(message.getAttachmentName())
                .attachmentSize(message.getAttachmentSize())
                .attachmentUrl(message.getAttachmentUrl())
                .attachmentContentType(message.getAttachmentContentType())
                .order(toOrderContext(message.getOrder()))
                .isRead(Boolean.TRUE.equals(message.getIsRead()))
                .createdAt(message.getCreatedAt() != null ? message.getCreatedAt().toString() : OffsetDateTime.now().toString())
                .editedAt(message.getEditedAt() != null ? message.getEditedAt().toString() : null)
                .deleted(message.getDeletedAt() != null)
                .build();
    }
}
