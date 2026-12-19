import os
import re

import torch
import torch.nn as nn

from flask import Flask, request, jsonify


# Caminho do modelo treinado
PASTA = os.path.dirname(os.path.abspath(__file__))
CAMINHO_MODELO = os.path.join(PASTA, "modelo_treinado.pth")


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
    dados_recebidos = request.get_json(silent=True) or {}
    mensagem = dados_recebidos.get("mensagem")

    if not isinstance(mensagem, str):
        return jsonify({
            "ok": False,
            "erro": "Mensagem inválida"
        }), 400

    mensagem = mensagem.strip()

    if not mensagem or len(mensagem) > 10000:
        return jsonify({
            "ok": False,
            "erro": "A mensagem deve ter entre 1 e 10000 caracteres"
        }), 400

    intencao, confianca = prever_intencao(mensagem)

    return jsonify({
        "ok": True,
        "intencao": intencao,
        "confianca": round(confianca, 4),
        "resposta": "Intenção identificada com sucesso."
    })


if __name__ == "__main__":
    app.run(
        host="127.0.0.1",
        port=5001,
        debug=False
    )
