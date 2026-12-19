
import json
from pathlib import Path
from datetime import datetime, timezone


class Memoria:

    def __init__(self, caminho="data/memoria.json"):
        self.mensagens = []
        self.caminho = Path(caminho)

        self.caminho.parent.mkdir(parents=True, exist_ok=True)
        self.carregar()

    def carregar(self):
        if not self.caminho.exists():
            self.mensagens = []
            return

        try:
            with self.caminho.open("r", encoding="utf-8") as ficheiro:
                dados = json.load(ficheiro)

            if isinstance(dados, list):
                self.mensagens = dados
            else:
                raise ValueError("Formato de memória inválido")

        except (json.JSONDecodeError, OSError, ValueError) as erro:
            raise RuntimeError(
                f"Não foi possível carregar a memória: {erro}"
            ) from erro

    def guardar_no_disco(self):
        temporario = self.caminho.with_suffix(".tmp")

        with temporario.open("w", encoding="utf-8") as ficheiro:
            json.dump(
                self.mensagens,
                ficheiro,
                ensure_ascii=False,
                indent=2
            )

        temporario.replace(self.caminho)

    def guardar_mensagem(self, autor, conteudo):
        mensagem = {
            "autor": autor,
            "conteudo": conteudo,
            "data": datetime.now(timezone.utc).isoformat()
        }

        self.mensagens.append(mensagem)
        self.guardar_no_disco()

        return mensagem

    def consultar_mensagens(self):
        return self.mensagens

    def expandir_termos(self, palavra):
        equivalencias = {
            "tecnologia": ["postgresql", "python"],
            "tecnologias": ["postgresql", "python"],
            "base": ["postgresql"],
            "dados": ["postgresql"],
            "linguagem": ["python"],
            "linguagens": ["python"],
            "aplicacao": ["pulsechat", "pulsebot"],
            "aplicação": ["pulsechat", "pulsebot"]
        }

        termos = [
            termo.strip(".,!?;:")
            for termo in palavra.casefold().split()
        ]
        expandidos = list(termos)

        for termo in termos:
            expandidos.extend(equivalencias.get(termo, []))

        return list(dict.fromkeys(expandidos))
    
    def pesquisar(self, palavra):
        palavras_ignoradas = {
            "e", "sobre", "procura", "procurar",
            "mensagem", "mensagens", "decisão", "decisões",
            "encontra", "encontrar", "quero", "para",
            "por", "com", "do", "da", "dos", "das",
            "o", "a", "os", "as", "um", "uma"
        }

        termos = [
            termo
            for termo in self.expandir_termos(palavra)
            if termo and termo not in palavras_ignoradas
        ]

        if not termos:
            return []

        resultados = []
        mensagens_vistas = set()

        for mensagem in self.mensagens:
            if mensagem.get("autor") != "Utilizador":
                continue

            conteudo = mensagem.get("conteudo", "").casefold()
            chave = conteudo.strip()
            if chave in mensagens_vistas:
                continue
            mensagens_vistas.add(chave)

            if conteudo.strip() == palavra.casefold().strip():
                continue

            if conteudo.startswith(("procura ", "procurar ", "encontra ", "encontrar ")):
                continue

            correspondencias = sum(
                1 for termo in termos if termo in conteudo
            )

            if correspondencias:
                resultados.append((correspondencias, mensagem))

            resultados.sort(
            key=lambda resultado: (
                resultado[0],
                resultado[1].get("data", "")
            ),
            reverse=True
        )

        return [
            mensagem for _, mensagem in resultados
        ]


    def resumir(self, limite=10):
        mensagens_utilizador = [
            mensagem.get("conteudo", "").strip()
            for mensagem in self.mensagens
            if mensagem.get("autor") == "Utilizador"
            and mensagem.get("conteudo", "").strip()
        ]

        if not mensagens_utilizador:
            return "Ainda não existem mensagens do utilizador para resumir."

        total = len(mensagens_utilizador)
        recentes = mensagens_utilizador[-limite:]

        plural = "mensagem" if total == 1 else "mensagens"
        linhas = [
    
            f"Resumo do histórico ({total} {plural} do utilizador):"
        ]

        for numero, conteudo in enumerate(recentes, start=1):
            linhas.append(f"{numero}. {conteudo}")

        if total > limite:
            linhas.append(
                f"Existem mais {total - limite} mensagens anteriores."
            )

        return "\n".join(linhas)

    
    def registar_decisao(self, conteudo):
        conteudo = conteudo.strip()

        if not conteudo:
            raise ValueError("A decisão não pode estar vazia")

        caminho_decisoes = self.caminho.with_name("decisoes.json")

        if caminho_decisoes.exists():
            with caminho_decisoes.open("r", encoding="utf-8") as ficheiro:
                decisoes = json.load(ficheiro)
        else:
            decisoes = []

        decisao = {
            "id": len(decisoes) + 1,
            "conteudo": conteudo,
            "data": datetime.now(timezone.utc).isoformat()
        }

        decisoes.append(decisao)

        temporario = caminho_decisoes.with_suffix(".tmp")

        with temporario.open("w", encoding="utf-8") as ficheiro:
            json.dump(decisoes, ficheiro, ensure_ascii=False, indent=2)

        temporario.replace(caminho_decisoes)

        return decisao

    def consultar_decisoes(self):

        caminho_decisoes = self.caminho.with_name("decisoes.json")

        if not caminho_decisoes.exists():
            return []

        with caminho_decisoes.open("r", encoding="utf-8") as ficheiro:
            return json.load(ficheiro)
        
    def pesquisar_decisoes(self, palavra):
        palavras_ignoradas = {
            "e", "sobre", "procura", "procurar",
            "mensagem", "mensagens", "decisão", "decisões",
            "encontra", "encontrar", "quero", "para",
            "por", "com", "do", "da", "dos", "das",
            "o", "a", "os", "as", "um", "uma", "qual", "quais", "foi", "foram",
            "escolhida", "escolhido", "escolhidas",
            "escolhidos", "que", "era", "é",
            "utiliza", "utilizado", "utilizada"
        }

        termos = [
            termo
            for termo in self.expandir_termos(palavra)
            if termo and termo not in palavras_ignoradas
        ]

        if not termos:
            return []

        decisoes = self.consultar_decisoes()
        resultados = []

        minimo = 1 if any(
            termo in {"postgresql", "python", "pulsechat", "pulsebot"}
            for termo in termos
        ) else (2 if len(termos) >= 2 else 1)

        for decisao in decisoes:
            conteudo = decisao.get("conteudo", "").casefold()

            correspondencias = sum(
                1 for termo in termos if termo in conteudo
            )

            if correspondencias >= minimo:
                resultados.append((correspondencias, decisao))

        resultados.sort(
            key=lambda resultado: resultado[0],
            reverse=True
        )

        return [
            decisao for _, decisao in resultados
        ]