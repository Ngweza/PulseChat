
const jwt = require('jsonwebtoken');
const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const PULSEBOT_USER_ID = '942fc0a4-daac-487b-a818-9b3574586eb3';
const chatService = require('../Services/chat.services');
const messages = require('../repositories/message.repositories');
const { isMaintenanceMode } = require('../config/maintenance');
const typingService = require('./typing.service');
const presenceService = require('./presence.service');

function registerChatHandlers(io) {

  typingService.startTypingSweeper(io);
  presenceService.startPresenceSweeper(io);
  // Autentica cada ligação Socket.IO com o token JWT.
  io.use((socket, next) => {
    const token = socket.handshake.auth?.token;

    if (!token) {
      return next(new Error('Token de autenticação em falta.'));
    }

    try {
      socket.user = jwt.verify(token, process.env.JWT_SECRET);
      next();
    } catch (error) {
      next(new Error('Token inválido ou expirado.'));
    }
  });

  io.on('connection', async (socket) => {

    socket.data.typingRooms = new Set();
    // Sala privada para notificações dirigidas ao utilizador.
    await socket.join(`user:${socket.user.sub}`);
        // Recuperar automaticamente os grupos do utilizador.
    let roomIds = [];

    try {

      roomIds = await messages.getUserRooms(socket.user.sub);

      await Promise.all(
        roomIds.map(roomId => socket.join(roomId))
      );

      console.log(
        `Salas recuperadas: ${roomIds.length} | Utilizador: ${socket.user.sub}`
      );
    } catch (error) {
      console.error('Erro ao recuperar salas:', error);
    }

    try {
      await presenceService.registerSession(
        io,
        socket.user.sub,
        socket.id,
        roomIds
      );
    } catch (error) {
      console.error('Erro ao registar presença:', error.message);
    }

    const instance =
    process.env.INSTANCE_ID ||
    process.env.HOSTNAME ||
    'local';

    console.log(
    `Utilizador ligado por Socket.IO: ${socket.user.sub} | Servidor: ${instance}`
  );
   socket.emit('server_info', {
    instance: instance
  });

    // Entrar numa sala, apenas se o utilizador for membro.
    socket.on('get_presence', async (payload, callback) => {
      try {
        const userIds = payload?.userIds;

        if (
          !Array.isArray(userIds) ||
          userIds.length > 100 ||
          !userIds.every(
            userId => typeof userId === 'string' && UUID_REGEX.test(userId)
          )
        ) {
          throw new Error('INVALID_USER_IDS');
        }

        const uniqueUserIds = [...new Set(userIds)];
        const presences = [];

        for (const userId of uniqueUserIds) {
          const sharedRooms = await messages.getSharedRooms(
            socket.user.sub,
            userId
          );

          if (sharedRooms.length === 0) continue;

          presences.push(await presenceService.getPresence(userId));
        }

        const result = { ok: true, presences };

        if (typeof callback === 'function') callback(result);
        else socket.emit('presence_response', result);
      } catch (error) {
        const result = { ok: false, error: error.message };

        if (typeof callback === 'function') callback(result);
        else socket.emit('presence_response', result);
      }
    });

    socket.on('join_room', async (payload, callback) => {
      try {
        const roomId = payload?.roomId;

        if (typeof roomId !== 'string') {
          throw new Error('INVALID_ROOM');
        }

        const isMember = await messages.isRoomMember(
          roomId,
          socket.user.sub
        );

        if (!isMember) {
          throw new Error('ROOM_ACCESS_DENIED');
        }

        await socket.join(roomId);
        await presenceService.addRoomToSession(
          io,
          socket.user.sub,
          socket.id,
          roomId
        );

        const result = { ok: true, roomId };

        if (typeof callback === 'function') callback(result);

        socket.emit('room_joined', result);
      } catch (error) {
        const result = {
          ok: false,
          error:
            error.message === 'ROOM_ACCESS_DENIED'
              ? 'Não tens acesso a esta sala.'
              : 'Não foi possível entrar na sala.',
        };

        if (typeof callback === 'function') callback(result);
        else socket.emit('chat_error', result);
      }
    });


    // Indicar que o utilizador começou a escrever.
    socket.on('typing', async (payload, callback) => {
      try {
        const roomId = payload?.roomId;

        if (typeof roomId !== 'string' || !UUID_REGEX.test(roomId)) {
          throw new Error('INVALID_ROOM');
        }

        const isMember = await messages.isRoomMember(
          roomId,
          socket.user.sub
        );

        if (!isMember) {
          throw new Error('ROOM_ACCESS_DENIED');
        }

        await socket.join(roomId);
        socket.data.typingRooms.add(roomId);

        await typingService.startTyping(
          io,
          roomId,
          socket.user.sub,
          socket.id
        );

        if (typeof callback === 'function') {
          callback({ ok: true, roomId });
        }
      } catch (error) {
        const result = {
          ok: false,
          error: error.message === 'ROOM_ACCESS_DENIED'
            ? 'Não tens acesso a esta sala.'
            : 'Não foi possível atualizar o estado de escrita.',
        };

        if (typeof callback === 'function') callback(result);
        else socket.emit('chat_error', result);
      }
    });

    // Indicar que o utilizador deixou de escrever.
    socket.on('stop_typing', async (payload, callback) => {
      try {
        const roomId = payload?.roomId;

        if (typeof roomId !== 'string' || !UUID_REGEX.test(roomId)) {
          throw new Error('INVALID_ROOM');
        }

        const isMember = await messages.isRoomMember(
          roomId,
          socket.user.sub
        );

        if (!isMember) {
          throw new Error('ROOM_ACCESS_DENIED');
        }

        await typingService.stopTyping(
          io,
          roomId,
          socket.user.sub,
          socket.id
        );

        socket.data.typingRooms.delete(roomId);

        if (typeof callback === 'function') {
          callback({ ok: true, roomId });
        }
      } catch (error) {
        const result = {
          ok: false,
          error: error.message === 'ROOM_ACCESS_DENIED'
            ? 'Não tens acesso a esta sala.'
            : 'Não foi possível atualizar o estado de escrita.',
        };

        if (typeof callback === 'function') callback(result);
        else socket.emit('chat_error', result);
      }
    });

    // Guardar a mensagem na base de dados e distribuí-la pela sala.
    socket.on('send_message', async (payload, callback) => {
  try {
    if (await isMaintenanceMode()) {
      const result = {
        ok: false,
        error: 'Serviço temporariamente em manutenção.',
      };

      if (typeof callback === 'function') callback(result);
      else socket.emit('chat_error', result);

      return;
    }

    const roomId = payload?.roomId;
    const content = payload?.content;

        if (typeof roomId !== 'string' || !socket.rooms.has(roomId)) {
          throw new Error('ROOM_ACCESS_DENIED');
        }

        const message = await chatService.sendMessage(
          roomId,
          socket.user.sub,
          content
        );

        io.to(roomId).emit('new_message', message);

        if (typeof callback === 'function') {
          callback({ ok: true, message });
        }
                // Ativar o PulseBot quando for mencionado.
        if (/@PulseBot\b/i.test(content)) {
          try {
            const mensagemParaBot = content
              .replace(/@PulseBot\b/gi, '')
              .trim() || 'Olá';

            const termo = mensagemParaBot.match(/(?:sobre|acerca de|relativamente a)\s+(.+?)[?.!]*$/i)?.[1]?.trim() || "";
            const resultados = termo.length >= 2 && termo.length <= 200 ? await chatService.searchRoomMessages(roomId, socket.user.sub, termo, 20) : [];
            const mensagensContexto = resultados.filter(item => item.id !== message.id && item.sender_id !== PULSEBOT_USER_ID && typeof item.content === "string" && item.content.trim() && !/@PulseBot\b/i.test(item.content)).map(item => ({autor: item.sender_username, conteudo: item.content, data: item.created_at}));
            const respostaPython = await fetch(
              'http://pulsebot:5001/processar',
              {
                method: 'POST',
                headers: {
                  'Content-Type': 'application/json',
                  'X-Internal-Secret': process.env.PULSEBOT_INTERNAL_SECRET,
                },
                body: JSON.stringify({
                  roomId: roomId,
                  mensagem: mensagemParaBot,
                  mensagensContexto: mensagensContexto,
                }),
              }
            );

            const resultadoBot = await respostaPython.json();

            if (!respostaPython.ok || !resultadoBot.ok) {
              throw new Error('PULSEBOT_PROCESSING_FAILED');
            }

            const respostaBot = await chatService.sendBotMessage(
              roomId,
              PULSEBOT_USER_ID,
              resultadoBot.resposta
            );

            io.to(roomId).emit('new_message', respostaBot);
          } catch (botError) {
            console.error('Erro ao processar resposta do PulseBot:', botError);
          }
        }
      } catch (error) {
        let message = 'Não foi possível enviar a mensagem.';

        if (error.message === 'INVALID_CONTENT') {
          message = 'A mensagem não pode estar vazia nem exceder 10000 caracteres.';
        } else if (error.message === 'ROOM_ACCESS_DENIED') {
          message = 'Tens de entrar numa sala a que tens acesso.';
        }

        const result = { ok: false, error: message };

        if (typeof callback === 'function') callback(result);
        else socket.emit('chat_error', result);
      }
    });


    // Adicionar uma reação a uma mensagem.
    socket.on('add_reaction', async (payload, callback) => {
      try {
        if (await isMaintenanceMode()) {
          throw new Error('MAINTENANCE_MODE');
        }

        const messageId = payload?.messageId;
        const emoji = payload?.emoji;

        if (typeof messageId !== 'string' || !UUID_REGEX.test(messageId)) {
          throw new Error('INVALID_MESSAGE_ID');
        }

        const reaction = await chatService.addMessageReaction(
          messageId,
          socket.user.sub,
          emoji
        );

        if (reaction.created) {
          io.to(reaction.room_id).emit('reaction_added', {
            id: reaction.id,
            messageId: reaction.message_id,
            userId: reaction.user_id,
            username: reaction.username,
            emoji: reaction.emoji,
            createdAt: reaction.created_at,
          });
        }

        const result = {
          ok: true,
          created: reaction.created,
          reaction: {
            id: reaction.id,
            messageId: reaction.message_id,
            userId: reaction.user_id,
            username: reaction.username,
            emoji: reaction.emoji,
            createdAt: reaction.created_at,
          },
        };

        if (typeof callback === 'function') callback(result);
      } catch (error) {
        const messages = {
          INVALID_MESSAGE_ID: 'ID de mensagem inválido.',
          INVALID_EMOJI: 'Emoji inválido.',
          MESSAGE_NOT_FOUND_OR_ACCESS_DENIED: 'Mensagem não encontrada ou sem acesso.',
          MAINTENANCE_MODE: 'Serviço temporariamente em manutenção.',
        };

        const result = {
          ok: false,
          error: messages[error.message] || 'Não foi possível adicionar a reação.',
        };

        if (typeof callback === 'function') callback(result);
        else socket.emit('chat_error', result);
      }
    });

    // Remover a reação do utilizador autenticado.
    socket.on('remove_reaction', async (payload, callback) => {
      try {
        if (await isMaintenanceMode()) {
          throw new Error('MAINTENANCE_MODE');
        }

        const messageId = payload?.messageId;
        const emoji = payload?.emoji;

        if (typeof messageId !== 'string' || !UUID_REGEX.test(messageId)) {
          throw new Error('INVALID_MESSAGE_ID');
        }

        const reaction = await chatService.removeMessageReaction(
          messageId,
          socket.user.sub,
          emoji
        );

        io.to(reaction.room_id).emit('reaction_removed', {
          id: reaction.id,
          messageId: reaction.message_id,
          userId: reaction.user_id,
          username: reaction.username,
          emoji: reaction.emoji,
        });

        const result = {
          ok: true,
          removed: true,
          messageId: reaction.message_id,
          emoji: reaction.emoji,
        };

        if (typeof callback === 'function') callback(result);
      } catch (error) {
        const messages = {
          INVALID_MESSAGE_ID: 'ID de mensagem inválido.',
          INVALID_EMOJI: 'Emoji inválido.',
          MESSAGE_NOT_FOUND_OR_ACCESS_DENIED: 'Mensagem não encontrada ou sem acesso.',
          REACTION_NOT_FOUND: 'Reação não encontrada.',
          MAINTENANCE_MODE: 'Serviço temporariamente em manutenção.',
        };

        const result = {
          ok: false,
          error: messages[error.message] || 'Não foi possível remover a reação.',
        };

        if (typeof callback === 'function') callback(result);
        else socket.emit('chat_error', result);
      }
    });

    // Confirmar entrega de uma mensagem.
    socket.on('message_delivered', async (payload, callback) => {
      try {

        const messageId = payload?.messageId;
        if (typeof messageId !== 'string' || !UUID_REGEX.test(messageId)) {
         throw new Error('INVALID_MESSAGE_ID');
        }

        const receipt = await chatService.markMessageDelivered(
          messageId,
          socket.user.sub
        );

        const update = {
          messageId: receipt.message_id,
          userId: receipt.user_id,
          status: receipt.read_at ? 'read' : 'delivered',
          deliveredAt: receipt.delivered_at,
          readAt: receipt.read_at
        };

        io.to(`user:${receipt.sender_id}`).emit('message_status_updated', update);

        if (typeof callback === 'function') callback({ ok: true, receipt: update });
      } catch (error) {
        const result = { ok: false, error: error.message };
        if (typeof callback === 'function') callback(result);
        else socket.emit('chat_error', result);
      }
    });

    // Confirmar leitura de uma mensagem.
    socket.on('message_read', async (payload, callback) => {
      try {
        const messageId = payload?.messageId;
        if (typeof messageId !== 'string' || !UUID_REGEX.test(messageId)) {
          throw new Error('INVALID_MESSAGE_ID');
        }

        const receipt = await chatService.markMessageRead(
          messageId,
          socket.user.sub
        );

        const update = {
          messageId: receipt.message_id,
          userId: receipt.user_id,
          status: 'read',
          deliveredAt: receipt.delivered_at,
          readAt: receipt.read_at
        };

        io.to(`user:${receipt.sender_id}`).emit('message_status_updated', update);

        if (typeof callback === 'function') callback({ ok: true, receipt: update });
      } catch (error) {
        const result = { ok: false, error: error.message };
        if (typeof callback === 'function') callback(result);
        else socket.emit('chat_error', result);
      }
    });

    socket.on('disconnect', async (reason) => {
      try {
        await presenceService.unregisterSession(
          io,
          socket.user.sub,
          socket.id
        );
      } catch (error) {
        console.error('Erro ao remover sessão de presença:', error.message);
      }

      for (const roomId of socket.data.typingRooms || []) {
        try {
          await typingService.stopTyping(
            io,
            roomId,
            socket.user.sub,
            socket.id
          );
        } catch (error) {
          console.error('Erro ao limpar estado de escrita:', error.message);
        }
      }

      console.log(`Ligação terminada (${socket.user.sub}): ${reason}`);
    });
  });
}

module.exports = registerChatHandlers;
