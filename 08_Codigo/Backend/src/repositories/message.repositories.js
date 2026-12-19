const { pool } = require('../config/database');

async function isRoomMember(roomId, userId) {
  const result = await pool.query(
    `SELECT 1
     FROM room_members
     WHERE room_id = $1 AND user_id = $2
     LIMIT 1`,
    [roomId, userId]
  );

  return result.rowCount > 0;
}

async function getUserRooms(userId) {
  const result = await pool.query(
    `SELECT room_id
     FROM room_members
     WHERE user_id = $1`,
    [userId]
  );

  return result.rows.map(row => row.room_id);
}

async function createMessage(roomId, senderId, content) {
  const client = await pool.connect();

  try {
    await client.query('BEGIN');

    const messageResult = await client.query(
      `INSERT INTO messages (room_id, sender_id, content)
       VALUES ($1, $2, $3)
       RETURNING id, room_id, sender_id, content, created_at,
       (SELECT username FROM users WHERE users.id = messages.sender_id) AS sender_username`,
      [roomId, senderId, content]
    );

    const message = messageResult.rows[0];

    await client.query(
      `INSERT INTO message_receipts (message_id, user_id)
       SELECT $1, user_id
       FROM room_members
       WHERE room_id = $2 AND user_id <> $3
       ON CONFLICT (message_id, user_id) DO NOTHING`,
      [message.id, roomId, senderId]
    );

    await client.query('COMMIT');

    return {
      ...message,
      status: 'sent',
    };
  } catch (error) {
    await client.query('ROLLBACK');
    throw error;
  } finally {
    client.release();
  }
}

async function createBotMessage(roomId, botId, content) {
  const client = await pool.connect();

  try {
    await client.query('BEGIN');

    const messageResult = await client.query(
      `INSERT INTO messages (room_id, sender_id, content)
       VALUES ($1, $2, $3)
       RETURNING id, room_id, sender_id, content, created_at,
       (SELECT username FROM users WHERE users.id = messages.sender_id) AS sender_username`,
      [roomId, botId, content]
    );

    const message = messageResult.rows[0];

    await client.query(
      `INSERT INTO message_receipts (message_id, user_id)
       SELECT $1, user_id
       FROM room_members
       WHERE room_id = $2 AND user_id <> $3
       ON CONFLICT (message_id, user_id) DO NOTHING`,
      [message.id, roomId, botId]
    );

    await client.query('COMMIT');

    return {
      ...message,
      status: 'sent',
    };
  } catch (error) {
    await client.query('ROLLBACK');
    throw error;
  } finally {
    client.release();
  }
}

async function createAttachmentMessage(
  roomId,
  senderId,
  content,
  attachment
) {
  const client = await pool.connect();

  try {
    await client.query('BEGIN');

    const messageResult = await client.query(
      `INSERT INTO messages (
         room_id, sender_id, content, message_type
       )
       VALUES ($1, $2, $3, 'attachment')
       RETURNING id, room_id, sender_id, content, message_type, created_at,
       (SELECT username FROM users WHERE users.id = messages.sender_id) AS sender_username`,
      [roomId, senderId, content]
    );

    const message = messageResult.rows[0];

    const attachmentResult = await client.query(
      `INSERT INTO message_attachments (
         message_id,
         storage_key,
         original_filename,
         mime_type,
         size_bytes,
         sha256
       )
       VALUES ($1, $2, $3, $4, $5, $6)
       RETURNING id, original_filename, mime_type, size_bytes, created_at`,
      [
        message.id,
        attachment.storageKey,
        attachment.originalFilename,
        attachment.mimeType,
        attachment.sizeBytes,
        attachment.sha256,
      ]
    );

    await client.query(
      `INSERT INTO message_receipts (message_id, user_id)
       SELECT $1, user_id
       FROM room_members
       WHERE room_id = $2 AND user_id <> $3
       ON CONFLICT (message_id, user_id) DO NOTHING`,
      [message.id, roomId, senderId]
    );

    await client.query('COMMIT');

    return {
      ...message,
      attachment: attachmentResult.rows[0],
      status: 'sent',
    };
  } catch (error) {
    await client.query('ROLLBACK');
    throw error;
  } finally {
    client.release();
  }
}

async function getAttachmentForUser(attachmentId, userId) {
  const result = await pool.query(
    `SELECT
       attachment.id,
       attachment.message_id,
       attachment.storage_key,
       attachment.original_filename,
       attachment.mime_type,
       attachment.size_bytes,
       CASE attachment.mime_type
         WHEN 'image/jpeg' THEN 'jpg'
         WHEN 'image/png' THEN 'png'
         WHEN 'image/webp' THEN 'webp'
         WHEN 'image/gif' THEN 'gif'
         WHEN 'application/pdf' THEN 'pdf'
         ELSE NULL
       END AS extension,
       message.room_id
     FROM message_attachments AS attachment
     JOIN messages AS message
       ON message.id = attachment.message_id
     JOIN room_members AS member
       ON member.room_id = message.room_id
      AND member.user_id = $2
     WHERE attachment.id = $1
       AND message.deleted_at IS NULL
     LIMIT 1`,
    [attachmentId, userId]
  );

  return result.rows[0] || null;
}

async function markMessageDelivered(messageId, userId) {
  const result = await pool.query(
    `UPDATE message_receipts AS receipt
     SET delivered_at = COALESCE(receipt.delivered_at, NOW())
     FROM messages AS message
     WHERE receipt.message_id = $1
       AND receipt.user_id = $2
       AND message.id = receipt.message_id
       AND message.sender_id <> $2
       AND EXISTS (
         SELECT 1
         FROM room_members AS member
         WHERE member.room_id = message.room_id
           AND member.user_id = $2
       )
     RETURNING receipt.message_id, receipt.user_id,
               receipt.delivered_at, receipt.read_at,
               message.sender_id, message.room_id`,
    [messageId, userId]
  );

  return result.rows[0] || null;
}

async function markMessageRead(messageId, userId) {
  const result = await pool.query(
    `UPDATE message_receipts AS receipt
     SET delivered_at = COALESCE(receipt.delivered_at, NOW()),
         read_at = COALESCE(receipt.read_at, NOW())
     FROM messages AS message
     WHERE receipt.message_id = $1
       AND receipt.user_id = $2
       AND message.id = receipt.message_id
       AND message.sender_id <> $2
       AND EXISTS (
         SELECT 1
         FROM room_members AS member
         WHERE member.room_id = message.room_id
           AND member.user_id = $2
       )
     RETURNING receipt.message_id, receipt.user_id,
               receipt.delivered_at, receipt.read_at,
               message.sender_id, message.room_id`,
    [messageId, userId]
  );

  return result.rows[0] || null;
}

async function getMessageReceipts(roomId, messageId, userId) {
  const result = await pool.query(
    `SELECT receipt.user_id, receipt.delivered_at, receipt.read_at
     FROM message_receipts AS receipt
     JOIN messages AS message ON message.id = receipt.message_id
     WHERE message.id = $1
       AND message.room_id = $2
       AND EXISTS (
         SELECT 1
         FROM room_members AS member
         WHERE member.room_id = $2
           AND member.user_id = $3
       )
     ORDER BY receipt.user_id`,
    [messageId, roomId, userId]
  );

  return result.rows;
}

async function listMessages(roomId, userId, limit = 50, before = null) {
  const result = await pool.query(
    `SELECT
       message.id,
       message.room_id,
       message.sender_id,
       (SELECT username FROM users WHERE users.id = message.sender_id) AS sender_username,
       message.content,
       message.message_type,
       message.created_at,
       attachment.data AS attachment,
       CASE
         WHEN message.sender_id = $2 THEN
           CASE
             WHEN COUNT(receipt.user_id) = 0 THEN 'sent'
             WHEN BOOL_AND(receipt.read_at IS NOT NULL) THEN 'read'
             WHEN BOOL_AND(receipt.delivered_at IS NOT NULL) THEN 'delivered'
             ELSE 'sent'
           END
         ELSE
           COALESCE(
             MAX(
               CASE
                 WHEN receipt.read_at IS NOT NULL THEN 'read'
                 WHEN receipt.delivered_at IS NOT NULL THEN 'delivered'
                 ELSE 'sent'
               END
             ),
             'sent'
           )
       END AS status
     FROM messages AS message
     LEFT JOIN message_receipts AS receipt
       ON receipt.message_id = message.id
      AND (message.sender_id = $2 OR receipt.user_id = $2)
     LEFT JOIN LATERAL (
      SELECT jsonb_build_object(
        'id', item.id,
        'originalFilename', item.original_filename,
        'mimeType', item.mime_type,
        'sizeBytes', item.size_bytes,
        'createdAt', item.created_at
      ) AS data
      FROM message_attachments AS item
      WHERE item.message_id = message.id
      ORDER BY item.created_at
      LIMIT 1
    ) AS attachment ON TRUE
    WHERE message.room_id = $1
       AND ($3::timestamptz IS NULL OR message.created_at < $3)
     GROUP BY message.id, attachment.data
     ORDER BY message.created_at DESC, message.id DESC
     LIMIT $4`,
    [roomId, userId, before, limit]
  );

  return result.rows.reverse();
}

async function searchMessages(userId, searchTerm, limit = 50, before = null) {
  const escapedTerm = searchTerm.replace(/[\\%_]/g, '\\$&');

  const result = await pool.query(
    `SELECT
       message.id,
       message.room_id,
       room.name AS room_name,
       message.sender_id,
       sender.username AS sender_username,
       message.content,
       message.message_type,
       message.created_at,
       attachment.data AS attachment
     FROM messages AS message
     JOIN room_members AS member
       ON member.room_id = message.room_id
      AND member.user_id = $1
     JOIN users AS sender
       ON sender.id = message.sender_id
     JOIN rooms AS room
       ON room.id = message.room_id
     LEFT JOIN LATERAL (
       SELECT jsonb_build_object(
         'id', item.id,
         'originalFilename', item.original_filename,
         'mimeType', item.mime_type,
         'sizeBytes', item.size_bytes,
         'createdAt', item.created_at
       ) AS data
       FROM message_attachments AS item
       WHERE item.message_id = message.id
       ORDER BY item.created_at
       LIMIT 1
     ) AS attachment ON TRUE
     WHERE message.deleted_at IS NULL
       AND message.content ILIKE $2 ESCAPE E'\\\\'
       AND (
         $3::timestamptz IS NULL
         OR (message.created_at, message.id) < ($3::timestamptz, $4::uuid)
       )
     ORDER BY message.created_at DESC, message.id DESC
     LIMIT $5`,
    [userId, `%${escapedTerm}%`, before?.createdAt ?? null, before?.id ?? null, limit]
  );

  return result.rows;
}

async function searchRoomMessages(roomId, userId, searchTerm, limit = 20) {
  if (
    typeof searchTerm !== 'string' ||
    searchTerm.trim().length < 2 ||
    searchTerm.length > 200
  ) {
    throw new Error('INVALID_SEARCH_TERM');
  }

  if (!Number.isInteger(limit) || limit < 1 || limit > 50) {
    throw new Error('INVALID_SEARCH_LIMIT');
  }

  const isMember = await isRoomMember(roomId, userId);

  if (!isMember) {
    throw new Error('ROOM_ACCESS_DENIED');
  }

  const escapedTerm = searchTerm.trim().replace(/[\\%_]/g, '\\$&');

  const result = await pool.query(
    `SELECT
       message.id,
       message.room_id,
       message.sender_id,
       sender.username AS sender_username,
       message.content,
       message.created_at
     FROM messages AS message
     JOIN users AS sender
       ON sender.id = message.sender_id
     WHERE message.room_id = $1
       AND message.deleted_at IS NULL
       AND message.content ILIKE $2 ESCAPE E'\\\\'
     ORDER BY message.created_at DESC, message.id DESC
     LIMIT $3`,
    [roomId, `%${escapedTerm}%`, limit]
  );

  return result.rows;
}


async function getSharedRooms(userId, otherUserId) {
  const result = await pool.query(
    `SELECT mine.room_id
     FROM room_members AS mine
     JOIN room_members AS other
       ON other.room_id = mine.room_id
     WHERE mine.user_id = $1
       AND other.user_id = $2`,
    [userId, otherUserId]
  );

  return result.rows.map(row => row.room_id);
}


async function getMessageReactionContext(messageId, userId) {
  const result = await pool.query(
    `SELECT message.id, message.room_id
     FROM messages AS message
     JOIN room_members AS member
       ON member.room_id = message.room_id
      AND member.user_id = $2
     WHERE message.id = $1
       AND message.deleted_at IS NULL
     LIMIT 1`,
    [messageId, userId]
  );

  return result.rows[0] || null;
}

async function addMessageReaction(messageId, userId, emoji) {
  const result = await pool.query(
    `INSERT INTO message_reactions (message_id, user_id, emoji)
     SELECT message.id, $2, $3
     FROM messages AS message
     JOIN room_members AS member
       ON member.room_id = message.room_id
      AND member.user_id = $2
     WHERE message.id = $1
       AND message.deleted_at IS NULL
     ON CONFLICT (message_id, user_id, emoji) DO NOTHING
     RETURNING id, message_id, user_id, emoji, created_at`,
    [messageId, userId, emoji]
  );

  const reaction = result.rows[0] || null;

  if (reaction) {
    const userResult = await pool.query(
      `SELECT username FROM users WHERE id = $1`,
      [userId]
    );

    return {
      ...reaction,
      username: userResult.rows[0]?.username || null,
      created: true,
    };
  }

  const existing = await pool.query(
    `SELECT reaction.id, reaction.message_id, reaction.user_id,
            reaction.emoji, reaction.created_at, users.username
     FROM message_reactions AS reaction
     JOIN users ON users.id = reaction.user_id
     JOIN messages AS message ON message.id = reaction.message_id
     JOIN room_members AS member
       ON member.room_id = message.room_id
      AND member.user_id = $2
     WHERE reaction.message_id = $1
       AND reaction.user_id = $2
       AND reaction.emoji = $3
       AND message.deleted_at IS NULL
     LIMIT 1`,
    [messageId, userId, emoji]
  );

  if (existing.rows[0]) {
    return { ...existing.rows[0], created: false };
  }

  return null;
}

async function removeMessageReaction(messageId, userId, emoji) {
  const result = await pool.query(
    `DELETE FROM message_reactions AS reaction
     USING messages AS message,
           room_members AS member,
           users
     WHERE reaction.message_id = $1
       AND reaction.user_id = $2
       AND reaction.emoji = $3
       AND message.id = reaction.message_id
       AND message.deleted_at IS NULL
       AND member.room_id = message.room_id
       AND member.user_id = $2
       AND users.id = reaction.user_id
     RETURNING reaction.id, reaction.message_id, reaction.user_id,
               reaction.emoji, reaction.created_at, users.username`,
    [messageId, userId, emoji]
  );

  return result.rows[0] || null;
}

async function getMessageReactions(messageId, userId) {
  const result = await pool.query(
    `SELECT reaction.emoji,
            COUNT(*)::int AS count,
            json_agg(
              json_build_object(
                'userId', users.id,
                'username', users.username
              )
              ORDER BY users.username
            ) AS users
     FROM message_reactions AS reaction
     JOIN messages AS message
       ON message.id = reaction.message_id
     JOIN room_members AS member
       ON member.room_id = message.room_id
      AND member.user_id = $2
     JOIN users
       ON users.id = reaction.user_id
     WHERE reaction.message_id = $1
       AND message.deleted_at IS NULL
     GROUP BY reaction.emoji
     ORDER BY reaction.emoji`,
    [messageId, userId]
  );

  return result.rows;
}

module.exports = {
  isRoomMember,
  getUserRooms,
  getSharedRooms,
  createMessage,
  createAttachmentMessage,
  getAttachmentForUser,
  createBotMessage,
  listMessages,
  searchMessages,
  markMessageDelivered,
  markMessageRead,
  getMessageReceipts,
  getMessageReactionContext,
  addMessageReaction,
  removeMessageReaction,
  getMessageReactions,
  searchRoomMessages,
};
