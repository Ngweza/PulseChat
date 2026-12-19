
import os
import hmac
from threading import Lock
from uuid import UUID
import re
import torch
import torch.nn as nn
from flask import Flask, request, jsonify
from memoria import Memoria


# Caminhos
PASTA = os.path.dirname(os.path.abspath(__file__))
CAMINHO_MODELO = os.path.join(PASTA, "modelo_treinado.pth")
CAMINHO_MEMORIA = os.path.join(PASTA, "data", "memoria.json")


# Inicializar memória persistente
bloqueio_memoria = Lock()

def obter_memoria(room_id):
    sala = str(UUID(room_id))
    caminho = os.path.join(PASTA, "data", sala, "memoria.json")
    return Memoria(caminho)


# Arquitetura da rede neuronal
class RedeNeuronal(nn.Module):

    def __init__(self, entradas, ocultas, saidas):
        super().__init__()
        self.rede = nn.Sequential(
            nn.Linear(entradas, ocultas),
            nn.ReLU(),
            nn.Linear(ocultas, saidas)
        )

    def forward(self, x):
        return self.rede(x)


# Carregar o modelo treinado
dados = torch.load(
    CAMINHO_MODELO,
    map_location="cpu",
    weights_only=True
)

palavras = dados["palavras"]
etiquetas = dados["etiquetas"]

modelo = RedeNeuronal(
    len(palavras),
    16,
    len(etiquetas)
)

modelo.load_state_dict(dados["estado_modelo"])
modelo.eval()


# Preparar mensagem para a rede neuronal
def criar_vetor(frase):
    tokens = re.findall(r"\w+", frase.lower())
    vetor = [0.0] * len(palavras)

    for palavra in tokens:
        if palavra in palavras:
            indice = palavras.index(palavra)
            vetor[indice] = 1.0

    return vetor


# Identificar a intenção
def prever_intencao(frase):
    vetor = criar_vetor(frase)
    entrada = torch.tensor([vetor], dtype=torch.float32)

    with torch.no_grad():
        resultado = modelo(entrada)
        probabilidades = torch.softmax(resultado, dim=1)
        confianca, indice = torch.max(probabilidades, dim=1)

    valor = confianca.item()
    intencao = etiquetas[indice.item()]

    if valor < 0.70:
        return "DESCONHECIDO", valor

    return intencao, valor


# Criar serviço
app = Flask(__name__)


@app.route("/health", methods=["GET"])
def health():
    return jsonify({
        "ok": True,
        "servico": "PulseBot"
    })


@app.route("/processar", methods=["POST"])
def processar():
    segredo = os.environ.get("PULSEBOT_INTERNAL_SECRET", "")
    recebido = request.headers.get("X-Internal-Secret", "")
    if not segredo or not hmac.compare_digest(segredo.encode("utf-8"), recebido.encode("utf-8")):
        return jsonify({"ok": False, "erro": "Acesso não autorizado"}), 401

    dados_recebidos = request.get_json(silent=True)

    if not isinstance(dados_recebidos, dict):
        return jsonify({"ok": False, "erro": "Pedido JSON inválido"}), 400

    room_id = dados_recebidos.get("roomId")
    try:
        room_id = str(UUID(room_id))
    except (ValueError, TypeError, AttributeError):
        return jsonify({"ok": False, "erro": "Identificador de sala inválido"}), 400

    mensagem = dados_recebidos.get("mensagem")

    if not isinstance(mensagem, str):
        return jsonify({"ok": False, "erro": "Mensagem inválida"}), 400

    mensagem = mensagem.strip()

    if not mensagem or len(mensagem) > 10000:
        return jsonify({
            "ok": False,
            "erro": "A mensagem deve ter entre 1 e 10000 caracteres"
        }), 400
    
    mensagens_contexto = dados_recebidos.get("mensagensContexto", [])

    if not isinstance(mensagens_contexto, list):
        mensagens_contexto = []

    mensagens_contexto = [
        item for item in mensagens_contexto
        if isinstance(item, dict)
        and isinstance(item.get("conteudo"), str)
        and item["conteudo"].strip()
        and item["conteudo"].strip().casefold() != mensagem.casefold()
    ][:30]


    with bloqueio_memoria:
        memoria = obter_memoria(room_id)
        intencao, confianca = prever_intencao(mensagem)

        try:
            prefixo = "regista a decisão:"

            if mensagem.casefold().startswith(prefixo):
                conteudo = mensagem[len(prefixo):].strip()

                if conteudo:
                    decisao = memoria.registar_decisao(conteudo)
                    resposta = f"Decisão registada com sucesso. ID: {decisao['id']}."
                    intencao = "REGISTAR_DECISAO"
                else:
                    resposta = "Indica o conteúdo da decisão."

            elif intencao == "CONSULTAR_DECISOES":
                decisoes = memoria.consultar_decisoes()

                if decisoes:
                    linhas = [
                        f"{d['id']}. {d['conteudo']}"
                        for d in decisoes
                    ]
                    resposta = "Decisões registadas:\n" + "\n".join(linhas)
                else:
                    resposta = "Ainda não existem decisões registadas."

            elif intencao == "RESUMIR":
                resposta = memoria.resumir()
      
            elif intencao == "CONSULTAR_INFORMACAO":
                mensagens = memoria.pesquisar(mensagem)

                # Acrescentar mensagens recuperadas do PostgreSQL.
                mensagens.extend(mensagens_contexto)

                decisoes = memoria.pesquisar_decisoes(mensagem)

                linhas = []

                if mensagens:
                    linhas.append("Informação encontrada nas mensagens:")
                    for item in mensagens[:5]:
                        linhas.append(f"- {item['conteudo']}")

                if decisoes:
                    linhas.append("\nInformação encontrada nas decisões:")
                    for decisao in decisoes[:5]:
                        linhas.append(f"- {decisao['conteudo']}")

                if linhas:
                    resposta = "\n".join(linhas)
                else:
                    resposta = (
                        "Não encontrei informação suficiente "
                        "na memória para responder a essa pergunta."
                    )
            elif intencao == "PESQUISAR":
                mensagens_locais = memoria.pesquisar(mensagem)

                # Combinar memória local com mensagens do PostgreSQL.
                mensagens = mensagens_locais + mensagens_contexto

                # Remover a própria pergunta e duplicados.
                mensagens_filtradas = []
                conteudos_vistos = set()

                for item in mensagens:
                    conteudo = item.get("conteudo", "").strip()
                    chave = conteudo.casefold()

                    if (
                        conteudo
                        and chave != mensagem.strip().casefold()
                        and chave not in conteudos_vistos
                    ):
                        mensagens_filtradas.append(item)
                        conteudos_vistos.add(chave)

                mensagens = mensagens_filtradas

                decisoes = memoria.pesquisar_decisoes(mensagem)

                linhas = []

                if mensagens:
                    linhas.append("Mensagens encontradas:")
                    for item in mensagens[:10]:
                        linhas.append(
                            f"- {item['autor']}: {item['conteudo']}"
                        )

                if decisoes:
                    linhas.append("\nDecisões encontradas:")
                    for decisao in decisoes[:10]:
                        linhas.append(
                            f"- Decisão {decisao['id']}: "
                            f"{decisao['conteudo']}"
                        )

                total = len(mensagens) + len(decisoes)

                if total:
                    resposta = (
                        f"Encontrei {total} resultado(s).\n"
                        + "\n".join(linhas)
                    )
                else:
                    resposta = (
                        "Não encontrei mensagens nem decisões "
                        "relacionadas com esse pedido."
                    )
            else:
                respostas = {
                    "SAUDACAO": "Olá! Sou o PulseBot. Como posso ajudar?",
                    "REGISTAR_INFORMACAO": "Entendido! Vou preparar o registo dessa informação.",
                    "DESCONHECIDO": "Ainda não compreendi o teu pedido. Podes explicar de outra forma."
                }
                resposta = respostas.get(
                    intencao,
                    "Ainda não sei como responder a esse pedido."
                )

            memoria.guardar_mensagem("Utilizador", mensagem)
            memoria.guardar_mensagem("PulseBot", resposta)

        except Exception:
            app.logger.exception("Erro ao processar mensagem ou memória")
            return jsonify({
                "ok": False,
                "erro": "Não foi possível processar ou guardar a mensagem."
            }), 500

        return jsonify({
            "ok": True,
            "intencao": intencao,
            "confianca": round(confianca, 4),
            "resposta": resposta
        })

if __name__ == "__main__":
    app.run(
        host="0.0.0.0",
        port=5001,
        debug=False
    )
