const express = require("express");
const authenticateToken = require("../middleware/auth");
const conversations = require("../repositories/conversation.repositories");
const router = express.Router();

router.use(authenticateToken);

function isValidUuid(value) {
  return typeof value === "string" && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value);
}

function joinPrivateRoom(req, result) {
  try {
    const io = req.app.get("io");
    if (io) {
      io.in(`user:${result.request.sender_id}`).socketsJoin(result.room.id);
      io.in(`user:${result.request.receiver_id}`).socketsJoin(result.room.id);
    }
  } catch (error) {
    console.error("Erro ao associar sockets:", error.message);
  }
}

function notifyUser(req, userId, event, payload) {
  try {
    const io = req.app.get("io");
    if (io) {
      io.to(`user:${userId}`).emit(event, payload);
    }
  } catch (error) {
    console.error("Erro ao emitir notificacao:", error.message);
  }
}

function handleError(res, error) {
  if ([400, 403, 404, 409].includes(error.status)) {
    return res.status(error.status).json({ error: error.message });
  }
  console.error("Erro nas conversas:", error.message);
  return res.status(500).json({ error: "Nao foi possivel concluir a operacao." });
}

router.post("/requests", async (req, res) => {
  const receiverId = req.body?.receiverId;
  if (!isValidUuid(receiverId)) {
    return res.status(400).json({ error: "Identificador do destinatario invalido." });
  }
  try {
    const request = await conversations.sendRequest(req.user.sub, receiverId.toLowerCase());
    notifyUser(req, request.receiver_id, "conversation_request_received", { request });
    return res.status(201).json({ request });
  } catch (error) {
    return handleError(res, error);
  }
});

router.get("/requests/received", async (req, res) => {
  try {
    const requests = await conversations.listReceivedRequests(req.user.sub);
    return res.json({ requests });
  } catch (error) {
    return handleError(res, error);
  }
});

router.get("/requests/sent", async (req, res) => {
  try {
    const requests = await conversations.listSentRequests(req.user.sub);
    return res.json({ requests });
  } catch (error) {
    return handleError(res, error);
  }
});

router.post("/requests/:id/accept", async (req, res) => {
  if (!isValidUuid(req.params.id)) {
    return res.status(400).json({ error: "Identificador do pedido invalido." });
  }
  try {
    const result = await conversations.acceptRequest(req.params.id, req.user.sub);
    joinPrivateRoom(req, result);
    notifyUser(req, result.request.sender_id, "conversation_request_accepted", result);
    notifyUser(req, result.request.receiver_id, "conversation_request_accepted", result);
    return res.json(result);
  } catch (error) {
    return handleError(res, error);
  }
});

router.post("/requests/:id/reject", async (req, res) => {
  if (!isValidUuid(req.params.id)) {
    return res.status(400).json({ error: "Identificador do pedido invalido." });
  }
  try {
    const request = await conversations.rejectRequest(req.params.id, req.user.sub);
    notifyUser(req, request.sender_id, "conversation_request_rejected", { request });
    notifyUser(req, request.receiver_id, "conversation_request_rejected", { request });
    return res.json({ request });
  } catch (error) {
    return handleError(res, error);
  }
});

router.get("/contacts", async (req, res) => {
  try {
    const contacts = await conversations.listContacts(req.user.sub);
    return res.json({ contacts });
  } catch (error) {
    return handleError(res, error);
  }
});

module.exports = router;
