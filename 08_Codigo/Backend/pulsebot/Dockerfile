FROM python:3.9-slim

WORKDIR /app

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY servico.py .
COPY memoria.py .
COPY modelo_treinado.pth .

EXPOSE 5001

CMD ["python", "-u", "servico.py"]
