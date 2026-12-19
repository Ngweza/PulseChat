
const express = require('express');
const fs = require('fs');
const path = require('path');
const {
  uploadAttachment,
  attachmentsDir,
} = require('../middleware/attachment-upload');
const authenticateToken = require('../middleware/auth');
const chatService = require('../Services/chat.services');


const router = express.Router();

router.use(authenticateToken);

// Pesquisar mensagens nas salas a que o utilizador tem acesso.
router.get('/search', async (req, res) => {
  try {
    const searchTerm = req.query.q;
    const limit = Number(req.query.limit ?? 50);
    const before = req.query.before ?? null;

    const results = await chatService.searchMessages(
      req.user.sub,
      searchTerm,
      limit,
      before
    );

    return res.json({
      query: searchTerm.trim(),
      count: results.messages.length,
      messages: results.messages,
      nextCursor: results.nextCursor,
    });
  } catch (error) {
    if (error.message === 'INVALID_SEARCH_TERM') {
      return res.status(400).json({
        error: 'A pesquisa deve ter entre 3 e 200 caracteres.',
      });
    }
    if (error.message === 'INVALID_SEARCH_LIMIT') {
      return res.status(400).json({
        error: 'O limite deve ser um número entre 1 e 100.',
      });
    }
    if (error.message === 'INVALID_SEARCH_CURSOR') {
      return res.status(400).json({
        error: 'A data do parâmetro before é inválida.',
      });
    }

    console.error('Erro ao pesquisar mensagens:', error.message);
    return res.status(500).json({
      error: 'Não foi possível pesquisar mensagens.',
    });
  }
});


router.post('/:roomId/attachments', async (req, res, next) => {
  try {
    const isMember = await chatService.isRoomMember(
      req.params.roomId,
      req.user.sub
    );

    if (!isMember) {
      return res.status(403).json({
        error: 'Não tens acesso a esta sala.',
      });
    }

    return next();
  } catch (error) {
    console.error('Erro ao verificar acesso à sala:', error.message);
    return res.status(500).json({
      error: 'Não foi possível verificar o acesso à sala.',
    });
  }
}, (req, res, next) => {
  uploadAttachment(req, res, error => {
    if (!error) return next();

    if (error.code === 'LIMIT_FILE_SIZE') {
      return res.status(413).json({ error: 'O ficheiro excede o limite de 10 MB.' });
    }

    if (error.code && error.code.startsWith('LIMIT_')) {
      return res.status(400).json({ error: 'Pedido de upload inválido.' });
    }

    if (error.message === 'ATTACHMENT_REQUIRED') {
      return res.status(400).json({ error: 'É obrigatório enviar um ficheiro no campo file.' });
    }

    if (
      error.message === 'INVALID_ATTACHMENT_SIZE' ||
      error.message === 'UNSUPPORTED_ATTACHMENT_TYPE' ||
      error.message === 'INVALID_ATTACHMENT_FILENAME'
    ) {
      return res.status(400).json({ error: 'Ficheiro inválido ou formato não suportado.' });
    }

    return next(error);
  });
}, async (req, res) => {
  let finalPath = null;

  try {
    const roomId = req.params.roomId;
    const userId = req.user.sub;
    const caption = req.body?.caption ?? '';

    if (typeof caption !== 'string' || caption.trim().length > 10000) {
      await fs.promises.unlink(req.uploadedAttachment.temporaryPath).catch(() => {});
      return res.status(400).json({ error: 'A legenda não pode exceder 10000 caracteres.' });
    }

    const uploaded = req.uploadedAttachment;
    const storageKey = uploaded.storageKey;
    const extension = uploaded.extension;

    const attachment = {
      storageKey,
      originalFilename: uploaded.originalFilename,
      mimeType: uploaded.mimeType,
      sizeBytes: uploaded.sizeBytes,
      sha256: uploaded.sha256,
    };

    const destination = path.join(attachmentsDir, `${storageKey}.${extension}`);
    finalPath = destination;

    await fs.promises.rename(uploaded.temporaryPath, destination);
    await fs.promises.chmod(destination, 0o600);

    let message;
    try {
      message = await chatService.sendAttachmentMessage(
        roomId,
        userId,
        caption,
        attachment
      );
      // A mensagem foi persistida: não apagar o ficheiro por falhas posteriores.
      finalPath = null;
    } catch (error) {
      await fs.promises.unlink(destination).catch(() => {});
      finalPath = null;
      throw error;
    }

    const io = req.app.get('io');
    if (io) {
      try {
        io.to(roomId).emit('new_message', message);
      } catch (emitError) {
        console.error('Mensagem persistida, mas falhou a notificação Socket.IO:', emitError.message);
      }
    }
    return res.status(201).json({ message });
  } catch (error) {
    if (req.uploadedAttachment?.temporaryPath) {
      await fs.promises.unlink(req.uploadedAttachment.temporaryPath).catch(() => {});
    }
    if (finalPath) {
      await fs.promises.unlink(finalPath).catch(() => {});
    }

    if (error.message === 'ROOM_ACCESS_DENIED') {
      return res.status(403).json({ error: 'Não tens acesso a esta sala.' });
    }
    if (error.message === 'INVALID_CONTENT') {
      return res.status(400).json({ error: 'Legenda inválida.' });
    }
    if (error.message === 'INVALID_ATTACHMENT') {
      return res.status(400).json({ error: 'Metadados do anexo inválidos.' });
    }

    console.error('Erro ao enviar anexo:', error.message);
    return res.status(500).json({ error: 'Não foi possível enviar o anexo.' });
  }
});

router.get('/attachments/:attachmentId', async (req, res) => {
  try {
    const attachment = await chatService.getAttachmentForUser(
      req.params.attachmentId,
      req.user.sub
    );

    if (!attachment || !attachment.extension) {
      return res.status(404).json({ error: 'Anexo não encontrado.' });
    }

    const allowedExtensions = new Set(['jpg', 'png', 'webp', 'gif', 'pdf']);
    if (!allowedExtensions.has(attachment.extension)) {
      return res.status(404).json({ error: 'Anexo não encontrado.' });
    }

    const storageKey = attachment.storage_key;
    const uuidPattern =
      /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

    if (!uuidPattern.test(storageKey)) {
      return res.status(404).json({ error: 'Anexo não encontrado.' });
    }

    const filePath = path.join(
      attachmentsDir,
      `${storageKey}.${attachment.extension}`
    );

    res.setHeader('Content-Type', attachment.mime_type);
    const safeFilename = encodeURIComponent(attachment.original_filename)
      .replace(/['()*]/g, char =>
        `%${char.charCodeAt(0).toString(16).toUpperCase()}`
      );
    res.setHeader(
      'Content-Disposition',
      `attachment; filename*=UTF-8''${safeFilename}`
    );
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Cache-Control', 'private, no-store');

    return res.sendFile(filePath, error => {
      if (error && !res.headersSent) {
        if (error.code === 'ENOENT') {
          return res.status(404).json({ error: 'Anexo não encontrado.' });
        }
        console.error('Erro ao transferir anexo:', error.message);
        return res.status(500).json({ error: 'Não foi possível transferir o anexo.' });
      }
    });
  } catch (error) {
    if (error.message === 'INVALID_ATTACHMENT_ID') {
      return res.status(400).json({ error: 'ID de anexo inválido.' });
    }

    console.error('Erro ao consultar anexo:', error.message);
    return res.status(500).json({ error: 'Não foi possível consultar o anexo.' });
  }
});

router.get('/:roomId', async (req, res) => {
  try {
    const { roomId } = req.params;
    const limit = Number(req.query.limit ?? 50);
    const before = req.query.before ?? null;

    if (!Number.isInteger(limit) || limit < 1 || limit > 100) {
      return res.status(400).json({
        error: 'O limite deve ser um número entre 1 e 100.',
      });
    }

    if (before !== null && Number.isNaN(Date.parse(before))) {
      return res.status(400).json({
        error: 'A data do parâmetro before é inválida.',
      });
    }

    const messages = await chatService.getRoomMessages(
      roomId,
      req.user.sub,
      limit,
      before
    );

    return res.json({ messages });
  } catch (error) {
    if (error.message === 'ROOM_ACCESS_DENIED') {
      return res.status(403).json({
        error: 'Não tens acesso a esta sala.',
      });
    }

    console.error('Erro ao consultar mensagens:', error.message);

    return res.status(500).json({
      error: 'Não foi possível consultar as mensagens.',
    });
  }
});

router.get('/:roomId/:messageId/receipts', async (req, res) => {
  try {
    const { roomId, messageId } = req.params;

    const receipts = await chatService.getMessageReceipts(
      roomId,
      messageId,
      req.user.sub
    );

    return res.json({ receipts });
  } catch (error) {
    if (error.message === 'ROOM_ACCESS_DENIED') {
      return res.status(403).json({
        error: 'Não tens acesso a esta sala.',
      });
    }

    console.error('Erro ao consultar recibos:', error.message);
    return res.status(500).json({
      error: 'Não foi possível consultar os recibos.',
    });
  }
});


// Consultar reações de uma mensagem.
router.get('/:messageId/reactions', async (req, res) => {
  try {
    const result = await chatService.getMessageReactions(
      req.params.messageId,
      req.user.sub
    );
    return res.json(result);
  } catch (error) {
    if (error.message === 'INVALID_MESSAGE_ID') {
      return res.status(400).json({ error: 'ID de mensagem inválido.' });
    }
    if (error.message === 'MESSAGE_NOT_FOUND_OR_ACCESS_DENIED') {
      return res.status(404).json({ error: 'Mensagem não encontrada.' });
    }

    console.error('Erro ao consultar reações:', error.message);
    return res.status(500).json({ error: 'Não foi possível consultar as reações.' });
  }
});

// Adicionar uma reação.
router.post('/:messageId/reactions', async (req, res) => {
  try {
    const { emoji } = req.body || {};

    const reaction = await chatService.addMessageReaction(
      req.params.messageId,
      req.user.sub,
      emoji
    );

    if (reaction.created) {
      const io = req.app.get('io');
      if (io) {
        io.to(reaction.room_id).emit('reaction_added', {
          id: reaction.id,
          messageId: reaction.message_id,
          userId: reaction.user_id,
          username: reaction.username,
          emoji: reaction.emoji,
          createdAt: reaction.created_at,
        });
      }
    }

    return res.status(reaction.created ? 201 : 200).json({
      reaction: {
        id: reaction.id,
        messageId: reaction.message_id,
        userId: reaction.user_id,
        username: reaction.username,
        emoji: reaction.emoji,
        createdAt: reaction.created_at,
      },
      created: reaction.created,
    });
  } catch (error) {
    if (error.message === 'INVALID_MESSAGE_ID') {
      return res.status(400).json({ error: 'ID de mensagem inválido.' });
    }
    if (error.message === 'INVALID_EMOJI') {
      return res.status(400).json({ error: 'Emoji inválido.' });
    }
    if (error.message === 'MESSAGE_NOT_FOUND_OR_ACCESS_DENIED') {
      return res.status(404).json({ error: 'Mensagem não encontrada.' });
    }

    console.error('Erro ao adicionar reação:', error.message);
    return res.status(500).json({ error: 'Não foi possível adicionar a reação.' });
  }
});

// Remover a reação do utilizador autenticado.
router.delete('/:messageId/reactions/:emoji', async (req, res) => {
  try {
    const reaction = await chatService.removeMessageReaction(
      req.params.messageId,
      req.user.sub,
      req.params.emoji
    );

    const io = req.app.get('io');
    if (io) {
      io.to(reaction.room_id).emit('reaction_removed', {
        id: reaction.id,
        messageId: reaction.message_id,
        userId: reaction.user_id,
        username: reaction.username,
        emoji: reaction.emoji,
      });
    }

    return res.json({ removed: true });
  } catch (error) {
    if (error.message === 'INVALID_MESSAGE_ID') {
      return res.status(400).json({ error: 'ID de mensagem inválido.' });
    }
    if (error.message === 'INVALID_EMOJI') {
      return res.status(400).json({ error: 'Emoji inválido.' });
    }
    if (error.message === 'MESSAGE_NOT_FOUND_OR_ACCESS_DENIED') {
      return res.status(404).json({ error: 'Mensagem não encontrada.' });
    }
    if (error.message === 'REACTION_NOT_FOUND') {
      return res.status(404).json({ error: 'Reação não encontrada.' });
    }

    console.error('Erro ao remover reação:', error.message);
    return res.status(500).json({ error: 'Não foi possível remover a reação.' });
  }
});

module.exports = router;
