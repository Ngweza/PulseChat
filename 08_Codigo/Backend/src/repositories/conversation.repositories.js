const { pool } = require("../config/database");

async function sendRequest(senderId, receiverId) {
  if (senderId === receiverId) {
    throw Object.assign(new Error("Nao podes enviar um pedido a ti proprio."), { status: 400 });
  }
  const client = await pool.connect();
  try {
    await client.query("BEGIN");
    const receiver = await client.query(
      "SELECT id, username FROM users WHERE id = $1",
      [receiverId]
    );
    if (!receiver.rows.length || receiver.rows[0].username.toLowerCase() === "pulsebot") {
      throw Object.assign(new Error("Destinatario indisponivel."), { status: 404 });
    }
    await client.query("SELECT pg_advisory_xact_lock(hashtextextended(LEAST($1::uuid, $2::uuid)::text || GREATEST($1::uuid, $2::uuid)::text, 0))", [senderId, receiverId]);
    const existingConversation = await client.query("SELECT room_id FROM private_conversations WHERE user_a_id = LEAST($1::uuid, $2::uuid) AND user_b_id = GREATEST($1::uuid, $2::uuid)", [senderId, receiverId]);
    if (existingConversation.rows.length) {
      throw Object.assign(new Error("Ja existe uma conversa privada entre estes utilizadores."), { status: 409 });
    }
    const pendingRequest = await client.query("SELECT id FROM conversation_requests WHERE LEAST(sender_id, receiver_id) = LEAST($1::uuid, $2::uuid) AND GREATEST(sender_id, receiver_id) = GREATEST($1::uuid, $2::uuid) AND status = $3", [senderId, receiverId, "pending"]);
    if (pendingRequest.rows.length) {
      throw Object.assign(new Error("Ja existe um pedido de conversa pendente."), { status: 409 });
    }
    const result = await client.query("INSERT INTO conversation_requests (sender_id, receiver_id) VALUES ($1, $2) RETURNING *", [senderId, receiverId]);
    await client.query("COMMIT");
    return result.rows[0];
  } catch (error) {
    await client.query("ROLLBACK");
    throw error;
  } finally {
    client.release();
  }
}

async function listReceivedRequests(userId) {
  const result = await pool.query(
    "SELECT cr.*, u.username AS sender_username FROM conversation_requests cr JOIN users u ON u.id = cr.sender_id WHERE cr.receiver_id = $1 ORDER BY cr.created_at DESC, cr.id DESC",
    [userId]
  );
  return result.rows;
}

async function listSentRequests(userId) {
  const result = await pool.query(
    "SELECT cr.*, u.username AS receiver_username FROM conversation_requests cr JOIN users u ON u.id = cr.receiver_id WHERE cr.sender_id = $1 ORDER BY cr.created_at DESC, cr.id DESC",
    [userId]
  );
  return result.rows;
}

async function acceptRequest(requestId, userId) {
  const client = await pool.connect();
  try {
    await client.query("BEGIN");
    const requestResult = await client.query("SELECT * FROM conversation_requests WHERE id = $1 AND receiver_id = $2", [requestId, userId]);
    const request = requestResult.rows[0];
    if (!request) {
      throw Object.assign(new Error("Pedido de conversa nao encontrado."), { status: 404 });
    }
    await client.query("SELECT pg_advisory_xact_lock(hashtextextended(LEAST($1::uuid, $2::uuid)::text || GREATEST($1::uuid, $2::uuid)::text, 0))", [request.sender_id, request.receiver_id]);
    const currentRequest = await client.query("SELECT status FROM conversation_requests WHERE id = $1 AND receiver_id = $2 FOR UPDATE", [requestId, userId]);
    if (!currentRequest.rows.length || currentRequest.rows[0].status !== "pending") {
      throw Object.assign(new Error("Este pedido ja nao esta pendente."), { status: 409 });
    }
    const existingRoom = await client.query("SELECT room_id FROM private_conversations WHERE user_a_id = LEAST($1::uuid, $2::uuid) AND user_b_id = GREATEST($1::uuid, $2::uuid)", [request.sender_id, request.receiver_id]);
    if (existingRoom.rows.length) {
      throw Object.assign(new Error("Ja existe uma conversa privada entre estes utilizadores."), { status: 409 });
    }
    const roomResult = await client.query("INSERT INTO rooms (name, created_by) VALUES ($1, $2) RETURNING id, name, created_by, created_at", ["Conversa privada", userId]);
    const room = roomResult.rows[0];
    await client.query("INSERT INTO room_members (room_id, user_id, role) VALUES ($1, $2, $4), ($1, $3, $4)", [room.id, request.sender_id, request.receiver_id, "member"]);
    await client.query("INSERT INTO private_conversations (room_id, user_a_id, user_b_id) VALUES ($1, LEAST($2::uuid, $3::uuid), GREATEST($2::uuid, $3::uuid))", [room.id, request.sender_id, request.receiver_id]);
    const acceptedRequest = await client.query("UPDATE conversation_requests SET status = $1, responded_at = now() WHERE id = $2 AND receiver_id = $3 AND status = $4 RETURNING *", ["accepted", requestId, userId, "pending"]);
    if (acceptedRequest.rowCount !== 1) {
      throw Object.assign(new Error("Nao foi possivel aceitar o pedido."), { status: 409 });
    }
    await client.query("COMMIT");
    return { request: acceptedRequest.rows[0], room };
  } catch (error) {
    await client.query("ROLLBACK");
    throw error;
  } finally {
    client.release();
  }
}

async function rejectRequest(requestId, userId) {
  const client = await pool.connect();
  try {
    await client.query("BEGIN");
    const requestResult = await client.query("SELECT * FROM conversation_requests WHERE id = $1 AND receiver_id = $2", [requestId, userId]);
    const request = requestResult.rows[0];
    if (!request) {
      throw Object.assign(new Error("Pedido de conversa nao encontrado."), { status: 404 });
    }
    await client.query("SELECT pg_advisory_xact_lock(hashtextextended(LEAST($1::uuid, $2::uuid)::text || GREATEST($1::uuid, $2::uuid)::text, 0))", [request.sender_id, request.receiver_id]);
    const currentRequest = await client.query("SELECT status FROM conversation_requests WHERE id = $1 AND receiver_id = $2 FOR UPDATE", [requestId, userId]);
    if (!currentRequest.rows.length || currentRequest.rows[0].status !== "pending") {
      throw Object.assign(new Error("Este pedido ja nao esta pendente."), { status: 409 });
    }
    const rejectedRequest = await client.query("UPDATE conversation_requests SET status = $1, responded_at = now() WHERE id = $2 AND receiver_id = $3 AND status = $4 RETURNING *", ["rejected", requestId, userId, "pending"]);
    if (rejectedRequest.rowCount !== 1) {
      throw Object.assign(new Error("Nao foi possivel rejeitar o pedido."), { status: 409 });
    }
    await client.query("COMMIT");
    return rejectedRequest.rows[0];
  } catch (error) {
    await client.query("ROLLBACK");
    throw error;
  } finally {
    client.release();
  }
}

async function listContacts(userId) {
  const result = await pool.query(
    "SELECT u.id, u.username, pc.room_id, pc.created_at FROM private_conversations pc JOIN users u ON u.id = CASE WHEN pc.user_a_id = $1 THEN pc.user_b_id ELSE pc.user_a_id END WHERE pc.user_a_id = $1 OR pc.user_b_id = $1 ORDER BY LOWER(u.username), u.id",
    [userId]
  );
  return result.rows;
}

module.exports = {
  sendRequest,
  listReceivedRequests,
  listSentRequests,
  acceptRequest,
  rejectRequest,
  listContacts,
};
