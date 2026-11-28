package com.course_aura_hub.chat.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Chat request and response bodies. People are named by {@link Person}: learners see other learners by a short
 * name ("Jane L."), staff are shown in full, and emails appear only in admin-only responses.
 */
public final class ChatDtos {

    public static final int MAX_BODY_LENGTH = 4000;
    public static final int MAX_MENTIONS = 20;
    public static final int MAX_CAPTION_LENGTH = 300;
    public static final int MAX_VOICE_MS = 300_000;
    public static final int MAX_FORWARD_TARGETS = 5;

    private ChatDtos() {
    }

    // ---- Requests ----

    public record DirectRequest(@NotNull(message = "Choose who to message") UUID userId) {
    }

    /**
     * @param clientMessageId the sender's own id for this message; sending again with the same id returns the
     *                        first message instead of storing a copy
     */
    public record SendMessageRequest(
            @NotNull(message = "clientMessageId is required") UUID clientMessageId,
            @Size(max = MAX_BODY_LENGTH, message = "Messages can be at most 4000 characters") String body,
            @Size(max = 5, message = "Attach at most 5 files") List<UUID> attachmentIds,
            // An earlier message in the same conversation this one replies to
            Integer replyToMessageId,
            // People the text @mentions (group and course chats); only those who can read the conversation count
            @Size(max = MAX_MENTIONS, message = "Mention at most 20 people") List<UUID> mentionUserIds,
            // The files with a caption each; when set, it is used instead of attachmentIds
            @Valid @Size(max = 5, message = "Attach at most 5 files") List<AttachmentInput> attachments
    ) {

        public SendMessageRequest(UUID clientMessageId, String body, List<UUID> attachmentIds, Integer replyToMessageId,
                                  List<UUID> mentionUserIds) {
            this(clientMessageId, body, attachmentIds, replyToMessageId, mentionUserIds, null);
        }

        public SendMessageRequest(UUID clientMessageId, String body, List<UUID> attachmentIds) {
            this(clientMessageId, body, attachmentIds, null, null, null);
        }

        public SendMessageRequest(UUID clientMessageId, String body, List<UUID> attachmentIds, Integer replyToMessageId) {
            this(clientMessageId, body, attachmentIds, replyToMessageId, null, null);
        }
    }

    /** A file to send, with what the sender writes about it. */
    public record AttachmentInput(
            @NotNull(message = "fileId is required") UUID fileId,
            @Size(max = MAX_CAPTION_LENGTH, message = "Captions can be at most 300 characters") String caption,
            // How long a voice message is; only kept for audio files
            @PositiveOrZero(message = "durationMs can't be negative")
            @Max(value = MAX_VOICE_MS, message = "Voice messages can be at most 5 minutes") Integer durationMs
    ) {
    }

    public record ReadRequest(@NotNull(message = "messageId is required") @Positive Integer messageId) {
    }

    /**
     * A message search.
     *
     * @param q      the text to find (2 to 100 characters); may be left out when {@code has} is set
     * @param has    file, image or link
     * @param from   messages sent at or after this moment
     * @param to     messages sent before this moment
     * @param before a page cursor: messages older than this id
     */
    public record SearchRequest(String q, Integer conversationId, UUID senderId, String has, Instant from, Instant to,
                                Integer before, int limit) {
    }

    /**
     * The new text; may be empty only when the message has files.
     *
     * @param mentionUserIds who the new text @mentions; left out, the mentions stay as they were
     */
    public record EditMessageRequest(
            @Size(max = MAX_BODY_LENGTH, message = "Messages can be at most 4000 characters") String body,
            @Size(max = MAX_MENTIONS, message = "Mention at most 20 people") List<UUID> mentionUserIds
    ) {
    }

    /** @param emoji one of the offered reactions: 👍 ❤️ 😂 😮 😢 🎉 */
    public record ReactRequest(
            @NotBlank(message = "Choose a reaction") @Size(max = 16, message = "Choose one of the offered reactions") String emoji
    ) {
    }

    /** Only the fields that are set change. {@code pinned} keeps it at the top of my list. */
    public record ConversationUpdateRequest(Boolean muted, Boolean hidden, Boolean pinned) {
    }

    /** @param showPresence whether direct contacts see when I'm active; unchanged when null */
    public record SettingsRequest(
            @NotBlank(message = "Choose who may message you") String directMessages,
            Boolean showPresence
    ) {
    }

    public record CreateGroupRequest(
            @NotBlank(message = "Give the group a name") @Size(max = 80, message = "Group names can be at most 80 characters") String title,
            @Size(max = 500, message = "Descriptions can be at most 500 characters") String description,
            Boolean allowMemberInvites,
            @Size(max = 20, message = "Invite at most 20 people at a time") List<UUID> inviteUserIds
    ) {
    }

    /** Only the fields that are set change; {@code version} must match the group's current version. */
    public record UpdateGroupRequest(
            @Size(min = 1, max = 80, message = "Group names can be 1 to 80 characters") String title,
            @Size(max = 500, message = "Descriptions can be at most 500 characters") String description,
            Boolean allowMemberInvites,
            @NotNull(message = "version is required") Integer version
    ) {
    }

    public record InviteRequest(
            @NotEmpty(message = "Choose who to invite") @Size(max = 20, message = "Invite at most 20 people at a time") List<UUID> userIds
    ) {
    }

    public record RoleRequest(@NotBlank(message = "Choose a role") String role) {
    }

    public record TransferRequest(@NotNull(message = "Choose the new owner") UUID userId) {
    }

    public record RestrictionRequest(
            @NotNull(message = "Choose when the restriction ends") @Future(message = "The end must be in the future") Instant until,
            @NotBlank(message = "Give a reason") @Size(max = 500, message = "Reasons can be at most 500 characters") String reason
    ) {
    }

    // ---- WebSocket commands (/app/chat.*) ----

    public record SocketSend(Integer conversationId, UUID clientMessageId, String body, List<UUID> attachmentIds,
                             Integer replyToMessageId, List<UUID> mentionUserIds) {
    }

    public record SocketCursor(Integer conversationId, Integer messageId) {
    }

    public record SocketTyping(Integer conversationId) {
    }

    // ---- Responses ----

    /** @param staff an instructor or admin, shown by full name */
    public record Person(UUID id, String name, String avatarUrl, boolean staff) {
    }

    /**
     * @param url         a short-lived signed link that opens the file; null when file storage is off
     * @param downloadUrl the same file as a download under its name
     * @param caption     what the sender wrote about it, or null
     * @param durationMs  how long a voice message is; null for other files
     */
    public record Attachment(Integer id, String fileName, String contentType, long size, String url, String downloadUrl,
                             String caption, Integer durationMs) {
    }

    /**
     * The message a reply quotes.
     *
     * @param preview a short text, or "Message deleted" / "Message hidden" once it is gone
     */
    public record ReplyRef(Integer id, Person sender, String preview, boolean unavailable) {
    }

    /**
     * Everyone who reacted to a message with one emoji.
     *
     * @param mine   whether the viewer is one of them
     * @param people the most recent few of them (at most 3, newest first), for a "Jane L., Bo K. and 4 others" label
     */
    public record Reaction(String emoji, long count, boolean mine, List<Person> people) {
    }

    /**
     * @param sender          null for system lines and for messages of a deleted account
     * @param replyTo         the quoted message, when this one is a reply
     * @param reactions       by emoji, in the order they were first used; empty once the message is deleted or hidden
     * @param body            null once the message is deleted or hidden
     * @param clientMessageId only on your own messages
     * @param editedAt        when the sender last edited it, or null
     * @param mentions        people it @mentions; empty once deleted or hidden
     * @param answerId        on a question: the reply marked as its answer, or null
     * @param answer          this reply is the marked answer to the message it quotes
     */
    public record Message(
            Integer id,
            Integer conversationId,
            String kind,
            Person sender,
            String body,
            boolean deleted,
            boolean hidden,
            List<Attachment> attachments,
            ReplyRef replyTo,
            List<Reaction> reactions,
            UUID clientMessageId,
            boolean mine,
            Instant createdAt,
            Instant editedAt,
            List<Person> mentions,
            Integer answerId,
            boolean answer,
            // Who first wrote a forwarded message; null for messages written here
            Person forwardedFrom,
            boolean forwarded
    ) {
    }

    /** Sends a copy of a message, files included, into a few of my conversations. */
    public record ForwardRequest(
            @NotEmpty(message = "Pick at least one conversation")
            @Size(max = MAX_FORWARD_TARGETS, message = "Forward to at most 5 conversations at once")
            List<@NotNull Integer> conversationIds
    ) {
    }

    public record MessagePage(List<Message> items, boolean hasMore) {
    }

    /** A conversation a search hit is in, named for the viewer. @param peer the other person, for direct ones */
    public record ConversationRef(Integer id, String type, String title, CourseRef course, Person peer) {
    }

    public record SearchHit(Message message, ConversationRef conversation) {
    }

    /** @param nextCursor pass as {@code before} for older hits; null when there are none */
    public record SearchPage(List<SearchHit> items, String nextCursor) {
    }

    public record CourseRef(Integer id, String slug, String title) {
    }

    public record LastMessage(Integer id, String preview, Person sender, Instant createdAt) {
    }

    public record Group(String description, boolean allowMemberInvites, long memberCount, int version, UUID ownerId) {
    }

    /**
     * Whether someone is in chat right now ("Active now"), or when they last were ("Active 5m ago").
     *
     * @param lastSeenAt null when they have never been online in chat
     */
    public record Presence(boolean online, Instant lastSeenAt) {
    }

    /**
     * A message pinned at the top of a conversation.
     *
     * @param preview  a short text of the message
     * @param pinnedBy who pinned it; null if their account is gone
     */
    public record Pin(Integer messageId, String preview, Person sender, Person pinnedBy, Instant pinnedAt) {
    }

    /** How far the other person in a direct conversation has got: "Delivered" and "Seen" ticks. */
    public record Receipt(int deliveredMessageId, int readMessageId) {
    }

    /**
     * @param peer           the other person, for direct conversations
     * @param unreadMentions unread messages that @mention me
     * @param hidden         I hid it from my list and no message has arrived since
     * @param pinned         I keep it at the top of my list
     * @param readOnlyReason why you can't send right now, or null when you can
     * @param myRole         owner, admin or member in a group; member elsewhere; null without a membership
     * @param peerReceipt    direct conversations only
     * @param peerPresence   direct conversations only; null when the peer hides it or either of you blocked the other
     * @param pins           pinned messages, newest pin first
     * @param canPin         whether I may pin and unpin here
     */
    public record Conversation(
            Integer id,
            String type,
            String status,
            String title,
            CourseRef course,
            Person peer,
            LastMessage lastMessage,
            long unread,
            long unreadMentions,
            boolean muted,
            boolean hidden,
            boolean pinned,
            boolean canSend,
            String readOnlyReason,
            String myRole,
            int lastReadMessageId,
            Group group,
            Receipt peerReceipt,
            Presence peerPresence,
            List<Pin> pins,
            boolean canPin,
            Instant lastActivityAt
    ) {
    }

    public record ConversationPage(List<Conversation> items, String nextCursor) {
    }

    public record UnreadCount(long total) {
    }

    /** @param url the WebSocket URL path to connect to with the ticket as the {@code ticket} query parameter */
    public record SocketTicket(String ticket, String url, Instant expiresAt) {
    }

    /** @param showPresence whether direct contacts see when I'm active */
    public record Settings(String directMessages, boolean showPresence) {
    }

    public record BlockedUser(Person user, Instant blockedAt) {
    }

    public record MemberPage(List<Person> items, String nextCursor) {
    }

    public record GroupMember(Person user, String role, Instant joinedAt) {
    }

    public record Invite(
            Integer id,
            Integer conversationId,
            String groupTitle,
            CourseRef course,
            Person inviter,
            Person invitee,
            String status,
            Instant createdAt,
            Instant expiresAt
    ) {
    }

    /** @param status invited, already_invited, already_member, unavailable or group_full */
    public record InviteResult(UUID userId, String status, Integer inviteId) {
    }

    public record InviteResults(List<InviteResult> results) {
    }

    public record GroupCreated(Conversation conversation, List<InviteResult> invites) {
    }

    // ---- Admin-only responses (may include emails) ----

    public record SupportRequester(UUID id, String name, String email) {
    }

    public record SupportThread(
            Integer id,
            String status,
            SupportRequester requester,
            LastMessage lastMessage,
            Instant createdAt,
            Instant lastActivityAt
    ) {
    }

    public record SupportPage(List<SupportThread> items, int page, int size, long total) {
    }

    /**
     * A reported message with the ten messages before and after it, for the admin deciding on the report.
     *
     * @param edits earlier texts of those messages, oldest first, so an edit can't hide what was reported
     */
    public record ReportContext(
            Integer reportId,
            Integer conversationId,
            String conversationType,
            CourseRef course,
            Integer messageId,
            List<Message> messages,
            List<MessageEdit> edits
    ) {
    }

    /** @param body the text before this edit; null when the message had only files */
    public record MessageEdit(Integer messageId, String body, Instant editedAt) {
    }

    public record Restriction(UUID userId, Instant until, String reason, Instant createdAt) {
    }

    // ---- WebSocket events on /user/queue/chat ----

    /** @param type for example message.created, read, typing, access.lost */
    public record Event(String type, Object data) {
    }
}
