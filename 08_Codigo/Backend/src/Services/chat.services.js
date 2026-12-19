const messages = require('../repositories/message.repositories');

async function sendMessage(roomId, userId, content) {
  if (typeof content !== 'string') {
    throw new Error('INVALID_CONTENT');
  }

  const normalizedContent = content.trim();

  if (!normalizedContent || normalizedContent.length > 10000) {
    throw new Error('INVALID_CONTENT');
  }

  const isMember = await messages.isRoomMember(roomId, userId);

  if (!isMember) {
    throw new Error('ROOM_ACCESS_DENIED');
  }

  // Persistir antes de distribuir a mensagem.
  return messages.createMessage(roomId, userId, normalizedContent);
}

async function isRoomMember(roomId, userId) {
  return messages.isRoomMember(roomId, userId);
}

async function sendAttachmentMessage(
  roomId,
  userId,
  caption,
  attachment
) {
  if (caption != null && typeof caption !== 'string') {
    throw new Error('INVALID_CONTENT');
  }

  const normalizedCaption = caption == null ? '' : caption.trim();

  if (normalizedCaption.length > 10000) {
    throw new Error('INVALID_CONTENT');
  }

  const isMember = await messages.isRoomMember(roomId, userId);
  if (!isMember) {
    throw new Error('ROOM_ACCESS_DENIED');
  }

  const allowedMimeTypes = new Set([
    'image/jpeg',
    'image/png',
    'image/webp',
    'image/gif',
    'application/pdf',
  ]);

  const uuidPattern =
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

  if (
    !attachment ||
    typeof attachment.storageKey !== 'string' ||
    !uuidPattern.test(attachment.storageKey) ||
    typeof attachment.originalFilename !== 'string' ||
    !attachment.originalFilename.trim() ||
    attachment.originalFilename.length > 255 ||
    !allowedMimeTypes.has(attachment.mimeType) ||
    !Number.isInteger(attachment.sizeBytes) ||
    attachment.sizeBytes < 1 ||
    attachment.sizeBytes > 10 * 1024 * 1024 ||
    typeof attachment.sha256 !== 'string' ||
    !/^[0-9a-f]{64}$/.test(attachment.sha256)
  ) {
    throw new Error('INVALID_ATTACHMENT');
  }

  return messages.createAttachmentMessage(
    roomId,
    userId,
    normalizedCaption,
    attachment
  );
}

async function getAttachmentForUser(attachmentId, userId) {
  const uuidPattern =
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

  if (typeof attachmentId !== 'string' || !uuidPattern.test(attachmentId)) {
    throw new Error('INVALID_ATTACHMENT_ID');
  }

  return messages.getAttachmentForUser(attachmentId, userId);
}

async function sendBotMessage(roomId, botId, content) {
  if (typeof content !== 'string') {
    throw new Error('INVALID_CONTENT');
  }

  const normalizedContent = content.trim();

  if (!normalizedContent || normalizedContent.length > 10000) {
    throw new Error('INVALID_CONTENT');
  }

  return messages.createBotMessage(roomId, botId, normalizedContent);
}

async function getMessageReceipts(roomId, messageId, userId) {
  const isMember = await messages.isRoomMember(roomId, userId);
  if (!isMember) throw new Error('ROOM_ACCESS_DENIED');

  return messages.getMessageReceipts(roomId, messageId, userId);
}

async function markMessageDelivered(messageId, userId) {
  const receipt = await messages.markMessageDelivered(messageId, userId);

  if (!receipt) {
    throw new Error('RECEIPT_NOT_FOUND');
  }

  return receipt;
}

async function markMessageRead(messageId, userId) {
  const receipt = await messages.markMessageRead(messageId, userId);

  if (!receipt) {
    throw new Error('RECEIPT_NOT_FOUND');
  }

  return receipt;
}

async function getRoomMessages(roomId, userId, limit = 50, before = null) {
  const isMember = await messages.isRoomMember(roomId, userId);

  if (!isMember) {
    throw new Error('ROOM_ACCESS_DENIED');
  }

  return messages.listMessages(roomId, userId, limit, before);
}


async function searchMessages(userId, searchTerm, limit = 50, before = null) {
  if (typeof searchTerm !== 'string') {
    throw new Error('INVALID_SEARCH_TERM');
  }

  const normalizedTerm = searchTerm.trim();

  if (normalizedTerm.length < 3 || normalizedTerm.length > 200) {
    throw new Error('INVALID_SEARCH_TERM');
  }

  if (!Number.isInteger(limit) || limit < 1 || limit > 100) {
    throw new Error('INVALID_SEARCH_LIMIT');
  }

  let cursor = null;

  if (before !== null) {
    try {
      if (typeof before !== 'string' || before.length > 512) {
        throw new Error('Invalid cursor');
      }

      const decoded = JSON.parse(Buffer.from(before, 'base64url').toString('utf8'));
      const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

      if (
        !decoded ||
        typeof decoded.createdAt !== 'string' ||
        Number.isNaN(Date.parse(decoded.createdAt)) ||
        typeof decoded.id !== 'string' ||
        !uuidPattern.test(decoded.id)
      ) {
        throw new Error('Invalid cursor');
      }

      cursor = {
        createdAt: decoded.createdAt,
        id: decoded.id,
      };
    } catch {
      throw new Error('INVALID_SEARCH_CURSOR');
    }
  }

  const foundMessages = await messages.searchMessages(
    userId,
    normalizedTerm,
    limit + 1,
    cursor
  );

  const hasMore = foundMessages.length > limit;
  const pageMessages = foundMessages.slice(0, limit);
  const lastMessage = pageMessages[pageMessages.length - 1];

  const nextCursor = hasMore && lastMessage
    ? Buffer.from(JSON.stringify({
        createdAt: lastMessage.created_at,
        id: lastMessage.id,
      })).toString('base64url')
    : null;

  return {
    messages: pageMessages,
    nextCursor,
  };
}

async function searchRoomMessages(roomId, userId, searchTerm, limit = 20) {
  if (typeof searchTerm !== 'string') {
    throw new Error('INVALID_SEARCH_TERM');
  }

  const normalizedTerm = searchTerm.trim();

  if (normalizedTerm.length < 2 || normalizedTerm.length > 200) {
    throw new Error('INVALID_SEARCH_TERM');
  }

  if (!Number.isInteger(limit) || limit < 1 || limit > 50) {
    throw new Error('INVALID_SEARCH_LIMIT');
  }

  return messages.searchRoomMessages(
    roomId,
    userId,
    normalizedTerm,
    limit
  );
}


const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

function validateReactionInput(messageId, emoji) {
  if (typeof messageId !== 'string' || !UUID_REGEX.test(messageId)) {
    throw new Error('INVALID_MESSAGE_ID');
  }

  if (typeof emoji !== 'string') {
    throw new Error('INVALID_EMOJI');
  }

  const normalizedEmoji = emoji.trim();
  const codePoints = Array.from(normalizedEmoji);

  const isEmoji =
    /[\p{Extended_Pictographic}\p{Regional_Indicator}]/u.test(normalizedEmoji) ||
    /^[0-9#*]\uFE0F?\u20E3$/u.test(normalizedEmoji);

  if (
    !normalizedEmoji ||
    codePoints.length > 32 ||
    /[\u0000-\u001F\u007F]/u.test(normalizedEmoji) ||
    !isEmoji
  ) {
    throw new Error('INVALID_EMOJI');
  }

  return normalizedEmoji;
}

async function addMessageReaction(messageId, userId, emoji) {
  const normalizedEmoji = validateReactionInput(messageId, emoji);

  const context = await messages.getMessageReactionContext(messageId, userId);
  if (!context) {
    throw new Error('MESSAGE_NOT_FOUND_OR_ACCESS_DENIED');
  }

  const reaction = await messages.addMessageReaction(
    messageId,
    userId,
    normalizedEmoji
  );

  if (!reaction) {
    throw new Error('MESSAGE_NOT_FOUND_OR_ACCESS_DENIED');
  }

  return {
    ...reaction,
    room_id: context.room_id,
  };
}

async function removeMessageReaction(messageId, userId, emoji) {
  const normalizedEmoji = validateReactionInput(messageId, emoji);

  const context = await messages.getMessageReactionContext(messageId, userId);
  if (!context) {
    throw new Error('MESSAGE_NOT_FOUND_OR_ACCESS_DENIED');
  }

  const reaction = await messages.removeMessageReaction(
    messageId,
    userId,
    normalizedEmoji
  );

  if (!reaction) {
    throw new Error('REACTION_NOT_FOUND');
  }

  return {
    ...reaction,
    room_id: context.room_id,
  };
}

async function getMessageReactions(messageId, userId) {
  if (typeof messageId !== 'string' || !UUID_REGEX.test(messageId)) {
    throw new Error('INVALID_MESSAGE_ID');
  }

  const context = await messages.getMessageReactionContext(messageId, userId);
  if (!context) {
    throw new Error('MESSAGE_NOT_FOUND_OR_ACCESS_DENIED');
  }

  const reactions = await messages.getMessageReactions(messageId, userId);

  return {
    messageId,
    roomId: context.room_id,
    reactions,
  };
}

module.exports = {
  sendMessage,
  isRoomMember,
  sendAttachmentMessage,
  getAttachmentForUser,
  sendBotMessage,
  getRoomMessages,
  searchMessages,
  getMessageReceipts,
  markMessageDelivered,
  markMessageRead,
  addMessageReaction,
  removeMessageReaction,
  getMessageReactions,
    searchRoomMessages,
};